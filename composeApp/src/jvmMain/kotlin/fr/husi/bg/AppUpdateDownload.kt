package fr.husi.bg

import androidx.compose.ui.util.fastCoerceAtLeast
import fr.husi.ktx.deleteBlocking
import fr.husi.ktx.listFilesOrNull
import fr.husi.ktx.sha256
import fr.husi.ktx.sha512
import fr.husi.net.HttpFetchRequest
import fr.husi.net.HttpFetcher
import fr.husi.net.LocalHttpProxy
import fr.husi.net.buildUserAgent
import fr.husi.net.localHttpProxy
import fr.husi.net.resolveHttpFetcher
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.resolve
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.ByteString
import okio.ByteString.Companion.decodeBase64

private const val UPDATE_CACHE_DIR_NAME = "update"
internal const val SHA256_BYTE_LENGTH = 32
internal const val SHA512_BYTE_LENGTH = 64

internal fun appUpdateCacheDir(cacheDir: PlatformFile): PlatformFile = cacheDir.resolve(UPDATE_CACHE_DIR_NAME)

class AppUpdateSizeMismatch(expected: Long, actual: Long) :
    IllegalStateException("the downloaded package is $actual bytes, expected $expected")

class AppUpdateChecksumMismatch(expected: String, actual: String) :
    IllegalStateException("the downloaded package hashes to $actual, expected $expected")

internal class PlatformDeltaAttempt(
    val succeeded: Boolean,
    val context: Any? = null,
)

internal expect suspend fun tryPlatformDeltaDownload(
    info: AppUpdateInfo,
    assetName: String,
    downloadUrl: String,
    cacheDir: PlatformFile,
    targetFile: PlatformFile,
    httpFetcher: HttpFetcher,
    userAgent: String,
    proxy: LocalHttpProxy?,
    updateProgress: UpdateProgress,
): PlatformDeltaAttempt

internal expect suspend fun onPlatformUpdateDownloaded(
    info: AppUpdateInfo,
    assetName: String,
    cacheDir: PlatformFile,
    targetFile: PlatformFile,
    deltaContext: Any?,
    httpFetcher: HttpFetcher,
    userAgent: String,
    proxy: LocalHttpProxy?,
)

suspend fun downloadAppUpdate(
    info: AppUpdateInfo,
    cacheDir: PlatformFile,
    httpFetcher: HttpFetcher = resolveHttpFetcher(),
    updateProgress: UpdateProgress = {},
): PlatformFile = downloadAppUpdateWithDelta(
    info = info,
    cacheDir = cacheDir,
    httpFetcher = httpFetcher,
    updateProgress = updateProgress,
    tryDelta = ::tryPlatformDeltaDownload,
    onDownloaded = ::onPlatformUpdateDownloaded,
)

internal suspend fun downloadAppUpdateWithDelta(
    info: AppUpdateInfo,
    cacheDir: PlatformFile,
    httpFetcher: HttpFetcher = resolveHttpFetcher(),
    updateProgress: UpdateProgress = {},
    tryDelta: suspend (
        info: AppUpdateInfo,
        assetName: String,
        downloadUrl: String,
        cacheDir: PlatformFile,
        targetFile: PlatformFile,
        httpFetcher: HttpFetcher,
        userAgent: String,
        proxy: LocalHttpProxy?,
        updateProgress: UpdateProgress,
    ) -> PlatformDeltaAttempt,
    onDownloaded: suspend (
        info: AppUpdateInfo,
        assetName: String,
        cacheDir: PlatformFile,
        targetFile: PlatformFile,
        deltaContext: Any?,
        httpFetcher: HttpFetcher,
        userAgent: String,
        proxy: LocalHttpProxy?,
    ) -> Unit,
): PlatformFile = withContext(Dispatchers.IO) {
    val downloadUrl = requireNotNull(info.downloadUrl) { "no installable asset for this release" }
    val assetName = requireNotNull(info.assetName) { "no installable asset for this release" }

    val targetDir = appUpdateCacheDir(cacheDir).also {
        it.createDirectories()
    }
    targetDir.listFilesOrNull()?.forEach {
        it.deleteBlocking()
    }
    val targetFile = targetDir.resolve(assetName)
    val proxy = localHttpProxy()
    val userAgent = buildUserAgent()

    val deltaAttempt = tryDelta(
        info,
        assetName,
        downloadUrl,
        cacheDir,
        targetFile,
        httpFetcher,
        userAgent,
        proxy,
        updateProgress,
    )

    if (!deltaAttempt.succeeded) {
        val request = HttpFetchRequest(
            url = downloadUrl,
            userAgent = userAgent,
            headers = info.headers,
            noOverallDeadline = true,
            proxy = proxy,
        )
        httpFetcher.download(request, targetFile) { copiedBytes, contentLength ->
            // The release metadata knows the size even when the server omits it.
            val totalBytes = if (info.sizeBytes > 0) {
                info.sizeBytes
            } else {
                contentLength
            }
            if (totalBytes > 0) {
                updateProgress(copiedBytes * 100f / totalBytes)
            }
        }
        verifyDownloadedFile(targetFile, info)
    }

    onDownloaded(
        info,
        assetName,
        cacheDir,
        targetFile,
        deltaAttempt.context,
        httpFetcher,
        userAgent,
        proxy,
    )

    targetFile
}

private fun verifyDownloadedFile(targetFile: PlatformFile, info: AppUpdateInfo) {
    val downloadedSize = targetFile.size().fastCoerceAtLeast(0)
    val expectedSize = info.sizeBytes
    if (downloadedSize == 0L || (expectedSize > 0L && downloadedSize != expectedSize)) {
        targetFile.deleteBlocking()
        throw AppUpdateSizeMismatch(expectedSize, downloadedSize)
    }

    info.sha256?.let { expectedHash ->
        val expectedBytes = try {
            decodeBase64Digest(expectedHash, SHA256_BYTE_LENGTH)
        } catch (e: IllegalArgumentException) {
            targetFile.deleteBlocking()
            throw AppUpdateChecksumMismatch(expectedHash, e.message ?: "invalid expected sha256")
        }
        val actualDigest = targetFile.sha256()
        if (actualDigest != expectedBytes) {
            targetFile.deleteBlocking()
            throw AppUpdateChecksumMismatch(expectedHash, actualDigest.base64())
        }
    }

    info.sha512?.let { expectedHash ->
        val expectedBytes = try {
            decodeBase64Digest(expectedHash, SHA512_BYTE_LENGTH)
        } catch (e: IllegalArgumentException) {
            targetFile.deleteBlocking()
            throw AppUpdateChecksumMismatch(expectedHash, e.message ?: "invalid expected sha512")
        }
        val actualDigest = targetFile.sha512()
        if (actualDigest != expectedBytes) {
            targetFile.deleteBlocking()
            throw AppUpdateChecksumMismatch(expectedHash, actualDigest.base64())
        }
    }
}

internal fun decodeBase64Digest(expected: String, expectedByteLength: Int): ByteString {
    val trimmed = expected.trim()
    val decoded = trimmed.decodeBase64()
        ?: throw IllegalArgumentException("Invalid base64 checksum format")
    if (decoded.size != expectedByteLength) {
        throw IllegalArgumentException(
            "Invalid checksum length: ${decoded.size} bytes, expected $expectedByteLength",
        )
    }
    return decoded
}


