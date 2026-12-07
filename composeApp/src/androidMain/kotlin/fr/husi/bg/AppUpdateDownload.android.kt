package fr.husi.bg

import fr.husi.net.HttpFetcher
import fr.husi.net.LocalHttpProxy
import io.github.vinceglb.filekit.PlatformFile

internal actual suspend fun tryPlatformDeltaDownload(
    info: AppUpdateInfo,
    assetName: String,
    downloadUrl: String,
    cacheDir: PlatformFile,
    targetFile: PlatformFile,
    httpFetcher: HttpFetcher,
    userAgent: String,
    proxy: LocalHttpProxy?,
    updateProgress: UpdateProgress,
): PlatformDeltaAttempt = PlatformDeltaAttempt(succeeded = false)

internal actual suspend fun onPlatformUpdateDownloaded(
    info: AppUpdateInfo,
    assetName: String,
    cacheDir: PlatformFile,
    targetFile: PlatformFile,
    deltaContext: Any?,
    httpFetcher: HttpFetcher,
    userAgent: String,
    proxy: LocalHttpProxy?,
) = Unit
