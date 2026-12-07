package fr.husi.bg

import fr.husi.ktx.deleteRecursivelyBlocking
import fr.husi.ktx.outputStream
import fr.husi.ktx.sha256Hex
import fr.husi.test.HusiHttpKoinTest
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.resolve
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val ASSET_NAME = "husi-9.9.9-arm64-v8a.apk"

private const val ASSET_SIZE = 4096L

private const val ASSET_SHA256 =
    "ad7facb2586fc6e966c004d7d1d16b024f5805ff7cb47c7a85dabd8b48892ca7"

private val ASSET_SHA256_BASE64 = ASSET_SHA256.decodeHex().base64()
private val ASSET_SHA512_BASE64 = MessageDigest.getInstance("SHA-512")
    .digest(ByteArray(ASSET_SIZE.toInt()))
    .toByteString()
    .base64()

class AppUpdateDownloadTest : HusiHttpKoinTest() {

    private val cacheDir: PlatformFile = PlatformFile(createTempDirectory("husi-update-test").toString())

    @AfterTest
    fun removeCacheDir() {
        cacheDir.deleteRecursivelyBlocking()
    }

    private fun info(
        sizeBytes: Long = ASSET_SIZE,
        sha256: String? = null,
        sha512: String? = null,
    ) = AppUpdateInfo(
        version = "9.9.9",
        releaseNotes = "release notes",
        releaseUrl = "https://example.invalid/9.9.9",
        downloadUrl = "https://example.invalid/$ASSET_NAME",
        assetName = ASSET_NAME,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        sha512 = sha512,
    )

    @Test
    fun `download keeps a package whose size matches the release asset`() = runTest {
        fakeHttp.nextDownloadBytes = ASSET_SIZE

        val apk = downloadAppUpdate(info(), cacheDir, fakeHttp)

        assertEquals(ASSET_NAME, apk.name)
        assertEquals(ASSET_SIZE, apk.size())
    }

    @Test
    fun `download asks for no overall timeout`() = runTest {
        fakeHttp.nextDownloadBytes = ASSET_SIZE

        downloadAppUpdate(info(), cacheDir, fakeHttp)

        assertEquals(true, fakeHttp.lastRequest?.noOverallDeadline)
    }

    @Test
    fun `download rejects and deletes a truncated package`() = runTest {
        fakeHttp.nextDownloadBytes = ASSET_SIZE
        fakeHttp.nextWrittenBytes = ASSET_SIZE / 2

        assertFailsWith<AppUpdateSizeMismatch> {
            downloadAppUpdate(info(), cacheDir, fakeHttp)
        }

        assertFalse(appUpdateCacheDir(cacheDir).resolve(ASSET_NAME).exists())
    }

    @Test
    fun `download rejects an empty package when the release size is unknown`() = runTest {
        fakeHttp.nextDownloadBytes = 0L

        assertFailsWith<AppUpdateSizeMismatch> {
            downloadAppUpdate(info(sizeBytes = 0L), cacheDir, fakeHttp)
        }
    }

    @Test
    fun `download accepts any non empty package when the release size is unknown`() = runTest {
        fakeHttp.nextDownloadBytes = ASSET_SIZE

        val apk = downloadAppUpdate(info(sizeBytes = 0L), cacheDir, fakeHttp)

        assertEquals(ASSET_SIZE, apk.size())
    }

    @Test
    fun `download clears the cache directory before writing`() = runTest {
        val stale = appUpdateCacheDir(cacheDir).also { it.createDirectories() }.resolve("husi-1.0.0-x86.apk")
        stale.outputStream().use {
            it.write(ByteArray(8))
        }
        val partial = appUpdateCacheDir(cacheDir).resolve(ASSET_NAME)
        partial.outputStream().use {
            it.write(ByteArray(8))
        }
        fakeHttp.nextDownloadBytes = ASSET_SIZE

        val apk = downloadAppUpdate(info(), cacheDir, fakeHttp)

        assertFalse(stale.exists())
        assertTrue(apk.exists())
        assertEquals(ASSET_SIZE, apk.size())
    }

    @Test
    fun `download keeps a package whose sha256 matches the base64 digest`() = runTest {
        fakeHttp.nextDownloadBytes = ASSET_SIZE

        val apk = downloadAppUpdate(info(sha256 = ASSET_SHA256_BASE64), cacheDir, fakeHttp)

        assertEquals(ASSET_SHA256, apk.sha256Hex())
    }

    @Test
    fun `download keeps a package whose sha512 matches the base64 digest`() = runTest {
        fakeHttp.nextDownloadBytes = ASSET_SIZE

        val apk = downloadAppUpdate(info(sha512 = ASSET_SHA512_BASE64), cacheDir, fakeHttp)

        assertEquals(ASSET_SIZE, apk.size())
    }

    @Test
    fun `download rejects hex checksums and mismatched base64 checksums`() = runTest {
        fakeHttp.nextDownloadBytes = ASSET_SIZE

        assertFailsWith<AppUpdateChecksumMismatch> {
            downloadAppUpdate(info(sha256 = ASSET_SHA256), cacheDir, fakeHttp)
        }
        assertFalse(appUpdateCacheDir(cacheDir).resolve(ASSET_NAME).exists())

        assertFailsWith<AppUpdateChecksumMismatch> {
            downloadAppUpdate(info(sha256 = ByteArray(32).toByteString().base64().replace('A', 'B')), cacheDir, fakeHttp)
        }
        assertFalse(appUpdateCacheDir(cacheDir).resolve(ASSET_NAME).exists())

        assertFailsWith<AppUpdateChecksumMismatch> {
            downloadAppUpdate(info(sha512 = "00".repeat(64)), cacheDir, fakeHttp)
        }
        assertFalse(appUpdateCacheDir(cacheDir).resolve(ASSET_NAME).exists())
    }

    @Test
    fun `download reports progress against the release size when the server sends no length`() =
        runTest {
            fakeHttp.nextDownloadBytes = 0L
            fakeHttp.nextWrittenBytes = ASSET_SIZE
            fakeHttp.nextChunkCount = 1
            val progress = mutableListOf<Float>()

            downloadAppUpdate(info(), cacheDir, fakeHttp, updateProgress = { progress.add(it) })

            assertEquals(listOf(100f), progress)
        }
}
