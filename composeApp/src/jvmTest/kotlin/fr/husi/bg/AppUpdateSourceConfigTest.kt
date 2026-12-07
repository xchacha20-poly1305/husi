package fr.husi.bg

import fr.husi.ktx.deleteRecursivelyBlocking
import fr.husi.ktx.writeText
import fr.husi.platform.Platform
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.resolve
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AppUpdateSourceConfigTest {

    private val filesDir: PlatformFile = PlatformFile(createTempDirectory("husi-update-cfg-").toString())

    @AfterTest
    fun cleanup() {
        filesDir.deleteRecursivelyBlocking()
    }

    @Test
    fun `missing config file returns Default`() {
        assertIs<AppUpdateSourceResolution.Default>(loadAppUpdateSourceConfig(filesDir))
    }

    @Test
    fun `valid github config parses with optional overrides and comments`() {
        filesDir.resolve(APP_UPDATE_CONFIG_FILE_NAME).writeText(
            """
            {
              // Custom enterprise mirror
              "provider": "github",
              "owner": "my-org",
              "repo": "husi-fork",
              "apiBaseUrl": "https://git.example.com/api/v3",
              "token": "ghp_123",
              "allowPrerelease": true
            }
            """.trimIndent(),
        )

        val res = assertIs<AppUpdateSourceResolution.Custom>(loadAppUpdateSourceConfig(filesDir))
        assertEquals("github", res.config.normalizedProvider)
        assertEquals("my-org/husi-fork", res.config.effectiveRepository())
        assertEquals("https://git.example.com/api/v3", res.config.apiBaseUrl)
        assertEquals("ghp_123", res.config.token)
        assertEquals(true, res.config.allowPrerelease)
    }

    @Test
    fun `valid generic config supports http and https with default channel`() {
        filesDir.resolve(APP_UPDATE_CONFIG_FILE_NAME).writeText(
            """
            {
              "provider": "generic",
              "url": "http://192.168.1.50:8080/updates/",
              "headers": {
                "Authorization": "Bearer abc"
              }
            }
            """.trimIndent(),
        )

        val res = assertIs<AppUpdateSourceResolution.Custom>(loadAppUpdateSourceConfig(filesDir))
        assertEquals("generic", res.config.normalizedProvider)
        assertEquals("latest", res.config.effectiveChannel())
        val feedUrl = assertIs<String>(res.config.url)
        assertEquals(
            "http://192.168.1.50:8080/updates/latest-linux.json",
            resolveGenericManifestUrl(feedUrl, res.config.channel, Platform.Linux),
        )
        assertEquals(
            "http://192.168.1.50:8080/updates/latest-windows.json",
            resolveGenericManifestUrl(feedUrl, res.config.channel, Platform.Windows),
        )
        assertEquals(
            "http://192.168.1.50:8080/updates/latest-mac.json",
            resolveGenericManifestUrl(feedUrl, res.config.channel, Platform.MacOs),
        )
        assertEquals(
            "http://192.168.1.50:8080/updates/latest-android.json",
            resolveGenericManifestUrl(feedUrl, res.config.channel, Platform.Android),
        )
    }

    @Test
    fun `resolveGenericFileUrl resolves relative and preserves absolute urls`() {
        assertEquals(
            "https://updates.example.com/husi/fr.husi-2.5.0.AppImage",
            resolveGenericFileUrl("https://updates.example.com/husi", "fr.husi-2.5.0.AppImage"),
        )
        assertEquals(
            "https://cdn.example.net/fr.husi-2.5.0.AppImage",
            resolveGenericFileUrl("https://updates.example.com/husi", "https://cdn.example.net/fr.husi-2.5.0.AppImage"),
        )
    }

    @Test
    fun `invalid configs return Invalid with descriptive errors`() {
        filesDir.resolve(APP_UPDATE_CONFIG_FILE_NAME).writeText("{ broken")
        assertIs<AppUpdateSourceResolution.Invalid>(loadAppUpdateSourceConfig(filesDir))

        filesDir.resolve(APP_UPDATE_CONFIG_FILE_NAME).writeText("""{"provider":"s3"}""")
        assertIs<AppUpdateSourceResolution.Invalid>(loadAppUpdateSourceConfig(filesDir))

        filesDir.resolve(APP_UPDATE_CONFIG_FILE_NAME).writeText("""{"provider":"github","owner":"only-owner"}""")
        assertIs<AppUpdateSourceResolution.Invalid>(loadAppUpdateSourceConfig(filesDir))

        filesDir.resolve(APP_UPDATE_CONFIG_FILE_NAME).writeText("""{"provider":"generic","url":"ftp://example.com"}""")
        assertIs<AppUpdateSourceResolution.Invalid>(loadAppUpdateSourceConfig(filesDir))
    }
}
