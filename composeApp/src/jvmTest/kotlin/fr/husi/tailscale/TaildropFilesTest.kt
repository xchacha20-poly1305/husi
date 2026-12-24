package fr.husi.tailscale

import fr.husi.ktx.deleteRecursivelyBlocking
import fr.husi.ktx.readText
import fr.husi.ktx.writeText
import fr.husi.proto.daemon.DownloadTaildropFileChunk
import fr.husi.test.FakeCoreClient
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.list
import io.github.vinceglb.filekit.resolve
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.encodeUtf8
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class TaildropFilesTest {

    @Test
    fun `a file already in the receive directory is used without downloading`() = runBlocking {
        val root = tempRoot()
        try {
            val receive = root.resolve("receive")
            receive.createDirectories()
            receive.resolve("note.txt").writeText("local")
            val client = FakeCoreClient()

            val file = materializeTaildropFile(
                coreClient = client,
                receiveDirectory = receive,
                downloadDirectory = root.resolve("downloads"),
                endpointTag = "ts",
                name = "note.txt",
            )

            assertEquals(receive.resolve("note.txt"), file)
            assertEquals("local", file.readText())
            assertNull(client.lastTaildropDownload)
        } finally {
            root.deleteRecursivelyBlocking()
        }
    }

    @Test
    fun `a name that escapes the directory is rejected`() = runBlocking {
        val root = tempRoot()
        try {
            val client = FakeCoreClient()
            assertFailsWith<IllegalStateException> {
                materializeTaildropFile(
                    coreClient = client,
                    receiveDirectory = root.resolve("receive"),
                    downloadDirectory = root.resolve("downloads"),
                    endpointTag = "ts",
                    name = "../secret",
                )
            }
            assertNull(client.lastTaildropDownload)
        } finally {
            root.deleteRecursivelyBlocking()
        }
    }

    @Test
    fun `download chunks are concatenated after the size chunk`() = runBlocking {
        val root = tempRoot()
        try {
            val client = object : FakeCoreClient() {
                override fun downloadTaildropFile(
                    tag: String,
                    name: String,
                ): Flow<DownloadTaildropFileChunk> {
                    lastTaildropDownload = tag to name
                    return flow {
                        emit(DownloadTaildropFileChunk(size = 4L))
                        emit(DownloadTaildropFileChunk(data_ = "ab".encodeUtf8()))
                        emit(DownloadTaildropFileChunk(data_ = "cd".encodeUtf8()))
                    }
                }
            }
            val downloads = root.resolve("downloads")

            val file = materializeTaildropFile(
                coreClient = client,
                receiveDirectory = null,
                downloadDirectory = downloads,
                endpointTag = "ts",
                name = "note.txt",
            )

            assertEquals("abcd", file.readText())
            assertEquals(downloads.resolve("note.txt"), file)
            assertEquals(listOf(file), downloads.list())
            assertEquals("ts" to "note.txt", client.lastTaildropDownload)
        } finally {
            root.deleteRecursivelyBlocking()
        }
    }

    @Test
    fun `a download replaces an earlier copy of the same name`() = runBlocking {
        val root = tempRoot()
        try {
            val downloads = root.resolve("downloads")
            downloads.createDirectories()
            downloads.resolve("note.txt").writeText("old")
            val client = object : FakeCoreClient() {
                override fun downloadTaildropFile(
                    tag: String,
                    name: String,
                ): Flow<DownloadTaildropFileChunk> = flow {
                    emit(DownloadTaildropFileChunk(size = 3L))
                    emit(DownloadTaildropFileChunk(data_ = "new".encodeUtf8()))
                }
            }

            val file = materializeTaildropFile(
                coreClient = client,
                receiveDirectory = null,
                downloadDirectory = downloads,
                endpointTag = "ts",
                name = "note.txt",
            )

            assertEquals("new", file.readText())
        } finally {
            root.deleteRecursivelyBlocking()
        }
    }

    @Test
    fun `fileSize returns exact byte count for regular files and unknown for missing or directories`() {
        val root = tempRoot()
        try {
            val empty = root.resolve("empty.txt")
            empty.writeText("")
            val nonEmpty = root.resolve("note.txt")
            nonEmpty.writeText("hello")
            val missing = root.resolve("missing.txt")

            assertEquals(0L, TaildropPlatform.fileSize(empty))
            assertEquals(5L, TaildropPlatform.fileSize(nonEmpty))
            assertEquals(TAILDROP_UNKNOWN_SIZE, TaildropPlatform.fileSize(root))
            assertEquals(TAILDROP_UNKNOWN_SIZE, TaildropPlatform.fileSize(missing))
        } finally {
            root.deleteRecursivelyBlocking()
        }
    }
}

private fun tempRoot(): PlatformFile {
    val root = PlatformFile(PlatformFile(System.getProperty("java.io.tmpdir")), "husi-taildrop-${System.nanoTime()}")
    root.createDirectories()
    return root
}
