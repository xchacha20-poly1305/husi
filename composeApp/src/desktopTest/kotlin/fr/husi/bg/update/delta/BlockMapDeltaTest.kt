package fr.husi.bg.update.delta

import com.sun.net.httpserver.HttpServer
import fr.husi.bg.AppUpdateInfo
import fr.husi.bg.downloadDesktopAppUpdate
import fr.husi.ktx.createPlatformTempDirectory
import fr.husi.ktx.deleteRecursivelyBlocking
import fr.husi.ktx.kxs
import fr.husi.ktx.outputStream
import fr.husi.ktx.writeBytesBlocking
import fr.husi.ktx.writeText
import fr.husi.net.AppHttpClient
import fr.husi.net.RawHttpApi
import fr.husi.net.RetrofitHttpFetcher
import fr.husi.net.createAppRetrofit
import fr.husi.test.HusiKoinMainDispatcherTest
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.resolve
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.toByteString
import retrofit2.create
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.Deflater
import java.util.zip.GZIPOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BlockMapDeltaTest : HusiKoinMainDispatcherTest() {

    private val tempDir = createPlatformTempDirectory("husi-delta-test-")

    @AfterTest
    fun cleanup() {
        tempDir.deleteRecursivelyBlocking()
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun deflateRaw(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(bytes)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun encodeBlockMapJson(blockMap: BlockMap): ByteArray =
        kxs.encodeToString(blockMap).encodeToByteArray()

    private fun makeFetcher(): RetrofitHttpFetcher {
        val roots = tempDir.resolve("roots.pem").apply { writeText("") }
        val client = AppHttpClient(rootsFile = roots)
        val retrofit = createAppRetrofit(client)
        return RetrofitHttpFetcher(retrofit.create<RawHttpApi>())
    }

    @Test
    fun `BlockMapCodec parses gzipped and embedded raw-deflate blockmaps`() {
        val map = BlockMap(
            version = "2",
            files = listOf(
                BlockMapFile(
                    name = "file",
                    offset = 0L,
                    checksums = listOf("aaa", "bbb"),
                    sizes = listOf(1024L, 512L),
                ),
            ),
        )
        val jsonBytes = encodeBlockMapJson(map)
        assertEquals(map, BlockMapCodec.parseGzip(gzip(jsonBytes)))

        val embeddedPayload = deflateRaw(jsonBytes)
        val appImageFile = tempDir.resolve("test.AppImage")
        DataOutputStream(appImageFile.outputStream()).use { out ->
            out.write(ByteArray(2048) { 7 })
            out.write(embeddedPayload)
            out.writeInt(embeddedPayload.size)
        }
        assertEquals(map, BlockMapCodec.readEmbedded(appImageFile))
    }

    @Test
    fun `BlockMapCodec rejects malformed gzip and mismatched block counts`() {
        assertFailsWith<DeltaUnavailableException> {
            BlockMapCodec.parseGzip(byteArrayOf(1, 2, 3))
        }
        val bad = BlockMap(
            version = "2",
            files = listOf(BlockMapFile("file", 0, checksums = listOf("a"), sizes = listOf(1L, 2L))),
        )
        assertFailsWith<DeltaUnavailableException> {
            BlockMapCodec.parseGzip(gzip(encodeBlockMapJson(bad)))
        }
    }

    @Test
    fun `DeltaPlan coalesces contiguous COPY and DOWNLOAD ranges`() {
        val oldMap = BlockMap(
            version = "2",
            files = listOf(
                BlockMapFile(
                    name = "file",
                    checksums = listOf("c0", "c1", "c2", "c3"),
                    sizes = listOf(100L, 100L, 100L, 100L),
                ),
            ),
        )
        val newMap = BlockMap(
            version = "2",
            files = listOf(
                BlockMapFile(
                    name = "file",
                    checksums = listOf("c0", "c1", "newA", "newB", "c3"),
                    sizes = listOf(100L, 100L, 80L, 70L, 100L),
                ),
            ),
        )
        val plan = DeltaPlan.compute(oldMap, newMap)
        assertEquals(
            listOf(
                Operation(OperationKind.COPY, 0L, 200L),
                Operation(OperationKind.DOWNLOAD, 200L, 350L),
                Operation(OperationKind.COPY, 300L, 400L),
            ),
            plan,
        )
        assertEquals(150L, DeltaPlan.downloadSize(plan))
        assertEquals(300L, DeltaPlan.copySize(plan))
    }

    @Test
    fun `DifferentialDownloader streams 206 ranges across redirect, caches target, and strips Authorization`() =
        runTest(dispatcher.scheduler) {
            val blockA = ByteArray(1024) { (it % 251).toByte() }
            val blockOldMiddle = ByteArray(1024) { 0x11 }
            val blockNewMiddle = ByteArray(1024) { 0x55 }
            val blockB = ByteArray(1024) { ((it * 3) % 251).toByte() }
            val blockTail = ByteArray(512) { 0x77 }

            val oldBytes = blockA + blockOldMiddle + blockB
            val newBytes = blockA + blockNewMiddle + blockB + blockTail

            val oldFile = tempDir.resolve("old.bin").apply { writeBytesBlocking(oldBytes) }
            val targetFile = tempDir.resolve("new.bin")

            val oldMap = BlockMap(
                "2",
                listOf(BlockMapFile("file", 0, listOf("bA", "bOldMid", "bB"), listOf(1024L, 1024L, 1024L))),
            )
            val newMap = BlockMap(
                "2",
                listOf(
                    BlockMapFile(
                        "file",
                        0,
                        listOf("bA", "bNewMid", "bB", "bTail"),
                        listOf(1024L, 1024L, 1024L, 512L),
                    ),
                ),
            )
            val plan = DeltaPlan.compute(oldMap, newMap)

            val redirectorRequests = CopyOnWriteArrayList<Pair<String, String?>>()
            val cdnRequests = CopyOnWriteArrayList<Pair<String, String?>>()

            val cdnServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            val cdnPort = cdnServer.address.port
            cdnServer.createContext("/cdn/new.bin") { exchange ->
                cdnRequests += exchange.requestURI.path to exchange.requestHeaders.getFirst("Authorization")
                val rangeHeader = exchange.requestHeaders.getFirst("Range")
                if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                    val [s, e] = rangeHeader.removePrefix("bytes=").split("-").map { it.toInt() }
                    val slice = newBytes.copyOfRange(s, e + 1)
                    exchange.responseHeaders.add("Content-Range", "bytes $s-$e/${newBytes.size}")
                    exchange.sendResponseHeaders(206, slice.size.toLong())
                    exchange.responseBody.use { it.write(slice) }
                } else {
                    exchange.sendResponseHeaders(200, newBytes.size.toLong())
                    exchange.responseBody.use { it.write(newBytes) }
                }
            }
            cdnServer.start()

            val redirectServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            val redirectPort = redirectServer.address.port
            redirectServer.createContext("/download/new.bin") { exchange ->
                redirectorRequests += exchange.requestURI.path to exchange.requestHeaders.getFirst("Authorization")
                exchange.responseHeaders.add("Location", "http://127.0.0.1:$cdnPort/cdn/new.bin")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            redirectServer.start()

            try {
                val downloader = DifferentialDownloader(makeFetcher())
                val transferred = downloader.download(
                    DeltaDownload(
                        url = "http://127.0.0.1:$redirectPort/download/new.bin",
                        oldFile = oldFile,
                        target = targetFile,
                        operations = plan,
                        expectedSize = newBytes.size.toLong(),
                        expectedSha256 = newBytes.toByteString().sha256().base64(),
                        expectedSha512 = newBytes.toByteString().sha512().base64(),
                        headers = mapOf("Authorization" to "Bearer secret-token"),
                    ),
                    onProgress = { _, _ -> },
                )

                assertEquals(1024L + 512L, transferred)
                assertContentEquals(newBytes, targetFile.readBytes())
                // First DOWNLOAD hit redirector once; second DOWNLOAD hit CDN directly.
                assertEquals(1, redirectorRequests.size)
                assertEquals("Bearer secret-token", redirectorRequests[0].second)
                assertEquals(2, cdnRequests.size)
                // Cross-origin redirect stripped Authorization on both CDN requests.
                assertTrue(cdnRequests.all { it.second == null })

                assertFailsWith<DeltaUnavailableException> {
                    downloader.download(
                        DeltaDownload(
                            url = "http://127.0.0.1:$redirectPort/download/new.bin",
                            oldFile = oldFile,
                            target = targetFile,
                            operations = plan,
                            expectedSize = newBytes.size.toLong(),
                            expectedSha256 = newBytes.toByteString().sha256().hex(),
                            headers = mapOf("Authorization" to "Bearer secret-token"),
                        ),
                        onProgress = { _, _ -> },
                    )
                }
            } finally {
                redirectServer.stop(0)
                cdnServer.stop(0)
            }
        }

    @Test
    fun `downloadDesktopAppUpdate falls back silently to full download when Range returns 200, 500, or corrupt bytes`() =
        runTest(dispatcher.scheduler) {
            val blockShared = ByteArray(1024) { (it % 241).toByte() }
            val blockOld = ByteArray(1024) { 0x22 }
            val blockNew = ByteArray(1024) { 0x33 }

            val oldBytes = blockShared + blockOld
            val newBytes = blockShared + blockNew
            val oldMapGzip = gzip(
                encodeBlockMapJson(BlockMap("2", listOf(BlockMapFile("file", 0, listOf("s", "o"), listOf(1024L, 1024L))))),
            )
            val newMapGzip = gzip(
                encodeBlockMapJson(BlockMap("2", listOf(BlockMapFile("file", 0, listOf("s", "n"), listOf(1024L, 1024L))))),
            )

            var rangeMode = "200"
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/fr.husi-2.0.0-linux-x86_64.AppImage") { exchange ->
                val rangeHeader = exchange.requestHeaders.getFirst("Range")
                if (rangeHeader != null) {
                    when (rangeMode) {
                        "200" -> {
                            exchange.sendResponseHeaders(200, newBytes.size.toLong())
                            exchange.responseBody.use { it.write(newBytes) }
                        }
                        "500" -> {
                            exchange.sendResponseHeaders(500, -1)
                            exchange.close()
                        }
                        "corrupt" -> {
                            val [s, e] = rangeHeader.removePrefix("bytes=").split("-").map { it.toInt() }
                            val corrupt = ByteArray(e - s + 1) { 0x7F }
                            exchange.sendResponseHeaders(206, corrupt.size.toLong())
                            exchange.responseBody.use { it.write(corrupt) }
                        }
                    }
                } else {
                    exchange.sendResponseHeaders(200, newBytes.size.toLong())
                    exchange.responseBody.use { it.write(newBytes) }
                }
            }
            server.createContext("/fr.husi-2.0.0-linux-x86_64.AppImage.blockmap") { exchange ->
                exchange.sendResponseHeaders(200, newMapGzip.size.toLong())
                exchange.responseBody.use { it.write(newMapGzip) }
            }
            server.createContext("/fr.husi-1.0.0-linux-x86_64.AppImage.blockmap") { exchange ->
                exchange.sendResponseHeaders(200, oldMapGzip.size.toLong())
                exchange.responseBody.use { it.write(oldMapGzip) }
            }
            server.start()

            try {
                val baseUrl = "http://127.0.0.1:${server.address.port}"
                val runningAppImage = tempDir.resolve("fr.husi-1.0.0-linux-x86_64.AppImage").apply {
                    writeBytesBlocking(oldBytes)
                }
                val fetcher = makeFetcher()
                for (mode in listOf("200", "500", "corrupt")) {
                    rangeMode = mode
                    val cacheDir = tempDir.resolve("cache-$mode")
                    val info = AppUpdateInfo(
                        version = "2.0.0",
                        releaseNotes = "notes",
                        releaseUrl = baseUrl,
                        downloadUrl = "$baseUrl/fr.husi-2.0.0-linux-x86_64.AppImage",
                        assetName = "fr.husi-2.0.0-linux-x86_64.AppImage",
                        sizeBytes = newBytes.size.toLong(),
                        sha256 = newBytes.toByteString().sha256().base64(),
                        blockmapUrl = "$baseUrl/fr.husi-2.0.0-linux-x86_64.AppImage.blockmap",
                        currentBlockmapUrl = "$baseUrl/fr.husi-1.0.0-linux-x86_64.AppImage.blockmap",
                    )
                    val downloaded = downloadDesktopAppUpdate(
                        info = info,
                        cacheDir = cacheDir,
                        httpFetcher = fetcher,
                        runningAppImageFile = { runningAppImage },
                        installedVersion = "1.0.0",
                    )
                    assertContentEquals(newBytes, downloaded.readBytes(), "Failed fallback for mode=$mode")
                }
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun `downloadDesktopAppUpdate caches Windows jbr zip on first download and uses delta on second update`() =
        runTest(dispatcher.scheduler) {
            val shared = ByteArray(2048) { (it % 199).toByte() }
            val v1Bytes = shared + ByteArray(512) { 0x01 }
            val v2Bytes = shared + ByteArray(512) { 0x02 }

            val v1MapGzip = gzip(
                encodeBlockMapJson(BlockMap("2", listOf(BlockMapFile("file", 0, listOf("shared", "v1"), listOf(2048L, 512L))))),
            )
            val v2MapGzip = gzip(
                encodeBlockMapJson(BlockMap("2", listOf(BlockMapFile("file", 0, listOf("shared", "v2"), listOf(2048L, 512L))))),
            )

            var v2RangeRequests = 0
            var v2FullRequests = 0
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/fr.husi-1.0.0-windows-amd64-jbr.zip") { exchange ->
                exchange.sendResponseHeaders(200, v1Bytes.size.toLong())
                exchange.responseBody.use { it.write(v1Bytes) }
            }
            server.createContext("/fr.husi-1.0.0-windows-amd64-jbr.zip.blockmap") { exchange ->
                exchange.sendResponseHeaders(200, v1MapGzip.size.toLong())
                exchange.responseBody.use { it.write(v1MapGzip) }
            }
            server.createContext("/fr.husi-2.0.0-windows-amd64-jbr.zip") { exchange ->
                val rangeHeader = exchange.requestHeaders.getFirst("Range")
                if (rangeHeader != null) {
                    v2RangeRequests++
                    val [s, e] = rangeHeader.removePrefix("bytes=").split("-").map { it.toInt() }
                    val slice = v2Bytes.copyOfRange(s, e + 1)
                    exchange.sendResponseHeaders(206, slice.size.toLong())
                    exchange.responseBody.use { it.write(slice) }
                } else {
                    v2FullRequests++
                    exchange.sendResponseHeaders(200, v2Bytes.size.toLong())
                    exchange.responseBody.use { it.write(v2Bytes) }
                }
            }
            server.createContext("/fr.husi-2.0.0-windows-amd64-jbr.zip.blockmap") { exchange ->
                exchange.sendResponseHeaders(200, v2MapGzip.size.toLong())
                exchange.responseBody.use { it.write(v2MapGzip) }
            }
            server.start()

            try {
                val baseUrl = "http://127.0.0.1:${server.address.port}"
                val cacheDir = tempDir.resolve("win-cache")
                val fetcher = makeFetcher()

                val v1Downloaded = downloadDesktopAppUpdate(
                    info = AppUpdateInfo(
                        version = "1.0.0",
                        releaseNotes = "",
                        releaseUrl = baseUrl,
                        downloadUrl = "$baseUrl/fr.husi-1.0.0-windows-amd64-jbr.zip",
                        assetName = "fr.husi-1.0.0-windows-amd64-jbr.zip",
                        sizeBytes = v1Bytes.size.toLong(),
                        sha256 = v1Bytes.toByteString().sha256().base64(),
                        blockmapUrl = "$baseUrl/fr.husi-1.0.0-windows-amd64-jbr.zip.blockmap",
                    ),
                    cacheDir = cacheDir,
                    httpFetcher = fetcher,
                    runningAppImageFile = { null },
                )
                assertContentEquals(v1Bytes, v1Downloaded.readBytes())

                val v2Downloaded = downloadDesktopAppUpdate(
                    info = AppUpdateInfo(
                        version = "2.0.0",
                        releaseNotes = "",
                        releaseUrl = baseUrl,
                        downloadUrl = "$baseUrl/fr.husi-2.0.0-windows-amd64-jbr.zip",
                        assetName = "fr.husi-2.0.0-windows-amd64-jbr.zip",
                        sizeBytes = v2Bytes.size.toLong(),
                        sha256 = v2Bytes.toByteString().sha256().base64(),
                        blockmapUrl = "$baseUrl/fr.husi-2.0.0-windows-amd64-jbr.zip.blockmap",
                    ),
                    cacheDir = cacheDir,
                    httpFetcher = fetcher,
                    runningAppImageFile = { null },
                )
                assertContentEquals(v2Bytes, v2Downloaded.readBytes())
                assertEquals(1, v2RangeRequests)
                assertEquals(0, v2FullRequests)
            } finally {
                server.stop(0)
            }
        }
}
