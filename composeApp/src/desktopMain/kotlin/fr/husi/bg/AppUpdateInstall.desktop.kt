package fr.husi.bg

import fr.husi.DesktopPaths
import fr.husi.ktx.Logs
import fr.husi.ktx.copyReplacingTo
import fr.husi.ktx.createPlatformTempDirectory
import fr.husi.ktx.deleteBlocking
import fr.husi.ktx.deleteRecursivelyBlocking
import fr.husi.ktx.exitApplication
import fr.husi.ktx.readableMessage
import fr.husi.ktx.renameTo
import fr.husi.ktx.setExecutable
import fr.husi.ktx.toJavaFile
import fr.husi.platform.DesktopInstallKind
import fr.husi.platform.DesktopPackageEnvironment
import fr.husi.platform.PlatformInfo
import fr.husi.repository.husiCoreBinaryName
import fr.husi.repository.resolveDesktopRepository
import fr.husi.repository.resolveHusiCoreBinary
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.parent
import io.github.vinceglb.filekit.resolve
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

private const val APPLY_UPDATE_SUBCOMMAND = "apply-update"
private const val KIND_APPIMAGE = "appimage"
private const val KIND_LINUX_TARBALL = "linux-tarball"
private const val KIND_WINDOWS_MSI = "windows-msi"
private const val KIND_WINDOWS_ZIP = "windows-zip"
private const val UPDATE_STAGE_DIR_NAME = "update-stage"
private const val UPDATE_WORK_DIR_PREFIX = "husi-update-"
private const val UPDATE_LOG_FILE_NAME = "husi-update.log"

actual object AppUpdateInstaller {

    actual val isSupported: Boolean
        get() = DesktopPackageEnvironment.current.installKind.canSelfInstall

    actual val isCheckSupported: Boolean = true

    actual val requiresAndroidInstallPermission: Boolean = false

    actual val shizukuAvailability: StateFlow<ShizukuAvailability> =
        MutableStateFlow(ShizukuAvailability.NotInstalled)

    @Volatile
    private var shutdownHandler: (() -> Unit)? = null

    fun registerShutdownHandler(handler: (() -> Unit)?) {
        shutdownHandler = handler
    }

    actual fun refreshShizukuAvailability() = Unit

    actual suspend fun requestShizukuPermission(): ShizukuAvailability =
        ShizukuAvailability.NotInstalled

    actual suspend fun installsWithShizuku(): Boolean = false

    actual suspend fun install(packageFile: PlatformFile): AppUpdateInstallResult =
        withContext(Dispatchers.IO) {
            when (val kind = DesktopPackageEnvironment.current.installKind) {
                is DesktopInstallKind.LinuxAppImage -> installLinuxAppImage(packageFile, kind.appImageFile)

                is DesktopInstallKind.LinuxTarball -> installLinuxTarball(
                    archiveFile = packageFile,
                    appRoot = kind.appRoot,
                    launcherFile = kind.launcherFile,
                )

                is DesktopInstallKind.WindowsMsi -> installWindowsMsi(
                    msiFile = packageFile,
                    appRoot = kind.appRoot,
                    launcherFile = kind.launcherFile,
                )

                is DesktopInstallKind.WindowsZip -> installWindowsZip(
                    zipFile = packageFile,
                    appRoot = kind.appRoot,
                    launcherFile = kind.launcherFile,
                )

                is DesktopInstallKind.MacOsApp -> installMacOsDmg(packageFile)

                DesktopInstallKind.LinuxSystemPackage,
                DesktopInstallKind.LinuxFlatpak,
                DesktopInstallKind.Dev,
                -> AppUpdateInstallResult.Failed("In-app installation is not supported for $kind")
            }
        }

    private fun triggerShutdown() {
        val handler = shutdownHandler
        if (handler != null) {
            handler.invoke()
        } else {
            exitApplication()
        }
    }

    private fun installLinuxAppImage(
        newAppImage: PlatformFile,
        destination: PlatformFile,
    ): AppUpdateInstallResult {
        newAppImage.setExecutable(true, ownerOnly = false)
        val replacedInPlace = replaceAppImageInPlace(newAppImage, destination)
        return launchCoreApplyUpdate { workDir, logFile ->
            buildApplyUpdateArgs(
                kind = KIND_APPIMAGE,
                packagePath = newAppImage.absolutePath(),
                destination = destination.absolutePath(),
                appPid = ProcessHandle.current().pid(),
                logFile = logFile.absolutePath(),
                workDir = workDir.absolutePath(),
                alreadyReplaced = replacedInPlace,
            )
        }
    }

    private fun installLinuxTarball(
        archiveFile: PlatformFile,
        appRoot: PlatformFile,
        launcherFile: PlatformFile,
    ): AppUpdateInstallResult {
        return launchCoreApplyUpdate { workDir, logFile ->
            buildApplyUpdateArgs(
                kind = KIND_LINUX_TARBALL,
                packagePath = archiveFile.absolutePath(),
                appRoot = appRoot.absolutePath(),
                launcherPath = launcherFile.absolutePath(),
                appPid = ProcessHandle.current().pid(),
                logFile = logFile.absolutePath(),
                workDir = workDir.absolutePath(),
            )
        }
    }

    private fun installWindowsMsi(
        msiFile: PlatformFile,
        appRoot: PlatformFile,
        launcherFile: PlatformFile,
    ): AppUpdateInstallResult {
        return launchCoreApplyUpdate { workDir, logFile ->
            buildApplyUpdateArgs(
                kind = KIND_WINDOWS_MSI,
                packagePath = msiFile.absolutePath(),
                appRoot = appRoot.absolutePath(),
                launcherPath = launcherFile.absolutePath(),
                appPid = ProcessHandle.current().pid(),
                logFile = logFile.absolutePath(),
                workDir = workDir.absolutePath(),
            )
        }
    }

    private fun installWindowsZip(
        zipFile: PlatformFile,
        appRoot: PlatformFile,
        launcherFile: PlatformFile,
    ): AppUpdateInstallResult {
        return launchCoreApplyUpdate { workDir, logFile ->
            buildApplyUpdateArgs(
                kind = KIND_WINDOWS_ZIP,
                packagePath = zipFile.absolutePath(),
                appRoot = appRoot.absolutePath(),
                launcherPath = launcherFile.absolutePath(),
                appPid = ProcessHandle.current().pid(),
                logFile = logFile.absolutePath(),
                workDir = workDir.absolutePath(),
            )
        }
    }

    private inline fun launchCoreApplyUpdate(
        buildArgs: (workDir: PlatformFile, logFile: PlatformFile) -> List<String>,
    ): AppUpdateInstallResult {
        val coreBinary = resolveHusiCoreBinary()
            ?: return AppUpdateInstallResult.Failed("husi-core binary not found")
        val repository = resolveDesktopRepository()
        val workDir = createPlatformTempDirectory(
            UPDATE_WORK_DIR_PREFIX,
            repository.cacheDir.resolve(UPDATE_STAGE_DIR_NAME),
        )
        val logFile = repository.stateDir.resolve(UPDATE_LOG_FILE_NAME)
        return try {
            // Stage a copy in workDir so the helper never locks the installed app directory.
            val stagedCore = workDir.resolve(husiCoreBinaryName())
            coreBinary.copyReplacingTo(stagedCore)
            stagedCore.setExecutable(true, ownerOnly = true)
            launchDetachedApplyUpdate(stagedCore, buildArgs(workDir, logFile))
            triggerShutdown()
            AppUpdateInstallResult.Success
        } catch (e: Exception) {
            workDir.deleteRecursivelyBlocking()
            Logs.e("launch husi-core apply-update", e)
            AppUpdateInstallResult.Failed(e.readableMessage)
        }
    }

    private fun installMacOsDmg(dmgFile: PlatformFile): AppUpdateInstallResult {
        return try {
            val process = ProcessBuilder("open", dmgFile.absolutePath())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            val exitCode = process.waitFor()
            if (exitCode == 0) {
                AppUpdateInstallResult.OpenedExternal
            } else {
                AppUpdateInstallResult.Failed("'open' exited with code $exitCode")
            }
        } catch (e: Exception) {
            Logs.e("open macOS DMG", e)
            AppUpdateInstallResult.Failed(e.readableMessage)
        }
    }
}

private fun launchDetachedApplyUpdate(
    stagedCore: PlatformFile,
    args: List<String>,
) {
    val command = buildList {
        add(stagedCore.absolutePath())
        add(APPLY_UPDATE_SUBCOMMAND)
        addAll(args)
    }
    val builder = ProcessBuilder(command)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
    if (PlatformInfo.isWindows) {
        builder.directory(stagedCore.parent()?.toJavaFile())
    } else {
        val home = DesktopPaths.userHomeDir.toJavaFile()
        builder.directory(home)
        builder.redirectInput(File("/dev/null"))
    }
    builder.start()
}

internal fun buildApplyUpdateArgs(
    kind: String,
    packagePath: String,
    appPid: Long,
    workDir: String,
    destination: String? = null,
    appRoot: String? = null,
    launcherPath: String? = null,
    logFile: String? = null,
    alreadyReplaced: Boolean = false,
    restart: Boolean = true,
): List<String> = buildList {
    add("--kind")
    add(kind)
    add("--package")
    add(packagePath)
    if (!destination.isNullOrEmpty()) {
        add("--destination")
        add(destination)
    }
    if (!appRoot.isNullOrEmpty()) {
        add("--app-root")
        add(appRoot)
    }
    if (!launcherPath.isNullOrEmpty()) {
        add("--launcher")
        add(launcherPath)
    }
    add("--wait-pid")
    add(appPid.toString())
    if (alreadyReplaced) {
        add("--already-replaced=true")
    }
    add("--restart=$restart")
    if (!logFile.isNullOrEmpty()) {
        add("--log-file")
        add(logFile)
    }
    add("--work-dir")
    add(workDir)
}

internal fun replaceAppImageInPlace(
    newAppImage: PlatformFile,
    destination: PlatformFile,
): Boolean {
    if (!newAppImage.isRegularFile()) return false
    return try {
        // Unlink first so an open FUSE/loop mount does not block replacing the target path.
        if (destination.exists() && !destination.deleteBlocking() && destination.exists()) {
            return false
        }
        val moved = newAppImage.renameTo(destination) || run {
            newAppImage.copyReplacingTo(destination)
            val _ = newAppImage.deleteBlocking()
            destination.isRegularFile()
        }
        if (moved) {
            destination.setExecutable(true, ownerOnly = false)
        }
        moved && destination.isRegularFile()
    } catch (_: Exception) {
        false
    }
}
