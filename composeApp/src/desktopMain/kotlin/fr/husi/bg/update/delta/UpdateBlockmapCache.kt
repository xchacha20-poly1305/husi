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

import fr.husi.ktx.Logs
import fr.husi.ktx.deleteBlocking
import fr.husi.ktx.hardLinkOrCopyTo
import fr.husi.ktx.readBytesBlocking
import fr.husi.ktx.readText
import fr.husi.ktx.writeBytesBlocking
import fr.husi.ktx.writeText
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.resolve
import io.github.vinceglb.filekit.size

internal data class CachedUpdateBasis(
    val fileName: String,
    val version: String,
) {
    val extension: String get() = fileName.substringAfterLast('.', "").lowercase()
}

/**
 * Keeps the last verified desktop installer / blockmap under `<cacheDir>/update-basis/` so
 * subsequent updates can run differentially.
 */
internal class UpdateBlockmapCache(
    private val dir: PlatformFile,
) {
    val artifact: PlatformFile get() = dir.resolve(ARTIFACT_NAME)
    val blockMap: PlatformFile get() = dir.resolve(BLOCK_MAP_NAME)
    private val metaFile: PlatformFile get() = dir.resolve(META_NAME)

    fun read(): CachedUpdateBasis? {
        if (!metaFile.isRegularFile()) return null
        return try {
            val values = metaFile.readText()
                .lineSequence()
                .filter { '=' in it }
                .associate { line ->
                    val [key, value] = line.split("=", limit = 2)
                    key.trim() to value.trim()
                }
            val fileName = values[KEY_FILE_NAME]?.takeIf { it.isNotEmpty() } ?: return null
            CachedUpdateBasis(fileName, values[KEY_VERSION].orEmpty())
        } catch (e: Exception) {
            Logs.w("cannot read update basis cache metadata", e)
            null
        }
    }

    fun readBlockMapBytes(): ByteArray? =
        blockMap.takeIf { it.isRegularFile() && it.size() > 0L }?.readBytesBlocking()

    fun storeArtifactAndBlockMap(
        source: PlatformFile,
        fileName: String,
        version: String,
        blockMapGzip: ByteArray,
    ) {
        try {
            clear()
            dir.createDirectories()
            source.hardLinkOrCopyTo(artifact)
            blockMap.writeBytesBlocking(blockMapGzip)
            writeMeta(fileName, version)
        } catch (e: Exception) {
            Logs.w("cannot populate update basis cache", e)
            clear()
        }
    }

    fun storeBlockMapOnly(
        fileName: String,
        version: String,
        blockMapGzip: ByteArray,
    ) {
        try {
            clear()
            dir.createDirectories()
            blockMap.writeBytesBlocking(blockMapGzip)
            writeMeta(fileName, version)
        } catch (e: Exception) {
            Logs.w("cannot cache update blockmap", e)
            clear()
        }
    }

    fun clear() {
        artifact.deleteBlocking()
        blockMap.deleteBlocking()
        metaFile.deleteBlocking()
    }

    private fun writeMeta(fileName: String, version: String) {
        metaFile.writeText("$KEY_FILE_NAME=$fileName\n$KEY_VERSION=$version\n")
    }

    companion object {
        private const val BASIS_DIR_NAME = "update-basis"
        private const val ARTIFACT_NAME = "current-artifact"
        private const val BLOCK_MAP_NAME = "current.blockmap"
        private const val META_NAME = "current.meta"
        private const val KEY_FILE_NAME = "fileName"
        private const val KEY_VERSION = "version"

        fun forCacheDir(cacheDir: PlatformFile): UpdateBlockmapCache =
            UpdateBlockmapCache(cacheDir.resolve(BASIS_DIR_NAME))
    }
}
