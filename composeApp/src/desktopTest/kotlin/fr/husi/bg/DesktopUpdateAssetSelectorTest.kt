package fr.husi.bg

import fr.husi.platform.DesktopArch
import fr.husi.platform.DesktopInstallKind
import io.github.vinceglb.filekit.PlatformFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DesktopUpdateAssetSelectorTest {

    private val allReleaseAssets = listOf(
        "fr.husi-2.5.0-linux-x86_64.AppImage",
        "fr.husi-2.5.0-linux-x86_64.AppImage.blockmap",
        "fr.husi-2.5.0-linux-x86_64.AppImage.zsync",
        "fr.husi-2.5.0-linux-aarch64.AppImage",
        "fr.husi-2.5.0-linux-aarch64.AppImage.blockmap",
        "fr.husi-2.5.0-linux-amd64.tar.zst",
        "fr.husi-2.5.0-linux-arm64.tar.zst",
        "fr.husi-2.5.0-1-x86_64.pkg.tar.zst",
        "fr.husi-2.5.0-windows-amd64.msi",
        "fr.husi-2.5.0-windows-amd64-jbr.msi",
        "fr.husi-2.5.0-windows-amd64.zip",
        "fr.husi-2.5.0-windows-amd64-jbr.zip",
        "fr.husi-2.5.0-windows-amd64-jbr.zip.blockmap",
        "fr.husi-2.5.0-arm64.dmg",
    ).map { name ->
        UpdateAssetCandidate(
            name = name,
            downloadUrl = "https://example.invalid/$name",
            sizeBytes = 100L,
        )
    }

    @Test
    fun `selects Linux AppImage and pairs sibling blockmap`() {
        val amd64 = assertNotNull(
            selectDesktopUpdateAsset(
                assets = allReleaseAssets,
                installKind = DesktopInstallKind.LinuxAppImage(PlatformFile("/tmp/Husi.AppImage")),
                arch = DesktopArch.Amd64,
            ),
        )
        assertEquals("fr.husi-2.5.0-linux-x86_64.AppImage", amd64.asset.name)
        assertEquals("https://example.invalid/fr.husi-2.5.0-linux-x86_64.AppImage.blockmap", amd64.blockmapUrl)

        val arm64 = assertNotNull(
            selectDesktopUpdateAsset(
                assets = allReleaseAssets,
                installKind = DesktopInstallKind.LinuxAppImage(PlatformFile("/tmp/Husi.AppImage")),
                arch = DesktopArch.Arm64,
            ),
        )
        assertEquals("fr.husi-2.5.0-linux-aarch64.AppImage", arm64.asset.name)
        assertEquals("https://example.invalid/fr.husi-2.5.0-linux-aarch64.AppImage.blockmap", arm64.blockmapUrl)
    }

    @Test
    fun `selects Linux tarball and ignores pacman pkg tar zst`() {
        val selected = assertNotNull(
            selectDesktopUpdateAsset(
                assets = allReleaseAssets,
                installKind = DesktopInstallKind.LinuxTarball(
                    appRoot = PlatformFile("/app"),
                    launcherFile = PlatformFile("/app/bin/fr.husi"),
                ),
                arch = DesktopArch.Amd64,
            ),
        )
        assertEquals("fr.husi-2.5.0-linux-amd64.tar.zst", selected.asset.name)
        assertNull(selected.blockmapUrl)
    }

    @Test
    fun `selects Windows MSI thin vs jbr`() {
        val thin = assertNotNull(
            selectDesktopUpdateAsset(
                assets = allReleaseAssets,
                installKind = DesktopInstallKind.WindowsMsi(
                    appRoot = PlatformFile("C:\\Husi"),
                    launcherFile = PlatformFile("C:\\Husi\\Husi.exe"),
                    bundledRuntime = false,
                ),
                arch = DesktopArch.Amd64,
            ),
        )
        assertEquals("fr.husi-2.5.0-windows-amd64.msi", thin.asset.name)

        val jbr = assertNotNull(
            selectDesktopUpdateAsset(
                assets = allReleaseAssets,
                installKind = DesktopInstallKind.WindowsMsi(
                    appRoot = PlatformFile("C:\\Husi"),
                    launcherFile = PlatformFile("C:\\Husi\\Husi.exe"),
                    bundledRuntime = true,
                ),
                arch = DesktopArch.Amd64,
            ),
        )
        assertEquals("fr.husi-2.5.0-windows-amd64-jbr.msi", jbr.asset.name)
    }

    @Test
    fun `selects Windows ZIP thin vs jbr and pairs blockmap for jbr`() {
        val thin = assertNotNull(
            selectDesktopUpdateAsset(
                assets = allReleaseAssets,
                installKind = DesktopInstallKind.WindowsZip(
                    appRoot = PlatformFile("C:\\Husi"),
                    launcherFile = PlatformFile("C:\\Husi\\Husi.exe"),
                    bundledRuntime = false,
                ),
                arch = DesktopArch.Amd64,
            ),
        )
        assertEquals("fr.husi-2.5.0-windows-amd64.zip", thin.asset.name)
        assertNull(thin.blockmapUrl)

        val jbr = assertNotNull(
            selectDesktopUpdateAsset(
                assets = allReleaseAssets,
                installKind = DesktopInstallKind.WindowsZip(
                    appRoot = PlatformFile("C:\\Husi"),
                    launcherFile = PlatformFile("C:\\Husi\\Husi.exe"),
                    bundledRuntime = true,
                ),
                arch = DesktopArch.Amd64,
            ),
        )
        assertEquals("fr.husi-2.5.0-windows-amd64-jbr.zip", jbr.asset.name)
        assertEquals("https://example.invalid/fr.husi-2.5.0-windows-amd64-jbr.zip.blockmap", jbr.blockmapUrl)
    }

    @Test
    fun `selects macOS dmg and returns null for system packages flatpak and dev`() {
        val dmg = assertNotNull(
            selectDesktopUpdateAsset(
                assets = allReleaseAssets,
                installKind = DesktopInstallKind.MacOsApp(PlatformFile("/Applications/Husi.app")),
                arch = DesktopArch.Arm64,
            ),
        )
        assertEquals("fr.husi-2.5.0-arm64.dmg", dmg.asset.name)

        for (kind in listOf(
            DesktopInstallKind.LinuxSystemPackage,
            DesktopInstallKind.LinuxFlatpak,
            DesktopInstallKind.Dev,
        )) {
            assertNull(selectDesktopUpdateAsset(allReleaseAssets, kind, DesktopArch.Amd64))
        }
    }
}
