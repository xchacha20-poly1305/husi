@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.bg

import fr.husi.BuildConfig
import fr.husi.bg.update.delta.BlockMap
import fr.husi.bg.update.delta.BlockMapCodec
import fr.husi.bg.update.delta.DeltaDownload
import fr.husi.bg.update.delta.DeltaPlan
import fr.husi.bg.update.delta.DeltaUnavailableException
import fr.husi.bg.update.delta.DifferentialDownloader
import fr.husi.bg.update.delta.OperationKind
import fr.husi.bg.update.delta.UpdateBlockmapCache
import fr.husi.ktx.Logs
import fr.husi.ktx.deleteBlocking
import fr.husi.net.HttpFetchRequest
import fr.husi.net.HttpFetcher
import fr.husi.net.LocalHttpProxy
import fr.husi.net.resolveHttpFetcher
import fr.husi.platform.DesktopInstallKind
import fr.husi.platform.DesktopPackageEnvironment
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.CancellationException
import java.io.IOException

private const val APPIMAGE_SUFFIX = ".AppImage"
private const val WINDOWS_JBR_ZIP_SUFFIX = "-jbr.zip"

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
): PlatformDeltaAttempt = tryDesktopDeltaDownload(
    info = info,
    assetName = assetName,
    downloadUrl = downloadUrl,
    cacheDir = cacheDir,
    targetFile = targetFile,
    httpFetcher = httpFetcher,
    userAgent = userAgent,
    proxy = proxy,
    runningAppImageFile = ::resolveRunningAppImageFile,
    installedVersion = BuildConfig.VERSION_NAME,
    updateProgress = updateProgress,
)

internal actual suspend fun onPlatformUpdateDownloaded(
    info: AppUpdateInfo,
    assetName: String,
    cacheDir: PlatformFile,
    targetFile: PlatformFile,
    deltaContext: Any?,
    httpFetcher: HttpFetcher,
    userAgent: String,
    proxy: LocalHttpProxy?,
) {
    cacheDesktopBasisAfterSuccess(
        assetName = assetName,
        info = info,
        targetFile = targetFile,
        basisCache = UpdateBlockmapCache.forCacheDir(cacheDir),
        prefetchedNewBlockmap = deltaContext as? ByteArray,
        httpFetcher = httpFetcher,
        userAgent = userAgent,
        proxy = proxy,
    )
}

internal suspend fun downloadDesktopAppUpdate(
    info: AppUpdateInfo,
    cacheDir: PlatformFile,
    httpFetcher: HttpFetcher = resolveHttpFetcher(),
    runningAppImageFile: () -> PlatformFile? = ::resolveRunningAppImageFile,
    installedVersion: String = BuildConfig.VERSION_NAME,
    updateProgress: UpdateProgress = {},
): PlatformFile = downloadAppUpdateWithDelta(
    info = info,
    cacheDir = cacheDir,
    httpFetcher = httpFetcher,
    updateProgress = updateProgress,
    tryDelta = { deltaInfo, assetName, downloadUrl, dir, target, fetcher, ua, proxy, onProgress ->
        tryDesktopDeltaDownload(
            info = deltaInfo,
            assetName = assetName,
            downloadUrl = downloadUrl,
            cacheDir = dir,
            targetFile = target,
            httpFetcher = fetcher,
            userAgent = ua,
            proxy = proxy,
            runningAppImageFile = runningAppImageFile,
            installedVersion = installedVersion,
            updateProgress = onProgress,
        )
    },
    onDownloaded = ::onPlatformUpdateDownloaded,
)

private fun resolveRunningAppImageFile(): PlatformFile? {
    val kind = DesktopPackageEnvironment.current.installKind
    return (kind as? DesktopInstallKind.LinuxAppImage)?.appImageFile
}

private suspend fun tryDesktopDeltaDownload(
    info: AppUpdateInfo,
    assetName: String,
    downloadUrl: String,
    cacheDir: PlatformFile,
    targetFile: PlatformFile,
    httpFetcher: HttpFetcher,
    userAgent: String,
    proxy: LocalHttpProxy?,
    runningAppImageFile: () -> PlatformFile?,
    installedVersion: String,
    updateProgress: UpdateProgress,
): PlatformDeltaAttempt {
    val blockmapUrl = info.blockmapUrl ?: return PlatformDeltaAttempt(succeeded = false)
    if (info.sha256 == null && info.sha512 == null) {
        return PlatformDeltaAttempt(succeeded = false)
    }

    val basisCache = UpdateBlockmapCache.forCacheDir(cacheDir)
    val basis = resolveDeltaBasis(
        assetName = assetName,
        info = info,
        basisCache = basisCache,
        runningAppImageFile = runningAppImageFile,
        installedVersion = installedVersion,
        httpFetcher = httpFetcher,
        userAgent = userAgent,
        proxy = proxy,
    ) ?: return PlatformDeltaAttempt(succeeded = false)

    val newBlockmapBytes = try {
        httpFetcher.fetchBytes(
            HttpFetchRequest(
                url = blockmapUrl,
                userAgent = userAgent,
                headers = info.headers,
                proxy = proxy,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logs.w("failed to fetch new blockmap $blockmapUrl, falling back to full download", e)
        return PlatformDeltaAttempt(succeeded = false)
    }
    if (newBlockmapBytes.isEmpty()) {
        return PlatformDeltaAttempt(succeeded = false)
    }

    return try {
        val newBlockMap = BlockMapCodec.parseGzip(newBlockmapBytes)
        val plan = DeltaPlan.compute(basis.oldBlockMap, newBlockMap)
        val downloadBytes = DeltaPlan.downloadSize(plan)
        val hasCopy = plan.any { it.kind == OperationKind.COPY }
        if (!hasCopy || (info.sizeBytes in 1..downloadBytes)) {
            Logs.i("delta plan offers no bandwidth savings for $assetName, using full download")
            return PlatformDeltaAttempt(succeeded = false, context = newBlockmapBytes)
        }
        val reusePercent = (DeltaPlan.reuseRatio(plan) * 100.0).toInt()
        Logs.i("running delta update for $assetName (reuse=$reusePercent%, transfer=$downloadBytes bytes)")

        val downloader = DifferentialDownloader(httpFetcher = httpFetcher, userAgent = userAgent)
        downloader.download(
            DeltaDownload(
                url = downloadUrl,
                oldFile = basis.oldFile,
                target = targetFile,
                operations = plan,
                expectedSize = info.sizeBytes,
                expectedSha256 = info.sha256,
                expectedSha512 = info.sha512,
                headers = info.headers,
                proxy = proxy,
            ),
        ) { transferred, total ->
            if (total > 0L) {
                updateProgress(transferred * 100f / total)
            }
        }
        PlatformDeltaAttempt(succeeded = true, context = newBlockmapBytes)
    } catch (e: CancellationException) {
        throw e
    } catch (e: DeltaUnavailableException) {
        Logs.w("delta download unavailable for $assetName, falling back to full download", e)
        targetFile.deleteBlocking()
        PlatformDeltaAttempt(succeeded = false, context = newBlockmapBytes)
    } catch (e: IOException) {
        Logs.w("delta download IO error for $assetName, falling back to full download", e)
        targetFile.deleteBlocking()
        PlatformDeltaAttempt(succeeded = false, context = newBlockmapBytes)
    }
}

private class ResolvedDeltaBasis(
    val oldFile: PlatformFile,
    val oldBlockMap: BlockMap,
)

private suspend fun resolveDeltaBasis(
    assetName: String,
    info: AppUpdateInfo,
    basisCache: UpdateBlockmapCache,
    runningAppImageFile: () -> PlatformFile?,
    installedVersion: String,
    httpFetcher: HttpFetcher,
    userAgent: String,
    proxy: LocalHttpProxy?,
): ResolvedDeltaBasis? {
    if (assetName.endsWith(APPIMAGE_SUFFIX, ignoreCase = true)) {
        val runningFile = runningAppImageFile() ?: return null
        if (!runningFile.isRegularFile() || runningFile.size() <= 0L) {
            return null
        }

        val embedded = runCatching { BlockMapCodec.readEmbedded(runningFile) }.getOrNull()
        if (embedded != null) {
            return ResolvedDeltaBasis(runningFile, embedded)
        }

        val cached = basisCache.read()
        val normalizedInstalled = installedVersion.trim().removePrefix("v")
        val cachedBytes = ifOrNull(
            cached != null
                && cached.extension == "appimage"
                && (cached.version.isBlank() || cached.version.trim().removePrefix("v") == normalizedInstalled)
        ) {
            basisCache.readBlockMapBytes()
        }
        if (cachedBytes != null) {
            val parsed = runCatching { BlockMapCodec.parseGzip(cachedBytes) }.getOrNull()
            if (parsed != null) {
                return ResolvedDeltaBasis(runningFile, parsed)
            }
        }

        val currentBlockmapUrl = info.currentBlockmapUrl ?: return null
        val fetchedBytes = try {
            httpFetcher.fetchBytes(
                HttpFetchRequest(
                    url = currentBlockmapUrl,
                    userAgent = userAgent,
                    headers = info.headers,
                    proxy = proxy,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        if (fetchedBytes.isEmpty()) return null
        val parsed = runCatching { BlockMapCodec.parseGzip(fetchedBytes) }.getOrNull() ?: return null
        basisCache.storeBlockMapOnly(
            fileName = runningFile.name,
            version = installedVersion,
            blockMapGzip = fetchedBytes,
        )
        return ResolvedDeltaBasis(runningFile, parsed)
    }

    if (assetName.endsWith(WINDOWS_JBR_ZIP_SUFFIX, ignoreCase = true)) {
        val cached = basisCache.read() ?: return null
        if (!cached.fileName.endsWith(WINDOWS_JBR_ZIP_SUFFIX, ignoreCase = true)) {
            return null
        }
        val oldArtifact = basisCache.artifact.takeIf { it.isRegularFile() && it.size() > 0L } ?: return null
        val oldMapBytes = basisCache.readBlockMapBytes() ?: return null
        val parsed = runCatching { BlockMapCodec.parseGzip(oldMapBytes) }.getOrNull() ?: return null
        return ResolvedDeltaBasis(oldArtifact, parsed)
    }

    return null
}

private suspend fun cacheDesktopBasisAfterSuccess(
    assetName: String,
    info: AppUpdateInfo,
    targetFile: PlatformFile,
    basisCache: UpdateBlockmapCache,
    prefetchedNewBlockmap: ByteArray?,
    httpFetcher: HttpFetcher,
    userAgent: String,
    proxy: LocalHttpProxy?,
) {
    val isAppImage = assetName.endsWith(APPIMAGE_SUFFIX, ignoreCase = true)
    val isWinJbrZip = assetName.endsWith(WINDOWS_JBR_ZIP_SUFFIX, ignoreCase = true)
    if (!isAppImage && !isWinJbrZip) {
        return
    }
    val blockmapUrl = info.blockmapUrl ?: return

    val blockmapBytes = prefetchedNewBlockmap ?: try {
        httpFetcher.fetchBytes(
            HttpFetchRequest(
                url = blockmapUrl,
                userAgent = userAgent,
                headers = info.headers,
                proxy = proxy,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return
    }
    if (blockmapBytes.isEmpty()) return
    if (runCatching { BlockMapCodec.parseGzip(blockmapBytes) }.isFailure) {
        return
    }

    if (isAppImage) {
        basisCache.storeBlockMapOnly(assetName, info.version, blockmapBytes)
    } else {
        basisCache.storeArtifactAndBlockMap(targetFile, assetName, info.version, blockmapBytes)
    }
}
