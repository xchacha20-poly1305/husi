/*
 * Copyright (c) 2026 Elie Gambache
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package fr.husi.bg.update.delta

import fr.husi.bg.SHA256_BYTE_LENGTH
import fr.husi.bg.SHA512_BYTE_LENGTH
import fr.husi.bg.decodeBase64Digest
import fr.husi.ktx.asOkioSink
import fr.husi.ktx.atomicReplace
import fr.husi.ktx.createPlatformTempFile
import fr.husi.ktx.deleteBlocking
import fr.husi.ktx.toAbsoluteFile
import fr.husi.ktx.toOkioPath
import fr.husi.net.HttpFetchRequest
import fr.husi.net.HttpFetcher
import fr.husi.net.LocalHttpProxy
import fr.husi.net.buildUserAgent
import fr.husi.net.sameOrigin
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.parent
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import okio.BufferedSink
import okio.FileHandle
import okio.FileSystem
import okio.HashingSink
import okio.IOException
import okio.Sink
import okio.buffer
import kotlin.time.Duration.Companion.milliseconds

internal class DeltaDownload(
    val url: String,
    val oldFile: PlatformFile,
    val target: PlatformFile,
    val operations: List<Operation>,
    val expectedSize: Long,
    val expectedSha256: String? = null,
    val expectedSha512: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val proxy: LocalHttpProxy? = null,
    val trailer: ByteArray? = null,
)

internal class DifferentialDownloader(
    private val httpFetcher: HttpFetcher,
    private val userAgent: String? = null,
) {
    /**
     * Assembles [DeltaDownload.target] via a temporary `.part` file and returns the number of
     * network bytes transferred.
     */
    suspend fun download(
        request: DeltaDownload,
        onProgress: suspend (Long, Long) -> Unit,
    ): Long {
        if (request.expectedSha256 == null && request.expectedSha512 == null) {
            throw DeltaUnavailableException("Differential download requires a SHA-256 or SHA-512 checksum")
        }
        verifyPlanCoversArtifact(request)

        val destination = request.target.toAbsoluteFile()
        val partial = createPlatformTempFile("husi-delta-", ".part", destination.parent())

        try {
            var sha256Sink: HashingSink? = null
            var sha512Sink: HashingSink? = null
            val transferred = try {
                FileSystem.SYSTEM.openReadOnly(request.oldFile.toOkioPath()).use { old ->
                    var sink: Sink = partial.asOkioSink()
                    if (request.expectedSha256 != null) {
                        sha256Sink = HashingSink.sha256(sink).also { sink = it }
                    }
                    if (request.expectedSha512 != null) {
                        sha512Sink = HashingSink.sha512(sink).also { sink = it }
                    }
                    sink.buffer().use { out ->
                        runOperations(request, old, out, onProgress)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DeltaUnavailableException) {
                throw e
            } catch (e: IOException) {
                throw DeltaUnavailableException("Differential download failed", e)
            }
            verifyAssembled(request, partial, sha256Sink, sha512Sink)
            currentCoroutineContext().ensureActive()
            partial.atomicReplace(destination)
            return transferred
        } finally {
            partial.deleteBlocking()
        }
    }

    private fun verifyPlanCoversArtifact(request: DeltaDownload) {
        val plannedSize = request.operations.sumOf { it.length } + (request.trailer?.size ?: 0)
        if (request.expectedSize > 0L && plannedSize != request.expectedSize) {
            throw DeltaUnavailableException(
                "Plan covers $plannedSize bytes but metadata declares ${request.expectedSize}",
            )
        }
    }

    private fun verifyAssembled(
        request: DeltaDownload,
        assembledFile: PlatformFile,
        sha256Sink: HashingSink?,
        sha512Sink: HashingSink?,
    ) {
        val actualSize = assembledFile.size()
        if (actualSize <= 0L || (request.expectedSize > 0L && actualSize != request.expectedSize)) {
            throw DeltaUnavailableException(
                "Assembled file size ($actualSize) does not match expected (${request.expectedSize})",
            )
        }
        if (request.expectedSha256 != null && sha256Sink != null) {
            val expectedBytes = try {
                decodeBase64Digest(request.expectedSha256, SHA256_BYTE_LENGTH)
            } catch (e: IllegalArgumentException) {
                throw DeltaUnavailableException("Invalid SHA-256 checksum format", e)
            }
            if (sha256Sink.hash != expectedBytes) {
                throw DeltaUnavailableException("Assembled artifact SHA-256 mismatch")
            }
        }
        if (request.expectedSha512 != null && sha512Sink != null) {
            val expectedBytes = try {
                decodeBase64Digest(request.expectedSha512, SHA512_BYTE_LENGTH)
            } catch (e: IllegalArgumentException) {
                throw DeltaUnavailableException("Invalid SHA-512 checksum format", e)
            }
            if (sha512Sink.hash != expectedBytes) {
                throw DeltaUnavailableException("Assembled artifact SHA-512 mismatch")
            }
        }
    }

    private suspend fun runOperations(
        request: DeltaDownload,
        old: FileHandle,
        out: BufferedSink,
        onProgress: suspend (Long, Long) -> Unit,
    ): Long {
        val total = DeltaPlan.downloadSize(request.operations)
        var transferred = 0L
        var rangeRequests = 0
        var target = RangeTarget(request.url.toHttpUrl(), request.headers)
        for (operation in request.operations) {
            currentCoroutineContext().ensureActive()
            when (operation.kind) {
                OperationKind.COPY -> copyFromOldFile(old, operation, out)
                OperationKind.DOWNLOAD -> {
                    throttle(rangeRequests++)
                    target = downloadRange(target, request.proxy, operation, out) { chunk ->
                        transferred += chunk
                        onProgress(transferred, total)
                    }
                }
            }
        }
        request.trailer?.let { out.write(it) }
        return transferred
    }

    private suspend fun throttle(rangeRequests: Int) {
        if (rangeRequests > 0 && rangeRequests % RANGE_REQUEST_PAUSE_EVERY == 0) {
            delay(RANGE_REQUEST_PAUSE)
        }
    }

    private fun copyFromOldFile(
        old: FileHandle,
        operation: Operation,
        out: BufferedSink,
    ) {
        if (operation.end > old.size()) {
            throw DeltaUnavailableException(
                "Basis artifact is shorter (${old.size()}) than its block map claims (${operation.end})",
            )
        }
        val buffer = Buffer()
        old.source(operation.start).use { source ->
            var remaining = operation.length
            while (remaining > 0L) {
                val read = source.read(buffer, minOf(remaining, BUFFER_SIZE))
                if (read <= 0L) {
                    throw DeltaUnavailableException("Unexpected end of basis artifact")
                }
                out.write(buffer, read)
                remaining -= read
            }
        }
    }

    private suspend fun downloadRange(
        target: RangeTarget,
        proxy: LocalHttpProxy?,
        operation: Operation,
        out: BufferedSink,
        onChunk: suspend (Int) -> Unit,
    ): RangeTarget {
        val fetchRequest = HttpFetchRequest(
            url = target.url.toString(),
            userAgent = userAgent ?: buildUserAgent(),
            headers = target.headers,
            noOverallDeadline = true,
            proxy = proxy,
        )
        val finalUrl = httpFetcher.fetchRange(
            request = fetchRequest,
            start = operation.start,
            endInclusive = operation.end - 1,
            output = out,
            onChunk = onChunk,
        )
        return target.redirectedTo(finalUrl.toHttpUrl())
    }

    private class RangeTarget(
        val url: HttpUrl,
        val headers: Map<String, String>,
    ) {
        fun redirectedTo(actual: HttpUrl): RangeTarget = when {
            actual == url -> this
            url.sameOrigin(actual) -> RangeTarget(actual, headers)
            else -> RangeTarget(
                actual,
                headers.filterKeys { !it.equals(AUTHORIZATION, ignoreCase = true) },
            )
        }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024L
        const val RANGE_REQUEST_PAUSE_EVERY = 100
        val RANGE_REQUEST_PAUSE = 1000.milliseconds
        const val AUTHORIZATION = "Authorization"
    }
}
