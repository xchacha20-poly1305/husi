package fr.husi.bg

import fr.husi.ktx.createPlatformTempDirectory
import fr.husi.ktx.deleteRecursivelyBlocking
import fr.husi.ktx.writeText
import io.github.vinceglb.filekit.readString
import io.github.vinceglb.filekit.resolve
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopUpdateInstallTest {

    private val tempDir = createPlatformTempDirectory("husi-install-test-")

    @AfterTest
    fun cleanup() {
        tempDir.deleteRecursivelyBlocking()
    }

    @Test
    fun `buildApplyUpdateArgs formats appimage arguments`() {
        val args = buildApplyUpdateArgs(
            kind = "appimage",
            packagePath = "/tmp/my updates/fr.husi'new.AppImage",
            destination = "/home/user/Applications/Husi App.AppImage",
            appPid = 4242L,
            logFile = "/tmp/husi-update/husi-update.log",
            workDir = "/tmp/husi-update",
            alreadyReplaced = true,
            restart = true,
        )

        assertEquals(
            listOf(
                "--kind", "appimage",
                "--package", "/tmp/my updates/fr.husi'new.AppImage",
                "--destination", "/home/user/Applications/Husi App.AppImage",
                "--wait-pid", "4242",
                "--already-replaced=true",
                "--restart=true",
                "--log-file", "/tmp/husi-update/husi-update.log",
                "--work-dir", "/tmp/husi-update",
            ),
            args,
        )
    }

    @Test
    fun `buildApplyUpdateArgs formats linux tarball arguments`() {
        val args = buildApplyUpdateArgs(
            kind = "linux-tarball",
            packagePath = "/tmp/cache/fr.husi-2.5.0-linux-amd64.tar.zst",
            appRoot = "/home/user/.local/lib/fr.husi",
            launcherPath = "/home/user/.local/lib/fr.husi/bin/fr.husi",
            appPid = 1337L,
            logFile = "/tmp/husi-update-work/husi-update.log",
            workDir = "/tmp/husi-update-work",
        )

        assertEquals(
            listOf(
                "--kind", "linux-tarball",
                "--package", "/tmp/cache/fr.husi-2.5.0-linux-amd64.tar.zst",
                "--app-root", "/home/user/.local/lib/fr.husi",
                "--launcher", "/home/user/.local/lib/fr.husi/bin/fr.husi",
                "--wait-pid", "1337",
                "--restart=true",
                "--log-file", "/tmp/husi-update-work/husi-update.log",
                "--work-dir", "/tmp/husi-update-work",
            ),
            args,
        )
    }

    @Test
    fun `buildApplyUpdateArgs formats windows msi and zip arguments`() {
        val msiArgs = buildApplyUpdateArgs(
            kind = "windows-msi",
            packagePath = """C:\Users\O'Brien\AppData\Local\Temp\fr.husi.msi""",
            appRoot = """C:\Users\O'Brien\AppData\Local\Programs\Husi""",
            launcherPath = """C:\Users\O'Brien\AppData\Local\Programs\Husi\Husi.exe""",
            appPid = 9001L,
            workDir = """C:\Temp\husi-update""",
            restart = false,
        )
        assertTrue("--restart=false" in msiArgs)
        assertFalse("--already-replaced=true" in msiArgs)

        val zipArgs = buildApplyUpdateArgs(
            kind = "windows-zip",
            packagePath = """C:\Temp\fr.husi.zip""",
            appRoot = """D:\Apps\Husi Portable""",
            launcherPath = """D:\Apps\Husi Portable\Husi.exe""",
            appPid = 7777L,
            workDir = """C:\Temp\husi-update""",
        )
        assertTrue("windows-zip" in zipArgs)
        assertTrue("""D:\Apps\Husi Portable""" in zipArgs)
    }

    @Test
    fun `replaceAppImageInPlace replaces existing AppImage`() = runTest {
        val src = tempDir.resolve("new.AppImage").apply { writeText("new-appimage") }
        val dst = tempDir.resolve("old.AppImage").apply { writeText("old-appimage") }

        assertTrue(replaceAppImageInPlace(src, dst))
        assertEquals("new-appimage", dst.readString())
    }
}
