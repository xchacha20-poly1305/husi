package fr.husi.platform

import fr.husi.Key
import fr.husi.database.DataStore
import fr.husi.database.preference.boolean
import fr.husi.database.preference.reset
import fr.husi.test.HusiKoinTest
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.name
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPackageEnvironmentTest : HusiKoinTest() {
    override suspend fun postStartKoin() {
        DataStore.configurationStore.reset()
    }

    private fun detect(environment: Map<String, String> = emptyMap(), flatpakInfo: Boolean = false) =
        DesktopPackageEnvironment.detect(Platform.Linux, environment) { flatpakInfo }

    @Test
    fun `each package marker independently enables NetworkManager by default`() {
        for (name in listOf("FLATPAK_ID", "APPIMAGE", "APPDIR")) {
            val detected = detect(mapOf(name to "/package"))
            assertTrue(detected.defaultNetworkManagerTun, name)
            assertEquals(name == "FLATPAK_ID", detected.isFlatpak)
        }
        assertTrue(detect(flatpakInfo = true).defaultNetworkManagerTun)
    }

    @Test
    fun `blank markers and ordinary Linux keep the native default`() {
        assertFalse(detect().defaultNetworkManagerTun)
        assertFalse(detect(mapOf("FLATPAK_ID" to "", "APPIMAGE" to " ", "APPDIR" to "")).defaultNetworkManagerTun)
    }

    @Test
    fun `non Linux platforms ignore package markers and do not inspect Flatpak files`() {
        for (platform in Platform.entries.filter { it != Platform.Linux }) {
            val detected = DesktopPackageEnvironment.detect(
                platform,
                mapOf("FLATPAK_ID" to "fr.husi.Husi", "APPIMAGE" to "/app", "APPDIR" to "/dir"),
            ) { error("Must not inspect Linux files on $platform") }
            assertFalse(detected.defaultNetworkManagerTun)
            assertTrue(detected.canInstallSystemDaemon)
        }
    }

    @Test
    fun `only Flatpak prevents installing a daemon`() {
        assertFalse(detect(flatpakInfo = true).canInstallSystemDaemon)
        assertTrue(detect(mapOf("APPIMAGE" to "/app")).canInstallSystemDaemon)
        assertTrue(detect().canInstallSystemDaemon)
    }

    @Test
    fun `saved backend preferences override package defaults including explicit false`() = runTest {
        for (packaged in listOf(false, true)) {
            DataStore.configurationStore.reset()
            val detected = detect(flatpakInfo = packaged)
            val preference = DataStore.configurationStore.boolean(Key.NETWORK_MANAGER_TUN) {
                detected.defaultNetworkManagerTun
            }
            assertNull(preference.getOrNull())
            assertEquals(packaged, preference.get())
            assertEquals(packaged, preference.flow().first())
            for (saved in listOf(false, true)) {
                DataStore.networkManagerTun.set(saved)
                assertEquals(saved, preference.get())
                assertEquals(saved, preference.flow().first())
                assertEquals(saved, DataStore.networkManagerTun.get())
            }
        }
    }

    @Test
    fun `detects LinuxAppImage when APPIMAGE points to an existing file`() {
        val detected = DesktopPackageEnvironment.detect(
            platform = Platform.Linux,
            environment = mapOf("APPIMAGE" to "/home/user/Apps/Husi.AppImage"),
            isRegularFile = { it.absolutePath() == "/home/user/Apps/Husi.AppImage" },
            hasFlatpakInfo = { false },
        )
        val kind = assertIs<DesktopInstallKind.LinuxAppImage>(detected.installKind)
        assertEquals("/home/user/Apps/Husi.AppImage", kind.appImageFile.absolutePath())
        assertTrue(kind.canSelfInstall)
    }

    @Test
    fun `detects LinuxFlatpak when FLATPAK_ID or flatpak-info is present`() {
        val detected = DesktopPackageEnvironment.detect(
            platform = Platform.Linux,
            environment = mapOf("FLATPAK_ID" to "fr.husi.Husi"),
            hasFlatpakInfo = { false },
        )
        assertIs<DesktopInstallKind.LinuxFlatpak>(detected.installKind)
        assertFalse(detected.installKind.canSelfInstall)
    }

    @Test
    fun `detects LinuxTarball vs LinuxSystemPackage based on writable prefix`() {
        val userLauncher = PlatformFile("/home/user/.local/lib/fr.husi/bin/fr.husi")
        val tarball = DesktopPackageEnvironment.detect(
            platform = Platform.Linux,
            environment = emptyMap(),
            launcherFile = { userLauncher },
            isWritable = { true },
            hasFlatpakInfo = { false },
        )
        val tarballKind = assertIs<DesktopInstallKind.LinuxTarball>(tarball.installKind)
        assertEquals("/home/user/.local/lib/fr.husi", tarballKind.appRoot.absolutePath())
        assertTrue(tarballKind.canSelfInstall)

        val sysLauncher = PlatformFile("/usr/lib/fr.husi/bin/fr.husi")
        val sysPkg = DesktopPackageEnvironment.detect(
            platform = Platform.Linux,
            environment = emptyMap(),
            launcherFile = { sysLauncher },
            isWritable = { false },
            hasFlatpakInfo = { false },
        )
        assertIs<DesktopInstallKind.LinuxSystemPackage>(sysPkg.installKind)
        assertFalse(sysPkg.installKind.canSelfInstall)
    }

    @Test
    fun `detects WindowsMsi vs WindowsZip and bundled runtime`() {
        val launcher = PlatformFile("/opt/win/Husi/Husi.exe")
        val msi = DesktopPackageEnvironment.detect(
            platform = Platform.Windows,
            environment = emptyMap(),
            launcherFile = { launcher },
            isDirectory = { it.name == "runtime" },
            isWindowsMsiInstall = { true },
        )
        val msiKind = assertIs<DesktopInstallKind.WindowsMsi>(msi.installKind)
        assertTrue(msiKind.bundledRuntime)
        assertTrue(msiKind.canSelfInstall)

        val zip = DesktopPackageEnvironment.detect(
            platform = Platform.Windows,
            environment = emptyMap(),
            launcherFile = { launcher },
            isDirectory = { false },
            isWindowsMsiInstall = { false },
        )
        val zipKind = assertIs<DesktopInstallKind.WindowsZip>(zip.installKind)
        assertFalse(zipKind.bundledRuntime)
        assertTrue(zipKind.canSelfInstall)
    }

    @Test
    fun `matchesWindowsInstallLocation parses reg query output case insensitively`() {
        val output = """
            HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Uninstall\{1234}
                InstallLocation    REG_SZ    C:\Users\Alice\AppData\Local\Programs\Husi\
        """.trimIndent()
        assertTrue(matchesWindowsInstallLocation(PlatformFile("c:\\users\\alice\\appdata\\local\\programs\\husi"), output))
        assertFalse(matchesWindowsInstallLocation(PlatformFile("C:\\Other\\Husi"), output))
    }

    @Test
    fun `detects MacOsApp bundle and Dev fallback`() {
        val mac = DesktopPackageEnvironment.detect(
            platform = Platform.MacOs,
            environment = emptyMap(),
            launcherFile = { PlatformFile("/Applications/Husi.app/Contents/MacOS/fr.husi") },
        )
        val macKind = assertIs<DesktopInstallKind.MacOsApp>(mac.installKind)
        assertEquals("/Applications/Husi.app", macKind.appBundle.absolutePath())
        assertTrue(macKind.canSelfInstall)

        val dev = DesktopPackageEnvironment.detect(
            platform = Platform.Linux,
            environment = emptyMap(),
            launcherFile = { null },
            hasFlatpakInfo = { false },
        )
        assertIs<DesktopInstallKind.Dev>(dev.installKind)
        assertFalse(dev.installKind.canSelfInstall)
    }
}
