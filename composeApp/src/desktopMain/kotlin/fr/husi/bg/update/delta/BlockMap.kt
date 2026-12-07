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

import fr.husi.ktx.kxs
import fr.husi.ktx.toOkioPath
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okio.Buffer
import okio.FileHandle
import okio.FileSystem
import okio.GzipSource
import okio.IOException
import okio.InflaterSource
import okio.buffer
import java.util.zip.Inflater

/**
 * A content-defined block map of a single packaged artifact, as produced by electron-builder /
 * app-builder.
 */
@Serializable
internal data class BlockMap(
    val version: String,
    val files: List<BlockMapFile>,
)

@Serializable
internal data class BlockMapFile(
    val name: String,
    val offset: Long = 0,
    val checksums: List<String> = emptyList(),
    val sizes: List<Long> = emptyList(),
)

/**
 * Signals that a differential download is not possible or no longer trustworthy, and that the
 * caller must fall back to downloading the whole artifact.
 */
internal class DeltaUnavailableException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

internal object BlockMapCodec {
    const val EMBEDDED_HEADER_SIZE = 4
    private const val MAX_PAYLOAD_SIZE = 64 * 1024 * 1024

    fun parseGzip(bytes: ByteArray): BlockMap = decode(
        runCatching {
            GzipSource(Buffer().write(bytes)).buffer().use { it.readByteArray() }
        }.getOrElse { throw DeltaUnavailableException("Block map is not valid gzip", it) },
    )

    fun parseDeflateRaw(bytes: ByteArray): BlockMap {
        val inflater = Inflater(true)
        val inflated = try {
            runCatching {
                InflaterSource(Buffer().write(bytes), inflater).buffer().use { it.readByteArray() }
            }.getOrElse { throw DeltaUnavailableException("Block map is not valid raw deflate", it) }
        } finally {
            inflater.end()
        }
        return decode(inflated)
    }

    /**
     * Reads a raw-deflate block map embedded at the end of [file], if present.
     */
    fun readEmbedded(file: PlatformFile): BlockMap {
        try {
            FileSystem.SYSTEM.openReadOnly(file.toOkioPath()).use { handle ->
                val fileSize = handle.size()
                val payloadSize = readEmbeddedPayloadSize(handle, fileSize)
                val payloadOffset = fileSize - EMBEDDED_HEADER_SIZE - payloadSize
                val payload = handle.source(payloadOffset).buffer().use { source ->
                    source.readByteArray(payloadSize.toLong())
                }
                return parseDeflateRaw(payload)
            }
        } catch (e: IOException) {
            throw DeltaUnavailableException("Cannot read the block map embedded in ${file.name}", e)
        }
    }

    private fun readEmbeddedPayloadSize(handle: FileHandle, fileSize: Long): Int {
        if (fileSize <= EMBEDDED_HEADER_SIZE) {
            throw DeltaUnavailableException("File is too small to carry an embedded block map")
        }
        val payloadSize = handle.source(fileSize - EMBEDDED_HEADER_SIZE).buffer().use { source ->
            source.readInt()
        }
        if (payloadSize !in 1..MAX_PAYLOAD_SIZE || payloadSize + EMBEDDED_HEADER_SIZE > fileSize) {
            throw DeltaUnavailableException("Implausible embedded block map length: $payloadSize")
        }
        return payloadSize
    }

    private fun decode(jsonBytes: ByteArray): BlockMap = try {
        kxs.decodeFromString<BlockMap>(jsonBytes.decodeToString())
    } catch (e: SerializationException) {
        throw DeltaUnavailableException("Block map is not valid JSON", e)
    }.also(::validate)

    private fun validate(map: BlockMap) {
        if (map.files.isEmpty()) {
            throw DeltaUnavailableException("Block map declares no files")
        }
        map.files.forEach { entry ->
            if (entry.checksums.size != entry.sizes.size) {
                throw DeltaUnavailableException(
                    "Block map entry '${entry.name}' has ${entry.checksums.size} checksums " +
                        "but ${entry.sizes.size} sizes",
                )
            }
            if (entry.offset < 0 || entry.sizes.any { it < 0 }) {
                throw DeltaUnavailableException("Block map entry '${entry.name}' contains negative sizes")
            }
        }
    }
}
