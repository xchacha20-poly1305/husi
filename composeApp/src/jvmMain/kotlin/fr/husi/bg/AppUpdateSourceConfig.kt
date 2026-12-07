package fr.husi.bg

import fr.husi.HUSI_REPOSITORY
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.kxs
import fr.husi.ktx.readText
import fr.husi.ktx.readableMessage
import fr.husi.platform.Platform
import fr.husi.platform.PlatformInfo
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.resolve
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal const val APP_UPDATE_CONFIG_FILE_NAME = "app-update.json"
internal const val DEFAULT_UPDATE_CHANNEL = "latest"
internal const val UPDATE_PROVIDER_GITHUB = "github"
internal const val UPDATE_PROVIDER_GENERIC = "generic"

@Serializable
data class AppUpdateSourceConfig(
    val provider: String,
    val owner: String? = null,
    val repo: String? = null,
    val apiBaseUrl: String? = null,
    val url: String? = null,
    val channel: String? = null,
    val token: String? = null,
    val allowPrerelease: Boolean? = null,
    val headers: Map<String, String> = emptyMap(),
) {
    val normalizedProvider: String
        get() = provider.trim().lowercase()

    fun effectiveRepository(defaultRepository: String = HUSI_REPOSITORY): String {
        val customOwner = owner?.blankAsNull()
        val customRepo = repo?.blankAsNull()
        return if (customOwner != null && customRepo != null) {
            "$customOwner/$customRepo"
        } else {
            defaultRepository
        }
    }

    fun effectiveChannel(): String = channel?.blankAsNull() ?: DEFAULT_UPDATE_CHANNEL
}

sealed interface AppUpdateSourceResolution {
    data object Default : AppUpdateSourceResolution

    data class Custom(
        val config: AppUpdateSourceConfig,
        val file: PlatformFile,
    ) : AppUpdateSourceResolution

    data class Invalid(
        val file: PlatformFile,
        val error: String,
    ) : AppUpdateSourceResolution
}

@Serializable
data class GenericUpdateManifest(
    val version: String,
    val releaseNotes: String = "",
    val releaseUrl: String? = null,
    val files: List<GenericUpdateFile> = emptyList(),
)

@Serializable
data class GenericUpdateFile(
    val name: String,
    val url: String,
    val size: Long = 0L,
    val sha256: String? = null,
    val sha512: String? = null,
    val blockmapUrl: String? = null,
)

internal fun loadAppUpdateSourceConfig(configDir: PlatformFile): AppUpdateSourceResolution {
    val file = configDir.resolve(APP_UPDATE_CONFIG_FILE_NAME)
    if (!file.exists()) {
        return AppUpdateSourceResolution.Default
    }
    if (!file.isRegularFile()) {
        return AppUpdateSourceResolution.Invalid(file, "$APP_UPDATE_CONFIG_FILE_NAME is not a regular file")
    }
    return try {
        val config = kxs.decodeFromString<AppUpdateSourceConfig>(file.readText())
        val validationError = validateAppUpdateSourceConfig(config)
        if (validationError != null) {
            AppUpdateSourceResolution.Invalid(file, validationError)
        } else {
            AppUpdateSourceResolution.Custom(config, file)
        }
    } catch (e: Exception) {
        AppUpdateSourceResolution.Invalid(file, e.readableMessage)
    }
}

internal fun validateAppUpdateSourceConfig(config: AppUpdateSourceConfig): String? {
    return when (config.normalizedProvider) {
        UPDATE_PROVIDER_GITHUB -> {
            val hasOwner = !config.owner.isNullOrBlank()
            val hasRepo = !config.repo.isNullOrBlank()
            if (hasOwner != hasRepo) {
                return "both 'owner' and 'repo' must be specified together"
            }
            val apiBase = config.apiBaseUrl?.blankAsNull()
            if (apiBase != null && !isValidHttpUrl(apiBase)) {
                return "invalid 'apiBaseUrl': $apiBase"
            }
            null
        }

        UPDATE_PROVIDER_GENERIC -> {
            val rawUrl = config.url?.blankAsNull()
                ?: return "'url' is required for provider 'generic'"
            if (!isValidHttpUrl(rawUrl)) {
                return "invalid 'url': $rawUrl"
            }
            null
        }

        else -> "unsupported provider '${config.provider}' (expected 'github' or 'generic')"
    }
}

private fun isValidHttpUrl(rawUrl: String): Boolean {
    val parsed = rawUrl.toHttpUrlOrNull() ?: return false
    return parsed.scheme == "http" || parsed.scheme == "https"
}

internal fun genericManifestPlatformName(platform: Platform = PlatformInfo.platform): String = when (platform) {
    Platform.Linux -> "linux"
    Platform.Windows -> "windows"
    Platform.MacOs -> "mac"
    Platform.Android -> "android"
    Platform.Web -> error("Unsupported platform for generic update manifest: $platform")
}

internal fun resolveGenericManifestUrl(
    baseUrl: String,
    channel: String?,
    platform: Platform = PlatformInfo.platform,
): String {
    val effectiveChannel = channel?.blankAsNull() ?: DEFAULT_UPDATE_CHANNEL
    val fileName = "$effectiveChannel-${genericManifestPlatformName(platform)}.json"
    return resolveGenericFileUrl(baseUrl, fileName)
}

internal fun resolveGenericFileUrl(baseUrl: String, fileOrRelativeUrl: String): String {
    val trimmed = fileOrRelativeUrl.trim()
    if (trimmed.startsWith("http://", ignoreCase = true)
        || trimmed.startsWith("https://", ignoreCase = true)
    ) {
        return trimmed
    }
    val baseWithSlash = "${baseUrl.trimEnd('/')}/"
    val baseHttpUrl = baseWithSlash.toHttpUrlOrNull()
        ?: error("Invalid base update URL: $baseUrl")
    return baseHttpUrl.resolve(trimmed)?.toString()
        ?: error("Unable to resolve '$trimmed' against '$baseUrl'")
}
