package fr.husi.test

import fr.husi.net.DownloadProgress
import fr.husi.net.HttpFetchRequest
import fr.husi.net.HttpFetcher
import fr.husi.net.HttpRangeUnsupportedException
import fr.husi.net.HttpStatus
import fr.husi.net.HttpTextResponse
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.write
import okio.BufferedSink

/**
 * In-memory replacement for [HttpFetcher] used by tests.
 *
 * Every request is recorded in [requests], the most recent as [lastRequest].
 * Test bodies stage the next answer through the `next*` properties before
 * triggering the code under test.
 */
class FakeHttpFetcher : HttpFetcher {

    val requests = mutableListOf<HttpFetchRequest>()
    val lastRequest: HttpFetchRequest? get() = requests.lastOrNull()

    /** When non-null, the next request throws this instead of answering. */
    var nextThrowable: Throwable? = null

    /** Body [fetchText] answers with. */
    var nextResponseContent: ByteArray = ByteArray(0)

    /** Optional per-URL binary responses for [fetchBytes] and [fetchRange]. */
    val urlBytesResponses = mutableMapOf<String, ByteArray>()

    /** Headers [fetchText] answers with; looked up case-insensitively. */
    val nextResponseHeaders = mutableMapOf<String, String>()

    /** Content length a [download] reports to its progress callback. */
    var nextDownloadBytes: Long = 1024L * 1024L

    /**
     * Bytes the next [download] actually writes to disk. Leave it null to write
     * exactly [nextDownloadBytes]; set it to model a truncated download.
     */
    var nextWrittenBytes: Long? = null

    /** Number of progress callbacks a [download] drives. */
    var nextChunkCount: Int = 4

    /** Where each [download] wrote, in order. */
    val downloadTargets = mutableListOf<PlatformFile>()

    override suspend fun fetchText(request: HttpFetchRequest): HttpTextResponse {
        record(request)
        val headers = nextResponseHeaders.toMap()
        return HttpTextResponse(nextResponseContent.decodeToString()) { name ->
            headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
        }
    }

    override suspend fun fetchBytes(request: HttpFetchRequest): ByteArray {
        record(request)
        return urlBytesResponses[request.url] ?: nextResponseContent
    }

    override suspend fun fetchRange(
        request: HttpFetchRequest,
        start: Long,
        endInclusive: Long,
        output: BufferedSink,
        onChunk: suspend (Int) -> Unit,
    ): String {
        record(request)
        val payload = urlBytesResponses[request.url]
            ?: throw HttpRangeUnsupportedException(HttpStatus.NOT_FOUND, "No fake payload for ${request.url}")
        if (start < 0 || endInclusive >= payload.size || endInclusive < start) {
            throw HttpRangeUnsupportedException(HttpStatus.BAD_REQUEST, "Range out of bounds")
        }
        val slice = payload.copyOfRange(start.toInt(), endInclusive.toInt() + 1)
        output.write(slice)
        onChunk(slice.size)
        return request.url
    }

    override suspend fun download(
        request: HttpFetchRequest,
        target: PlatformFile,
        onProgress: DownloadProgress,
    ) {
        record(request)
        downloadTargets += target
        val urlBytes = urlBytesResponses[request.url]
        if (urlBytes != null) {
            target.write(urlBytes)
            onProgress(urlBytes.size.toLong(), urlBytes.size.toLong())
            return
        }
        val written = nextWrittenBytes ?: nextDownloadBytes
        target.write(ByteArray(written.toInt()))

        val chunks = nextChunkCount.coerceAtLeast(1)
        val perChunk = written / chunks
        var copied = 0L
        repeat(chunks) { index ->
            copied += if (index == chunks - 1) {
                written - copied
            } else {
                perChunk
            }
            onProgress(copied, nextDownloadBytes)
        }
    }

    private fun record(request: HttpFetchRequest) {
        requests += request
        nextThrowable?.let { throw it }
    }
}
