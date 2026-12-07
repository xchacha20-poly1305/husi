@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.bg

import fr.husi.BuildConfig
import fr.husi.platform.DesktopArch
import fr.husi.platform.DesktopInstallKind
import fr.husi.platform.DesktopPackageEnvironment
import fr.husi.platform.PlatformInfo

internal actual fun selectPlatformUpdateAsset(
    assets: List<UpdateAssetCandidate>,
    abis: List<String>,
): SelectedUpdateAsset? = selectDesktopUpdateAsset(
    assets = assets,
    installKind = DesktopPackageEnvironment.current.installKind,
)

internal actual fun currentInstalledBlockmapAssetName(): String? =
    currentDesktopBlockmapAssetName(
        installKind = DesktopPackageEnvironment.current.installKind,
        currentVersion = BuildConfig.VERSION_NAME,
    )

internal fun currentDesktopBlockmapAssetName(
    installKind: DesktopInstallKind,
    currentVersion: String,
    arch: DesktopArch = PlatformInfo.desktopArch,
): String? {
    val normalizedVersion = currentVersion.trim().removePrefix("v")
    if (normalizedVersion.isEmpty()) {
        return null
    }
    return ifOrNull(installKind is DesktopInstallKind.LinuxAppImage) {
        "fr.husi-$normalizedVersion-linux-${arch.freedesktopArch}.AppImage.blockmap"
    }
}

internal fun selectDesktopUpdateAsset(
    assets: List<UpdateAssetCandidate>,
    installKind: DesktopInstallKind,
    arch: DesktopArch = PlatformInfo.desktopArch,
): SelectedUpdateAsset? {
    val targetArch = arch.goArch
    val freedesktopArch = arch.freedesktopArch

    val matched = when (installKind) {
        is DesktopInstallKind.LinuxAppImage -> {
            val suffix = "-linux-$freedesktopArch.AppImage"
            assets.firstOrNull {
                it.name.endsWith(suffix, ignoreCase = false)
            }
        }

        is DesktopInstallKind.LinuxTarball -> {
            val suffix = "-linux-$targetArch.tar.zst"
            assets.firstOrNull {
                it.name.endsWith(suffix, ignoreCase = false)
            }
        }

        is DesktopInstallKind.WindowsMsi -> {
            if (installKind.bundledRuntime) {
                val suffix = "-windows-$targetArch-jbr.msi"
                assets.firstOrNull { it.name.endsWith(suffix, ignoreCase = false) }
            } else {
                val suffix = "-windows-$targetArch.msi"
                val jbrSuffix = "-windows-$targetArch-jbr.msi"
                assets.firstOrNull {
                    it.name.endsWith(suffix, ignoreCase = false)
                        && !it.name.endsWith(jbrSuffix, ignoreCase = false)
                }
            }
        }

        is DesktopInstallKind.WindowsZip -> {
            if (installKind.bundledRuntime) {
                val suffix = "-windows-$targetArch-jbr.zip"
                assets.firstOrNull { it.name.endsWith(suffix, ignoreCase = false) }
            } else {
                val suffix = "-windows-$targetArch.zip"
                val jbrSuffix = "-windows-$targetArch-jbr.zip"
                assets.firstOrNull {
                    it.name.endsWith(suffix, ignoreCase = false)
                        && !it.name.endsWith(jbrSuffix, ignoreCase = false)
                }
            }
        }

        is DesktopInstallKind.MacOsApp -> {
            val suffix = "-$targetArch.dmg"
            assets.firstOrNull { it.name.endsWith(suffix, ignoreCase = false) }
        }

        DesktopInstallKind.LinuxSystemPackage,
        DesktopInstallKind.LinuxFlatpak,
        DesktopInstallKind.Dev,
            -> null
    } ?: return null

    val supportsBlockmap = installKind is DesktopInstallKind.LinuxAppImage
        || (installKind is DesktopInstallKind.WindowsZip && installKind.bundledRuntime)
    val blockmapUrl = ifOrNull(supportsBlockmap) {
        matched.blockmapUrl
            ?: assets.firstOrNull { it.name == "${matched.name}.blockmap" }?.downloadUrl
    }
    return SelectedUpdateAsset(asset = matched, blockmapUrl = blockmapUrl)
}
