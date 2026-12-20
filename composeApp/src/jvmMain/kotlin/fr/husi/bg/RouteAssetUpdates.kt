package fr.husi.bg

import fr.husi.RuleProvider
import fr.husi.database.AssetEntity
import fr.husi.database.DataStore
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.copyNewFileTo
import fr.husi.ktx.deleteBlocking
import fr.husi.ktx.deleteOnExit
import fr.husi.ktx.readText
import fr.husi.ktx.renameTo
import fr.husi.ktx.unpackArchive
import fr.husi.ktx.writeText
import fr.husi.net.HTTP_TIMEOUT
import fr.husi.net.HttpFetchRequest
import fr.husi.net.HttpFetcher
import fr.husi.net.HttpRequestOptions
import fr.husi.net.buildUserAgent
import fr.husi.net.localHttpProxy
import fr.husi.net.requireOkBody
import fr.husi.net.resolveHttpFetcher
import fr.husi.net.withHttpDeadline
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.parent
import io.github.vinceglb.filekit.resolve
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

internal typealias UpdateProgress = (Float) -> Unit

private val assetVersionFormat = LocalDateTime.Format {
    year()
    monthNumber()
    day()
    hour()
    minute()
    second()
    secondFraction(fixedLength = 3)
}

const val ROUTE_GEO_DIR_NAME = "geo"

/** Where the bundled/managed rule-set pack lives. May not exist yet. */
internal fun routeGeoDir(externalAssetsDir: PlatformFile): PlatformFile {
    return externalAssetsDir.resolve(ROUTE_GEO_DIR_NAME)
}

/** [routeGeoDir], created on the way out, for callers that are about to write into it. */
internal fun createRouteGeoDir(externalAssetsDir: PlatformFile): PlatformFile {
    return routeGeoDir(externalAssetsDir).apply {
        createDirectories()
    }
}

const val ROUTE_CUSTOM_GEO_DIR_NAME = "geo-custom"

/** Where user-supplied rule sets (rows in the assets table) live. May not exist yet. */
internal fun routeCustomGeoDir(externalAssetsDir: PlatformFile): PlatformFile {
    return externalAssetsDir.resolve(ROUTE_CUSTOM_GEO_DIR_NAME)
}

/** [routeCustomGeoDir], created on the way out, for callers that are about to write into it. */
internal fun createRouteCustomGeoDir(externalAssetsDir: PlatformFile): PlatformFile {
    return routeCustomGeoDir(externalAssetsDir).apply {
        createDirectories()
    }
}

internal fun migrateCustomRouteAssets(externalAssetsDir: PlatformFile, assetNames: List<String>) {
    val geoDir = routeGeoDir(externalAssetsDir)
    val customGeoDir = routeCustomGeoDir(externalAssetsDir)
    var customDirCreated = false
    for (name in assetNames) {
        val _ = runCatching {
            val source = geoDir.resolve(name)
            if (!source.isRegularFile()) {
                return@runCatching
            }
            val destination = customGeoDir.resolve(name)
            if (destination.exists()) {
                return@runCatching
            }
            if (!customDirCreated) {
                customGeoDir.createDirectories()
                customDirCreated = true
            }
            if (source.renameTo(destination)) {
                return@runCatching
            }
            if (destination.exists()) {
                return@runCatching
            }
            source.copyNewFileTo(destination)
            source.deleteBlocking()
        }
    }
}

internal fun routeVersionFiles(externalAssetsDir: PlatformFile): List<PlatformFile> {
    return listOf(
        externalAssetsDir.resolve("geoip.version.txt"),
        externalAssetsDir.resolve("geosite.version.txt"),
    )
}

internal fun routeAssetVersionFile(externalAssetsDir: PlatformFile, assetName: String): PlatformFile {
    return externalAssetsDir.resolve("$assetName.version.txt")
}

internal fun currentAssetVersionText(): String {
    return assetVersionFormat.format(
        Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()),
    )
}

internal suspend fun updateManagedRouteAssets(
    externalAssetsDir: PlatformFile,
    cacheDir: PlatformFile,
    checkedAtSeconds: Long = currentEpochSeconds(),
    updateProgress: UpdateProgress = {},
) {
    val destinationDir = createRouteGeoDir(externalAssetsDir)
    val versionFiles = routeVersionFiles(externalAssetsDir)
    val updater = when (val provider = DataStore.rulesProvider.get()) {
        RuleProvider.CUSTOM -> CustomAssetUpdater(
            versionFiles = versionFiles,
            updateProgress = updateProgress,
            cacheDir = cacheDir,
            destinationDir = destinationDir,
            links = DataStore.customRuleProvider.get().lines().filter { it.isNotBlank() },
        )
        RuleProvider.RUNETFREEDOM -> GithubReleaseZipUpdater(
            versionFiles = versionFiles,
            updateProgress = updateProgress,
            cacheDir = cacheDir,
            destinationDir = destinationDir,
            source = GithubReleaseSource(
                repository = GithubRepository(
                    author = "runetfreedom",
                    name = "russia-v2ray-rules-dat",
                ),
                assetName = "sing-box.zip",
                versionFile = versionFiles[0],
            ),
        )
        else -> GithubAssetUpdater(
            versionFiles = versionFiles,
            updateProgress = updateProgress,
            cacheDir = cacheDir,
            destinationDir = destinationDir,
            sources = buildGithubAssetSources(provider, versionFiles),
            useUnstableBranch = RuleProvider.hasUnstableBranch(provider),
        )
    }

    try {
        updater.runUpdateIfAvailable()
        DataStore.routeAssetsLastUpdated.set(checkedAtSeconds)
    } catch (e: NoUpdateException) {
        DataStore.routeAssetsLastUpdated.set(checkedAtSeconds)
        throw e
    }
}

internal suspend fun updateSingleRouteAsset(
    asset: AssetEntity,
    externalAssetsDir: PlatformFile,
    updateProgress: UpdateProgress = {},
): String {
    val targetFile = createRouteCustomGeoDir(externalAssetsDir).resolve(asset.name)

    val request = HttpFetchRequest(
        url = asset.url,
        userAgent = buildUserAgent(),
        noOverallDeadline = true,
        proxy = localHttpProxy(),
    )
    resolveHttpFetcher().download(request, targetFile) { copiedBytes, contentLength ->
        if (contentLength > 0) {
            updateProgress(copiedBytes * 100f / contentLength)
        }
    }

    val version = currentAssetVersionText()
    routeAssetVersionFile(externalAssetsDir, asset.name).writeText(version)
    return version
}

internal class NoUpdateException : Exception()

internal data class GithubRepository(
    val author: String,
    val name: String,
    val branch: String = "rule-set",
    val unstableBranch: String? = null,
) {
    val fullName: String
        get() = "$author/$name"

    fun resolveBranch(useUnstableBranch: Boolean): String {
        return if (useUnstableBranch && unstableBranch != null) {
            unstableBranch
        } else {
            branch
        }
    }
}

internal data class GithubAssetSource(
    val repository: GithubRepository,
    val versionFile: PlatformFile,
)

internal data class GithubReleaseSource(
    val repository: GithubRepository,
    val assetName: String,
    val versionFile: PlatformFile,
)

internal fun buildGithubAssetSources(provider: Int, versionFiles: List<PlatformFile>): List<GithubAssetSource> {
    return when (provider) {
        RuleProvider.OFFICIAL -> listOf(
            GithubAssetSource(
                repository = GithubRepository(
                    author = "SagerNet",
                    name = "sing-geoip",
                ),
                versionFile = versionFiles[0],
            ),
            GithubAssetSource(
                repository = GithubRepository(
                    author = "SagerNet",
                    name = "sing-geosite",
                    unstableBranch = "rule-set-unstable",
                ),
                versionFile = versionFiles[1],
            ),
        )

        RuleProvider.LOYALSOLDIER -> listOf(
            GithubAssetSource(
                repository = GithubRepository(
                    author = "1715173329",
                    name = "sing-geoip",
                ),
                versionFile = versionFiles[0],
            ),
            GithubAssetSource(
                repository = GithubRepository(
                    author = "1715173329",
                    name = "sing-geosite",
                    unstableBranch = "rule-set-unstable",
                ),
                versionFile = versionFiles[1],
            ),
        )

        RuleProvider.CHOCOLATE4U -> listOf(
            GithubAssetSource(
                repository = GithubRepository(
                    author = "Chocolate4U",
                    name = "Iran-sing-box-rules",
                ),
                versionFile = versionFiles[0],
            ),
        )

        else -> throw IllegalStateException("Unknown provider $provider")
    }
}

internal fun githubCodloadTarGzUrl(fullName: String, branchName: String): String =
    "https://codeload.github.com/$fullName/tar.gz/refs/heads/$branchName"

internal sealed class UpdateInfo {
    data class Github(val source: GithubAssetSource, val newVersion: String) : UpdateInfo()
    data class Custom(val link: String) : UpdateInfo()
}

internal abstract class AssetsUpdater(
    val versionFiles: List<PlatformFile>,
    val updateProgress: UpdateProgress,
    val cacheDir: PlatformFile,
    val destinationDir: PlatformFile,
    private val httpFetcher: HttpFetcher = resolveHttpFetcher(),
) {
    suspend fun request(url: String): HttpFetchRequest = HttpFetchRequest(
        url = url,
        userAgent = buildUserAgent(),
        proxy = localHttpProxy(),
    )

    /**
     * [request] for a rule set archive download, which must not be cut off by an
     * overall deadline; the small version and API requests keep the default one.
     */
    suspend fun downloadRequest(url: String): HttpFetchRequest =
        request(url).copy(noOverallDeadline = true)

    protected suspend fun download(url: String, target: PlatformFile) {
        httpFetcher.download(downloadRequest(url), target)
    }

    suspend fun runUpdateIfAvailable() {
        val updatesToPerform = check()

        if (updatesToPerform.isNotEmpty()) {
            performUpdate(updatesToPerform)
        } else {
            throw NoUpdateException()
        }
    }

    internal abstract suspend fun check(): List<UpdateInfo>

    internal abstract suspend fun performUpdate(updates: List<UpdateInfo>)
}

internal class CustomAssetUpdater(
    versionFiles: List<PlatformFile>,
    updateProgress: UpdateProgress,
    cacheDir: PlatformFile,
    destinationDir: PlatformFile,
    val links: List<String>,
    httpFetcher: HttpFetcher = resolveHttpFetcher(),
) : AssetsUpdater(versionFiles, updateProgress, cacheDir, destinationDir, httpFetcher) {

    override suspend fun check(): List<UpdateInfo> = links.map { link ->
        UpdateInfo.Custom(link)
    }

    override suspend fun performUpdate(updates: List<UpdateInfo>) {
        val cacheFiles = ArrayList<PlatformFile>(updates.size)

        try {
            updateProgress(35f)
            for ([index, update] in updates.withIndex()) {
                update as UpdateInfo.Custom
                val cacheFile = cacheDir.resolve("custom_asset_$index.tmp")
                cacheFile.parent()?.createDirectories()
                cacheFile.deleteOnExit()

                download(update.link, cacheFile)
                cacheFiles.add(cacheFile)
            }

            updateProgress(25f)
            for (file in cacheFiles) {
                unpackArchive(file, destinationDir)
            }

            updateProgress(25f)
            for (versionFile in versionFiles) {
                versionFile.writeText("custom")
            }
            updateProgress(15f)
        } finally {
            for (file in cacheFiles) {
                val _ = file.runCatching {
                    delete()
                }
            }
        }
    }
}

internal class GithubAssetUpdater(
    versionFiles: List<PlatformFile>,
    updateProgress: UpdateProgress,
    cacheDir: PlatformFile,
    destinationDir: PlatformFile,
    val sources: List<GithubAssetSource>,
    val useUnstableBranch: Boolean,
    httpFetcher: HttpFetcher = resolveHttpFetcher(),
    private val gitHubApi: GitHubApi = resolveGitHubApi(),
) : AssetsUpdater(versionFiles, updateProgress, cacheDir, destinationDir, httpFetcher) {

    override suspend fun check(): List<UpdateInfo> {
        val updatesNeeded = mutableListOf<UpdateInfo.Github>()

        for (source in sources) {
            val latestVersion = fetchVersion(source.repository)
            val currentVersion = source.versionFile.takeIf(PlatformFile::isRegularFile)
                ?.readText()
                ?.trim()
                .orEmpty()

            if (latestVersion.isNotEmpty() && latestVersion != currentVersion) {
                updatesNeeded.add(UpdateInfo.Github(source, latestVersion))
                updateProgress(5f)
            }
        }
        return updatesNeeded
    }

    override suspend fun performUpdate(updates: List<UpdateInfo>) {
        val cacheFiles = ArrayList<PlatformFile>(updates.size)
        val progressTotalDownload = 60f
        val progressTotalUnpack = 25f

        try {
            val progressPerDownload = progressTotalDownload / updates.size
            for (update in updates) {
                update as UpdateInfo.Github
                val source = update.source
                val branchName = source.repository.resolveBranch(useUnstableBranch)
                val url = githubCodloadTarGzUrl(source.repository.fullName, branchName)
                val cacheFile = cacheDir.resolve(
                    "${source.repository.fullName.replace('/', '_')}-${update.newVersion}.tmp",
                )
                cacheFile.parent()?.createDirectories()
                cacheFile.deleteOnExit()

                download(url, cacheFile)
                cacheFiles.add(cacheFile)

                updateProgress(progressPerDownload)
            }

            val progressPerUnpack = progressTotalUnpack / cacheFiles.size
            for (file in cacheFiles) {
                unpackArchive(file, destinationDir)
                updateProgress(progressPerUnpack)
            }

            if (sources.size == 1) {
                val newVersion = (updates.firstOrNull() as? UpdateInfo.Github)?.newVersion ?: return
                versionFiles.forEach { it.writeText(newVersion) }
            } else {
                for (update in updates) {
                    update as UpdateInfo.Github
                    update.source.versionFile.writeText(update.newVersion)
                }
            }
        } finally {
            for (file in cacheFiles) {
                val _ = file.runCatching {
                    delete()
                }
            }
        }
    }

    private suspend fun fetchVersion(repository: GithubRepository): String {
        val release = withHttpDeadline(HTTP_TIMEOUT) {
            gitHubApi.latestRelease(
                owner = repository.author,
                repo = repository.name,
                userAgent = buildUserAgent(),
                options = HttpRequestOptions(proxy = localHttpProxy()),
            )
        }.requireOkBody()
        return release.tagName.blankAsNull().orEmpty()
    }
}

internal class GithubReleaseZipUpdater(
    versionFiles: List<PlatformFile>,
    updateProgress: UpdateProgress,
    cacheDir: PlatformFile,
    destinationDir: PlatformFile,
    val source: GithubReleaseSource,
    httpFetcher: HttpFetcher = resolveHttpFetcher(),
    private val gitHubApi: GitHubApi = resolveGitHubApi(),
) : AssetsUpdater(versionFiles, updateProgress, cacheDir, destinationDir, httpFetcher) {

    override suspend fun check(): List<UpdateInfo> {
        val release = withHttpDeadline(HTTP_TIMEOUT) {
            gitHubApi.latestRelease(
                owner = source.repository.author,
                repo = source.repository.name,
                userAgent = buildUserAgent(),
                options = HttpRequestOptions(proxy = localHttpProxy()),
            )
        }.requireOkBody()
        val latestVersion = release.tagName.blankAsNull().orEmpty()
        val currentVersion = source.versionFile.takeIf(PlatformFile::isRegularFile)
            ?.readText()?.trim().orEmpty()
        return if (latestVersion.isNotEmpty() && latestVersion != currentVersion) {
            listOf(UpdateInfo.Github(GithubAssetSource(source.repository, source.versionFile), latestVersion))
        } else emptyList()
    }

    override suspend fun performUpdate(updates: List<UpdateInfo>) {
        val update = updates.firstOrNull() as? UpdateInfo.Github ?: return
        val tag = update.newVersion
        val url = githubReleaseDownloadUrl(source.repository.fullName, tag, source.assetName)
        val cacheFile = cacheDir.resolve("${source.repository.name}-$tag.tmp")
        cacheFile.parent()?.createDirectories()
        cacheFile.deleteOnExit()
        try {
            updateProgress(10f)
            download(url, cacheFile)
            updateProgress(60f)
            unpackArchive(cacheFile, destinationDir)
            updateProgress(25f)
            versionFiles.forEach { it.writeText(tag) }
            updateProgress(5f)
        } finally {
            val _ = cacheFile.runCatching {
                delete()
            }
        }
    }
}
