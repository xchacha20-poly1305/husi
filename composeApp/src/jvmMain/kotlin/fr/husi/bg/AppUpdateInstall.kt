package fr.husi.bg

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.StateFlow

enum class ShizukuAvailability {
    NotInstalled,
    NotRunning,
    Unsupported,
    NotGranted,
    Granted,
}

sealed interface AppUpdateInstallResult {
    data object Success : AppUpdateInstallResult

    data object OpenedExternal : AppUpdateInstallResult

    data class Failed(val message: String) : AppUpdateInstallResult
}

expect object AppUpdateInstaller {

    val isSupported: Boolean

    val isCheckSupported: Boolean

    val requiresAndroidInstallPermission: Boolean

    val shizukuAvailability: StateFlow<ShizukuAvailability>

    fun refreshShizukuAvailability()

    suspend fun requestShizukuPermission(): ShizukuAvailability

    suspend fun installsWithShizuku(): Boolean

    suspend fun install(packageFile: PlatformFile): AppUpdateInstallResult
}
