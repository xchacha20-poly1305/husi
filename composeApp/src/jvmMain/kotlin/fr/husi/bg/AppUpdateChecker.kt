@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.bg

import fr.husi.BuildConfig
import fr.husi.HUSI_REPOSITORY
import fr.husi.database.DataStore
import fr.husi.ktx.Logs
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.kxs
import fr.husi.net.HTTP_TIMEOUT
import fr.husi.net.HttpFetchRequest
import fr.husi.net.HttpFetcher
import fr.husi.net.HttpRequestOptions
import fr.husi.net.buildUserAgent
import fr.husi.net.localHttpProxy
import fr.husi.net.requireOkBody
import fr.husi.net.resolveHttpFetcher
import fr.husi.net.withHttpDeadline
import fr.husi.platform.Platform
import fr.husi.platform.PlatformAbis
import fr.husi.platform.PlatformInfo
import fr.husi.repository.resolveRepository
import fr.husi.utils.AppVersion
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import okio.ByteString.Companion.decodeHex
import kotlin.time.Clock

private const val APK_SUFFIX = ".apk"

data class AppUpdateInfo(
    val version: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val downloadUrl: String?,
    val assetName: String?,
    val sizeBytes: Long,
    val sha256: String? = null,
    val sha512: String? = null,
    val blockmapUrl: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val currentBlockmapUrl: String? = null,
)

data class UpdateAssetCandidate(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String? = null,
    val sha512: String? = null,
    val blockmapUrl: String? = null,
)

data class SelectedUpdateAsset(
    val asset: UpdateAssetCandidate,
    val blockmapUrl: String? = null,
)

internal expect fun selectPlatformUpdateAsset(
    assets: List<UpdateAssetCandidate>,
    abis: List<String> = PlatformAbis.supported,
): SelectedUpdateAsset?

internal expect fun currentInstalledBlockmapAssetName(): String?

fun todayEpochDay(): Long = Clock.System.now()
    .toLocalDateTime(TimeZone.currentSystemDefault())
    .date
    .toEpochDays()

fun shouldAutoCheck(
    enabled: Boolean,
    onlyWhenConnected: Boolean,
    connected: Boolean,
    lastCheckEpochDay: Long,
    todayEpochDay: Long,
): Boolean {
    if (!enabled) return false
    if (onlyWhenConnected && !connected) return false
    return lastCheckEpochDay != todayEpochDay
}

fun interface AppUpdateFetcher {
    suspend fun check(): AppUpdateInfo?
}

class AppUpdateAutoChecker(
    private val fetcher: AppUpdateFetcher = AppUpdateFetcher { AppUpdateChecker().check() },
    private val isSupported: Boolean = AppUpdateInstaller.isCheckSupported,
    private val today: () -> Long = ::todayEpochDay,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    suspend fun checkIfDue(connected: Boolean): AppUpdateInfo? {
        if (!isSupported) return null

        val todayEpochDay = today()
        val due = shouldAutoCheck(
            enabled = DataStore.appUpdateAutoCheck.get(),
            onlyWhenConnected = DataStore.appUpdateOnlyWhenConnected.get(),
            connected = connected,
            lastCheckEpochDay = DataStore.appUpdateLastCheckEpochDay.get(),
            todayEpochDay = todayEpochDay,
        )
        if (!due) return null

        val found = try {
            withContext(ioDispatcher) { fetcher.check() }
        } catch (e: Exception) {
            Logs.e("check app update", e)
            return null
        }
        DataStore.appUpdateLastCheckEpochDay.set(todayEpochDay)
        if (found == null) return null

        if (found.version == DataStore.appUpdateSkippedVersion.get()) return null
        return found
    }
}

private val ABI_PREFERENCE = listOf("x86_64", "x86", "arm64-v8a", "armeabi-v7a")

/**
 * For emulator on x86_64: arm64v8a libcore can't run. So prefer x86_64 if it is based on x86_64.
 */
internal fun sortAbisByPreference(abis: List<String>): List<String> = abis.sortedBy {
    ABI_PREFERENCE.indexOf(it).takeIf { rank -> rank >= 0 } ?: ABI_PREFERENCE.size
}

internal fun selectApkAsset(
    assets: List<GithubReleaseAsset>,
    abis: List<String>,
): GithubReleaseAsset? {
    val installable = assets.filter {
        it.name.endsWith(APK_SUFFIX)
    }
    for (abi in sortAbisByPreference(abis)) {
        installable.firstOrNull { it.name.endsWith("-$abi$APK_SUFFIX") }?.let {
            return it
        }
    }
    return null
}

internal fun selectApkAssetCandidates(
    assets: List<UpdateAssetCandidate>,
    abis: List<String>,
): UpdateAssetCandidate? {
    val installable = assets.filter {
        it.name.endsWith(APK_SUFFIX)
    }
    for (abi in sortAbisByPreference(abis)) {
        installable.firstOrNull { it.name.endsWith("-$abi$APK_SUFFIX") }?.let {
            return it
        }
    }
    return null
}

class AppUpdateChecker internal constructor(
    private val gitHubApi: GitHubApi = resolveGitHubApi(),
    private val httpFetcher: HttpFetcher = resolveHttpFetcher(),
    private val configDir: PlatformFile = resolveRepository().configDir,
    private val currentVersion: String = BuildConfig.VERSION_NAME,
    private val abis: List<String> = PlatformAbis.supported,
    private val repository: String = HUSI_REPOSITORY,
    private val platform: Platform = PlatformInfo.platform,
    private val assetSelector: (List<UpdateAssetCandidate>) -> SelectedUpdateAsset? = { assets ->
        selectPlatformUpdateAsset(assets, abis)
    },
    private val currentBlockmapAssetName: () -> String? = ::currentInstalledBlockmapAssetName,
) {
    constructor() : this(gitHubApi = resolveGitHubApi())

    suspend fun check(): AppUpdateInfo? {
        return when (val resolution = loadAppUpdateSourceConfig(configDir)) {
            is AppUpdateSourceResolution.Invalid -> {
                throw IllegalStateException("Invalid $APP_UPDATE_CONFIG_FILE_NAME: ${resolution.error}")
            }

            AppUpdateSourceResolution.Default -> checkGitHub(
                targetRepository = repository,
                apiBaseUrl = null,
                tokenOverride = null,
                preReleaseOverride = null,
            )

            is AppUpdateSourceResolution.Custom -> {
                val config = resolution.config
                when (config.normalizedProvider) {
                    UPDATE_PROVIDER_GITHUB -> checkGitHub(
                        targetRepository = config.effectiveRepository(repository),
                        apiBaseUrl = config.apiBaseUrl?.blankAsNull(),
                        tokenOverride = config.token?.blankAsNull(),
                        preReleaseOverride = config.allowPrerelease,
                    )

                    UPDATE_PROVIDER_GENERIC -> checkGeneric(config)

                    else -> throw IllegalStateException("Unsupported update provider: ${config.provider}")
                }
            }
        }
    }

    private suspend fun checkGitHub(
        targetRepository: String,
        apiBaseUrl: String?,
        tokenOverride: String?,
        preReleaseOverride: Boolean?,
    ): AppUpdateInfo? {
        val acceptPreRelease = preReleaseOverride ?: DataStore.appUpdatePreRelease.get()
        val token = tokenOverride ?: DataStore.appUpdateToken.get().blankAsNull()
        val authorization = token?.let { "Bearer $it" }
        val release = fetchRelease(
            targetRepository = targetRepository,
            apiBaseUrl = apiBaseUrl,
            acceptPreRelease = acceptPreRelease,
            authorization = authorization,
        ) ?: return null
        val latestVersion = AppVersion.parse(release.tagName) ?: return null
        val installedVersion = AppVersion.parse(currentVersion) ?: return null
        if (latestVersion <= installedVersion) return null

        val candidates = release.assets.map { asset ->
            UpdateAssetCandidate(
                name = asset.name,
                downloadUrl = asset.browserDownloadUrl,
                sizeBytes = asset.size,
                sha256 = asset.sha256Hex()?.let { hex ->
                    runCatching { hex.decodeHex() }
                        .getOrNull()
                        ?.takeIf { it.size == SHA256_BYTE_LENGTH }
                        ?.base64()
                },
            )
        }
        val selected = assetSelector(candidates)
        val headers = buildMap {
            authorization?.let {
                put("Authorization", it)
            }
        }
        val currentBlockmapUrl = ifOrNull(selected?.blockmapUrl != null && apiBaseUrl == null) {
            currentBlockmapAssetName()?.let { blockmapAsset ->
                val currentTag = "v${currentVersion.trim().removePrefix("v")}"
                githubReleaseDownloadUrl(targetRepository, currentTag, blockmapAsset)
            }
        }
        return AppUpdateInfo(
            version = release.tagName,
            releaseNotes = release.body,
            releaseUrl = release.htmlUrl.ifEmpty {
                githubReleasesPageUrl(targetRepository)
            },
            downloadUrl = selected?.asset?.downloadUrl,
            assetName = selected?.asset?.name,
            sizeBytes = selected?.asset?.sizeBytes ?: 0L,
            sha256 = selected?.asset?.sha256,
            blockmapUrl = selected?.blockmapUrl,
            headers = headers,
            currentBlockmapUrl = currentBlockmapUrl,
        )
    }

    private suspend fun checkGeneric(config: AppUpdateSourceConfig): AppUpdateInfo? {
        val baseUrl = requireNotNull(config.url?.blankAsNull())
        val manifestUrl = resolveGenericManifestUrl(
            baseUrl = baseUrl,
            channel = config.effectiveChannel(),
            platform = platform,
        )
        val request = HttpFetchRequest(
            url = manifestUrl,
            userAgent = buildUserAgent(),
            headers = config.headers,
            proxy = localHttpProxy(),
        )
        val response = httpFetcher.fetchText(request)
        val manifest = kxs.decodeFromString<GenericUpdateManifest>(response.content)
        val latestVersion = AppVersion.parse(manifest.version) ?: return null
        val installedVersion = AppVersion.parse(currentVersion) ?: return null
        if (latestVersion <= installedVersion) return null

        val candidates = manifest.files.map { file ->
            UpdateAssetCandidate(
                name = file.name,
                downloadUrl = resolveGenericFileUrl(baseUrl, file.url),
                sizeBytes = file.size,
                sha256 = file.sha256?.blankAsNull(),
                sha512 = file.sha512?.blankAsNull(),
                blockmapUrl = file.blockmapUrl?.blankAsNull()?.let {
                    resolveGenericFileUrl(baseUrl, it)
                },
            )
        }
        val selected = assetSelector(candidates)
        val currentBlockmapUrl = ifOrNull(selected?.blockmapUrl != null) {
            currentBlockmapAssetName()?.let { blockmapAsset ->
                resolveGenericFileUrl(baseUrl, blockmapAsset)
            }
        }
        return AppUpdateInfo(
            version = manifest.version,
            releaseNotes = manifest.releaseNotes,
            releaseUrl = manifest.releaseUrl?.blankAsNull() ?: baseUrl,
            downloadUrl = selected?.asset?.downloadUrl,
            assetName = selected?.asset?.name,
            sizeBytes = selected?.asset?.sizeBytes ?: 0L,
            sha256 = selected?.asset?.sha256,
            sha512 = selected?.asset?.sha512,
            blockmapUrl = selected?.blockmapUrl,
            headers = config.headers,
            currentBlockmapUrl = currentBlockmapUrl,
        )
    }

    private suspend fun fetchRelease(
        targetRepository: String,
        apiBaseUrl: String?,
        acceptPreRelease: Boolean,
        authorization: String?,
    ): GithubRelease? {
        val [owner, repo] = targetRepository.split('/', limit = 2)
        val userAgent = buildUserAgent()
        if (apiBaseUrl != null) {
            val base = apiBaseUrl.trimEnd('/')
            val url = if (acceptPreRelease) {
                "$base/repos/$owner/$repo/releases?per_page=$RELEASE_LIST_PAGE_SIZE"
            } else {
                "$base/repos/$owner/$repo/releases/latest"
            }
            val headers = buildMap {
                put("Accept", "application/vnd.github+json")
                authorization?.let {
                    put("Authorization", it)
                }
            }
            val response = httpFetcher.fetchText(
                HttpFetchRequest(
                    url = url,
                    userAgent = userAgent,
                    headers = headers,
                    proxy = localHttpProxy(),
                ),
            )
            return if (acceptPreRelease) {
                kxs.decodeFromString<List<GithubRelease>>(response.content).firstOrNull {
                    !it.draft && !it.tagName.startsWith(PLUGIN_RELEASE_TAG_PREFIX)
                }
            } else {
                kxs.decodeFromString<GithubRelease>(response.content)
            }
        }

        val options = HttpRequestOptions(proxy = localHttpProxy())
        return if (acceptPreRelease) {
            withHttpDeadline(HTTP_TIMEOUT) {
                gitHubApi.releases(
                    owner = owner,
                    repo = repo,
                    userAgent = userAgent,
                    authorization = authorization,
                    options = options,
                )
            }.requireOkBody().firstOrNull {
                !it.draft && !it.tagName.startsWith(PLUGIN_RELEASE_TAG_PREFIX)
            }
        } else {
            withHttpDeadline(HTTP_TIMEOUT) {
                gitHubApi.latestRelease(
                    owner = owner,
                    repo = repo,
                    userAgent = userAgent,
                    authorization = authorization,
                    options = options,
                )
            }.requireOkBody()
        }
    }
}
