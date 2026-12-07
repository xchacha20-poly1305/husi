package fr.husi.platform

import fr.husi.ktx.blankAsNull
import fr.husi.ktx.invariantPathString
import fr.husi.ktx.isWritable
import fr.husi.resolvePackagedLauncherExecutable
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.isDirectory
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.parent
import io.github.vinceglb.filekit.resolve
import io.github.vinceglb.filekit.toKotlinxIoPath
import java.util.concurrent.TimeUnit

internal sealed interface DesktopInstallKind {
    val canSelfInstall: Boolean

    data class LinuxAppImage(val appImageFile: PlatformFile) : DesktopInstallKind {
        override val canSelfInstall: Boolean get() = true
    }

    data object LinuxFlatpak : DesktopInstallKind {
        override val canSelfInstall: Boolean get() = false
    }

    data class LinuxTarball(
        val appRoot: PlatformFile,
        val launcherFile: PlatformFile,
    ) : DesktopInstallKind {
        override val canSelfInstall: Boolean get() = true
    }

    data object LinuxSystemPackage : DesktopInstallKind {
        override val canSelfInstall: Boolean get() = false
    }

    data class WindowsMsi(
        val appRoot: PlatformFile,
        val launcherFile: PlatformFile,
        val bundledRuntime: Boolean,
    ) : DesktopInstallKind {
        override val canSelfInstall: Boolean get() = true
    }

    data class WindowsZip(
        val appRoot: PlatformFile,
        val launcherFile: PlatformFile,
        val bundledRuntime: Boolean,
    ) : DesktopInstallKind {
        override val canSelfInstall: Boolean get() = true
    }

    data class MacOsApp(val appBundle: PlatformFile) : DesktopInstallKind {
        override val canSelfInstall: Boolean get() = true
    }

    data object Dev : DesktopInstallKind {
        override val canSelfInstall: Boolean get() = false
    }
}

internal data class DesktopPackageEnvironment(
    val isFlatpak: Boolean,
    val isAppImage: Boolean,
    val installKind: DesktopInstallKind = DesktopInstallKind.Dev,
) {
    val defaultNetworkManagerTun: Boolean get() = isFlatpak || isAppImage
    val canInstallSystemDaemon: Boolean get() = !isFlatpak

    companion object {
        val current: DesktopPackageEnvironment by lazy { detect() }

        fun detect(
            platform: Platform = PlatformInfo.platform,
            environment: Map<String, String> = System.getenv(),
            launcherFile: () -> PlatformFile? = ::resolvePackagedLauncherExecutable,
            isRegularFile: (PlatformFile) -> Boolean = PlatformFile::isRegularFile,
            isDirectory: (PlatformFile) -> Boolean = PlatformFile::isDirectory,
            isWritable: (PlatformFile) -> Boolean = PlatformFile::isWritable,
            isWindowsMsiInstall: (PlatformFile) -> Boolean = ::defaultIsWindowsMsiInstall,
            hasFlatpakInfo: () -> Boolean = { PlatformFile("/.flatpak-info").isRegularFile() },
        ): DesktopPackageEnvironment {
            fun hasValue(name: String) = !environment[name].isNullOrBlank()

            return when (platform) {
                Platform.Linux -> {
                    val isFlatpak = hasValue("FLATPAK_ID") || hasFlatpakInfo()
                    val appImageFile = environment["APPIMAGE"]?.blankAsNull()?.let(::PlatformFile)
                    val isAppImage = appImageFile != null || hasValue("APPDIR")
                    val installKind = when {
                        isFlatpak -> DesktopInstallKind.LinuxFlatpak

                        appImageFile != null && isRegularFile(appImageFile) -> {
                            DesktopInstallKind.LinuxAppImage(appImageFile)
                        }

                        else -> detectLinuxPackagedInstall(
                            launcherFile = launcherFile(),
                            isWritable = isWritable,
                        )
                    }
                    DesktopPackageEnvironment(
                        isFlatpak = isFlatpak,
                        isAppImage = isAppImage,
                        installKind = installKind,
                    )
                }

                Platform.Windows -> {
                    val installKind = detectWindowsInstall(
                        launcherFile = launcherFile(),
                        isDirectory = isDirectory,
                        isWindowsMsiInstall = isWindowsMsiInstall,
                    )
                    DesktopPackageEnvironment(
                        isFlatpak = false,
                        isAppImage = false,
                        installKind = installKind,
                    )
                }

                Platform.MacOs -> {
                    val installKind = detectMacOsInstall(launcherFile = launcherFile())
                    DesktopPackageEnvironment(
                        isFlatpak = false,
                        isAppImage = false,
                        installKind = installKind,
                    )
                }

                Platform.Android, Platform.Web -> DesktopPackageEnvironment(
                    isFlatpak = false,
                    isAppImage = false,
                    installKind = DesktopInstallKind.Dev,
                )
            }
        }

        private fun detectLinuxPackagedInstall(
            launcherFile: PlatformFile?,
            isWritable: (PlatformFile) -> Boolean,
        ): DesktopInstallKind {
            val launcher = launcherFile ?: return DesktopInstallKind.Dev
            val launcherDir = launcher.parent() ?: return DesktopInstallKind.LinuxSystemPackage
            val appRoot = if (launcherDir.name == "bin") {
                launcherDir.parent() ?: launcherDir
            } else {
                launcherDir
            }
            val isSystemPrefix = appRoot.invariantPathString().startsWith("/usr/")
            val writableTarball = !isSystemPrefix
                && isWritable(appRoot)
                && isWritable(appRoot.resolve("bin"))
                && isWritable(appRoot.resolve("app"))
            return if (writableTarball) {
                DesktopInstallKind.LinuxTarball(appRoot = appRoot, launcherFile = launcher)
            } else {
                DesktopInstallKind.LinuxSystemPackage
            }
        }

        private fun detectWindowsInstall(
            launcherFile: PlatformFile?,
            isDirectory: (PlatformFile) -> Boolean,
            isWindowsMsiInstall: (PlatformFile) -> Boolean,
        ): DesktopInstallKind {
            val launcher = launcherFile ?: return DesktopInstallKind.Dev
            val appRoot = launcher.parent() ?: return DesktopInstallKind.Dev
            val bundledRuntime = isDirectory(appRoot.resolve("runtime"))
            return if (isWindowsMsiInstall(appRoot)) {
                DesktopInstallKind.WindowsMsi(
                    appRoot = appRoot,
                    launcherFile = launcher,
                    bundledRuntime = bundledRuntime,
                )
            } else {
                DesktopInstallKind.WindowsZip(
                    appRoot = appRoot,
                    launcherFile = launcher,
                    bundledRuntime = bundledRuntime,
                )
            }
        }

        private fun detectMacOsInstall(launcherFile: PlatformFile?): DesktopInstallKind {
            val launcher = launcherFile ?: return DesktopInstallKind.Dev
            var dir: PlatformFile? = launcher.parent()
            while (dir != null) {
                if (dir.name.endsWith(".app", ignoreCase = true)) {
                    return DesktopInstallKind.MacOsApp(dir)
                }
                val parent = dir.parent()
                if (parent == null || parent.absolutePath() == dir.absolutePath()) {
                    break
                }
                dir = parent
            }
            return DesktopInstallKind.Dev
        }
    }
}

private const val WINDOWS_REG_QUERY_TIMEOUT_SECONDS = 3L
private const val WINDOWS_UNINSTALL_KEY = """HKCU\Software\Microsoft\Windows\CurrentVersion\Uninstall"""

private fun defaultIsWindowsMsiInstall(appRoot: PlatformFile): Boolean {
    return try {
        val process = ProcessBuilder(
            "reg.exe",
            "query",
            WINDOWS_UNINSTALL_KEY,
            "/s",
            "/v",
            "InstallLocation",
        )
            .redirectErrorStream(true)
            .start()
        if (!process.waitFor(WINDOWS_REG_QUERY_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return false
        }
        if (process.exitValue() != 0) {
            return false
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        matchesWindowsInstallLocation(appRoot, output)
    } catch (_: Exception) {
        false
    }
}

private const val REG_SZ_TOKEN = "REG_SZ"
private const val REG_EXPAND_SZ_TOKEN = "REG_EXPAND_SZ"

internal fun matchesWindowsInstallLocation(appRoot: PlatformFile, regQueryOutput: String): Boolean {
    val target = normalizeWindowsPath(appRoot.toKotlinxIoPath().toString())
    for (rawLine in regQueryOutput.lineSequence()) {
        val line = rawLine.trim()
        val value = when {
            REG_SZ_TOKEN in line -> line.substringAfter(REG_SZ_TOKEN)
            REG_EXPAND_SZ_TOKEN in line -> line.substringAfter(REG_EXPAND_SZ_TOKEN)
            else -> continue
        }.trim()
        if (value.isNotEmpty() && normalizeWindowsPath(value).equals(target, ignoreCase = true)) {
            return true
        }
    }
    return false
}

private fun normalizeWindowsPath(path: String): String {
    return path.trim()
        .replace('/', '\\')
        .trimEnd('\\')
}

internal actual fun defaultNetworkManagerTun(): Boolean =
    DesktopPackageEnvironment.current.defaultNetworkManagerTun
