package fr.husi

import fr.husi.ktx.blankAsNull
import fr.husi.platform.Platform
import fr.husi.platform.PlatformInfo
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.resolve

private const val APP_DIR_NAME = "husi"

internal object DesktopPaths {
    private val current: DesktopPathSet by lazy {
        resolve()
    }

    val userHomeDir: PlatformFile by lazy {
        current.userHomeDir
    }

    val configHomeDir: PlatformFile by lazy {
        current.configHomeDir
    }

    val dataDir: PlatformFile by lazy {
        current.dataDir
    }

    val cacheHomeDir: PlatformFile by lazy {
        current.cacheHomeDir
    }

    val cacheDir: PlatformFile by lazy {
        current.cacheDir
    }

    val stateHomeDir: PlatformFile by lazy {
        current.stateHomeDir
    }

    val stateDir: PlatformFile by lazy {
        current.stateDir
    }

    val linuxAutostartDir: PlatformFile by lazy {
        current.linuxAutostartDir
    }

    val linuxSystemdUserDir: PlatformFile by lazy {
        current.linuxSystemdUserDir
    }

    val macLaunchAgentsDir: PlatformFile by lazy {
        current.macLaunchAgentsDir
    }

    internal fun xdgEnvDir(env: Map<String, String>, name: String): PlatformFile? {
        return env[name]?.blankAsNull()?.takeIf { it.startsWith('/') }?.let(::PlatformFile)
    }

    fun resolve(
        platform: Platform = PlatformInfo.platform,
        env: Map<String, String> = System.getenv(),
        userHomeProperty: String? = System.getProperty("user.home"),
    ): DesktopPathSet {
        fun envFile(name: String): PlatformFile? = env[name]?.blankAsNull()?.let(::PlatformFile)

        val userHomeDir = when (platform) {
            Platform.Android, Platform.Web -> error("Unsupported desktop platform")
            Platform.Windows -> envFile("USERPROFILE")
                ?: envFile("HOME")
                ?: userHomeProperty?.blankAsNull()?.let(::PlatformFile)
            Platform.Linux, Platform.MacOs -> envFile("HOME") ?: userHomeProperty?.blankAsNull()?.let(::PlatformFile)
        } ?: error("Unable to resolve desktop user home directory")

        val configHomeDir = when (platform) {
            Platform.Android, Platform.Web -> error("Unsupported desktop platform")
            Platform.Linux -> xdgEnvDir(env, "XDG_CONFIG_HOME") ?: userHomeDir.resolve(".config")
            Platform.MacOs -> userHomeDir.resolve("Library").resolve("Application Support")
            Platform.Windows -> envFile("APPDATA") ?: userHomeDir.resolve("AppData").resolve("Roaming")
        }

        val cacheHomeDir = when (platform) {
            Platform.Android, Platform.Web -> error("Unsupported desktop platform")
            Platform.Linux -> xdgEnvDir(env, "XDG_CACHE_HOME") ?: userHomeDir.resolve(".cache")
            Platform.MacOs -> userHomeDir.resolve("Library").resolve("Caches")
            Platform.Windows -> envFile("LOCALAPPDATA") ?: userHomeDir.resolve("AppData").resolve("Local")
        }

        val stateHomeDir = when (platform) {
            Platform.Android, Platform.Web -> error("Unsupported desktop platform")
            Platform.Linux -> xdgEnvDir(env, "XDG_STATE_HOME") ?: userHomeDir.resolve(".local").resolve("state")
            Platform.MacOs -> userHomeDir.resolve("Library").resolve("Logs")
            Platform.Windows -> envFile("LOCALAPPDATA") ?: userHomeDir.resolve("AppData").resolve("Local")
        }

        val cacheDir = when (platform) {
            Platform.Windows -> cacheHomeDir.resolve(APP_DIR_NAME).resolve("cache")
            Platform.Linux, Platform.MacOs -> cacheHomeDir.resolve(APP_DIR_NAME)
            Platform.Android, Platform.Web -> error("Unsupported desktop platform")
        }

        val stateDir = when (platform) {
            Platform.Windows -> stateHomeDir.resolve(APP_DIR_NAME).resolve("state")
            Platform.Linux, Platform.MacOs -> stateHomeDir.resolve(APP_DIR_NAME)
            Platform.Android, Platform.Web -> error("Unsupported desktop platform")
        }

        return DesktopPathSet(
            userHomeDir = userHomeDir,
            configHomeDir = configHomeDir,
            cacheHomeDir = cacheHomeDir,
            cacheDir = cacheDir,
            stateHomeDir = stateHomeDir,
            stateDir = stateDir,
        )
    }
}

internal class DesktopPathSet(
    val userHomeDir: PlatformFile,
    val configHomeDir: PlatformFile,
    val cacheHomeDir: PlatformFile,
    val cacheDir: PlatformFile,
    val stateHomeDir: PlatformFile,
    val stateDir: PlatformFile,
) {
    val dataDir: PlatformFile by lazy {
        configHomeDir.resolve(APP_DIR_NAME)
    }

    val linuxAutostartDir: PlatformFile by lazy {
        configHomeDir.resolve("autostart")
    }

    val linuxSystemdUserDir: PlatformFile by lazy {
        configHomeDir.resolve("systemd").resolve("user")
    }

    val macLaunchAgentsDir: PlatformFile by lazy {
        userHomeDir.resolve("Library").resolve("LaunchAgents")
    }
}
