package fr.husi.bg

import fr.husi.database.DataStore
import fr.husi.ktx.writeText
import fr.husi.platform.Platform
import fr.husi.repository.resolveRepository
import fr.husi.test.HusiHttpKoinTest
import fr.husi.test.RecordedGitHubCall
import io.github.vinceglb.filekit.resolve
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.decodeHex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TEST_REPOSITORY = "xchacha20-poly1305/husi"

private const val ASSET_SHA256 =
    "ad7facb2586fc6e966c004d7d1d16b024f5805ff7cb47c7a85dabd8b48892ca7"
private val ASSET_SHA256_BASE64 = ASSET_SHA256.decodeHex().base64()
private const val GENERIC_SHA512_BASE64 =
    "z4PhNX7vuL3xVChQ1m2AB9Yg5AULVxXcg/SpIdNs6c5H0NE8XYXysP+DGNKHfuwvY7kxvUdBeoGlODJ6+SfaPg=="

class AppUpdateCheckerTest : HusiHttpKoinTest() {

    private fun release(
        tag: String,
        assets: List<String> = listOf(
            "husi-9.9.9-arm64-v8a.apk",
            "husi-9.9.9-armeabi-v7a.apk",
            "husi-9.9.9-x86_64.apk",
            "husi-9.9.9-x86.apk",
        ),
        digest: String? = "sha256:$ASSET_SHA256",
        draft: Boolean = false,
    ): GithubRelease {
        return GithubRelease(
            tagName = tag,
            body = "release notes",
            draft = draft,
            htmlUrl = "https://example.invalid/$tag",
            assets = assets.map { name ->
                GithubReleaseAsset(
                    name = name,
                    browserDownloadUrl = "https://example.invalid/$name",
                    size = 128L,
                    digest = digest,
                )
            },
        )
    }

    private fun checker(
        currentVersion: String = "1.0.0",
        abis: List<String> = listOf("arm64-v8a", "armeabi-v7a"),
        platform: Platform = Platform.Android,
        assetSelector: (List<UpdateAssetCandidate>) -> SelectedUpdateAsset? = { assets ->
            selectApkAssetCandidates(assets, abis)?.let(::SelectedUpdateAsset)
        },
    ) = AppUpdateChecker(
        gitHubApi = fakeGitHub,
        httpFetcher = fakeHttp,
        configDir = resolveRepository().configDir,
        currentVersion = currentVersion,
        abis = abis,
        repository = TEST_REPOSITORY,
        platform = platform,
        assetSelector = assetSelector,
        currentBlockmapAssetName = { null },
    )

    // region shouldAutoCheck

    @Test
    fun `shouldAutoCheck is false when disabled`() {
        assertFalse(
            shouldAutoCheck(
                enabled = false,
                onlyWhenConnected = false,
                connected = true,
                lastCheckEpochDay = 0L,
                todayEpochDay = 100L,
            ),
        )
    }

    @Test
    fun `shouldAutoCheck is false when the proxy is required but down`() {
        assertFalse(
            shouldAutoCheck(
                enabled = true,
                onlyWhenConnected = true,
                connected = false,
                lastCheckEpochDay = 0L,
                todayEpochDay = 100L,
            ),
        )
    }

    @Test
    fun `shouldAutoCheck is false on the same calendar day`() {
        assertFalse(
            shouldAutoCheck(
                enabled = true,
                onlyWhenConnected = false,
                connected = false,
                lastCheckEpochDay = 100L,
                todayEpochDay = 100L,
            ),
        )
    }

    @Test
    fun `shouldAutoCheck is true on a new calendar day`() {
        assertTrue(
            shouldAutoCheck(
                enabled = true,
                onlyWhenConnected = false,
                connected = false,
                lastCheckEpochDay = 99L,
                todayEpochDay = 100L,
            ),
        )
    }

    @Test
    fun `shouldAutoCheck ignores elapsed hours within a calendar day`() {
        assertTrue(
            shouldAutoCheck(
                enabled = true,
                onlyWhenConnected = true,
                connected = true,
                lastCheckEpochDay = 100L,
                todayEpochDay = 101L,
            ),
        )
    }

    // endregion

    // region selectApkAsset

    @Test
    fun `sortAbisByPreference ranks x86 above arm`() {
        assertEquals(
            listOf("x86_64", "x86", "arm64-v8a", "armeabi-v7a"),
            sortAbisByPreference(listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")),
        )
    }

    @Test
    fun `sortAbisByPreference keeps unknown abis last in device order`() {
        assertEquals(
            listOf("arm64-v8a", "riscv64", "mips"),
            sortAbisByPreference(listOf("riscv64", "mips", "arm64-v8a")),
        )
    }

    @Test
    fun `selectApkAsset prefers x86_64 over an arm build the device also runs`() {
        val assets = listOf(
            GithubReleaseAsset("husi-9.9.9-arm64-v8a.apk", "https://example.invalid/a", 1L),
            GithubReleaseAsset("husi-9.9.9-x86_64.apk", "https://example.invalid/b", 2L),
        )
        val selected = selectApkAsset(assets, listOf("arm64-v8a", "x86_64"))
        assertEquals("husi-9.9.9-x86_64.apk", selected?.name)
    }

    @Test
    fun `selectApkAsset never picks an abi the device does not support`() {
        val assets = listOf(
            GithubReleaseAsset("husi-9.9.9-x86_64.apk", "https://example.invalid/a", 1L),
            GithubReleaseAsset("husi-9.9.9-arm64-v8a.apk", "https://example.invalid/b", 2L),
        )
        val selected = selectApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("husi-9.9.9-arm64-v8a.apk", selected?.name)
    }

    @Test
    fun `selectApkAsset prefers arm64 over armeabi`() {
        val assets = listOf(
            GithubReleaseAsset("husi-9.9.9-armeabi-v7a.apk", "https://example.invalid/a", 1L),
            GithubReleaseAsset("husi-9.9.9-arm64-v8a.apk", "https://example.invalid/b", 2L),
        )
        val selected = selectApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("husi-9.9.9-arm64-v8a.apk", selected?.name)
    }

    @Test
    fun `selectApkAsset does not confuse x86 with x86_64`() {
        val assets = listOf(
            GithubReleaseAsset("husi-9.9.9-x86_64.apk", "https://example.invalid/a", 1L),
        )
        assertNull(selectApkAsset(assets, listOf("x86")))
    }

    @Test
    fun `selectApkAsset ignores non apk assets`() {
        val assets = listOf(
            GithubReleaseAsset("husi-9.9.9-arm64-v8a.apk.sha256", "https://example.invalid/a", 1L),
        )
        assertNull(selectApkAsset(assets, listOf("arm64-v8a")))
    }

    // endregion

    // region check

    @Test
    fun `check requests the latest release when pre-releases are off`() = runTest {
        DataStore.appUpdatePreRelease.set(false)
        fakeGitHub.nextLatestRelease = release("9.9.9")

        checker().check()

        val call = assertNotNull(fakeGitHub.lastCall)
        assertEquals(RecordedGitHubCall.Kind.LATEST_RELEASE, call.kind)
        assertEquals("xchacha20-poly1305", call.owner)
        assertEquals("husi", call.repo)
    }

    @Test
    fun `check requests the release list when pre-releases are on`() = runTest {
        DataStore.appUpdatePreRelease.set(true)
        fakeGitHub.nextReleases = listOf(release("9.9.9"))

        checker().check()

        val call = assertNotNull(fakeGitHub.lastCall)
        assertEquals(RecordedGitHubCall.Kind.RELEASES, call.kind)
        assertEquals("xchacha20-poly1305", call.owner)
        assertEquals("husi", call.repo)
        assertEquals(RELEASE_LIST_PAGE_SIZE, call.perPage)
    }

    @Test
    fun `check sends the github token as a bearer header`() = runTest {
        DataStore.appUpdatePreRelease.set(false)
        DataStore.appUpdateToken.set("secret-token")
        fakeGitHub.nextLatestRelease = release("9.9.9")

        checker().check()

        assertEquals(
            "Bearer secret-token",
            fakeGitHub.lastCall?.authorization,
        )
    }

    @Test
    fun `check sends no authorization header without a token`() = runTest {
        DataStore.appUpdatePreRelease.set(false)
        fakeGitHub.nextLatestRelease = release("9.9.9")

        checker().check()

        assertNull(fakeGitHub.lastCall?.authorization)
    }

    @Test
    fun `check returns the matching asset for this device`() = runTest {
        DataStore.appUpdatePreRelease.set(false)
        fakeGitHub.nextLatestRelease = release("9.9.9")

        val info = assertNotNull(checker().check())

        assertEquals("9.9.9", info.version)
        assertEquals("release notes", info.releaseNotes)
        assertEquals("husi-9.9.9-arm64-v8a.apk", info.assetName)
        assertEquals("https://example.invalid/husi-9.9.9-arm64-v8a.apk", info.downloadUrl)
        assertEquals(128L, info.sizeBytes)
        assertEquals(ASSET_SHA256_BASE64, info.sha256)
    }

    @Test
    fun `check returns no sha256 when the asset carries no digest`() = runTest {
        DataStore.appUpdatePreRelease.set(false)
        fakeGitHub.nextLatestRelease = release("9.9.9", digest = null)

        assertNull(assertNotNull(checker().check()).sha256)
    }

    @Test
    fun `check ignores a digest that is not sha256`() = runTest {
        DataStore.appUpdatePreRelease.set(false)
        fakeGitHub.nextLatestRelease = release("9.9.9", digest = "md5:$ASSET_SHA256")

        assertNull(assertNotNull(checker().check()).sha256)
    }

    @Test
    fun `check converts an uppercase hex github digest to base64`() = runTest {
        DataStore.appUpdatePreRelease.set(false)
        fakeGitHub.nextLatestRelease = release("9.9.9", digest = "sha256:${ASSET_SHA256.uppercase()}")

        assertEquals(ASSET_SHA256_BASE64, assertNotNull(checker().check()).sha256)
    }

    @Test
    fun `check returns no download url when no asset matches`() = runTest {
        DataStore.appUpdatePreRelease.set(false)
        fakeGitHub.nextLatestRelease = release("9.9.9", assets = emptyList())

        val info = assertNotNull(checker().check())

        assertNull(info.downloadUrl)
        assertNull(info.assetName)
        assertEquals("https://example.invalid/9.9.9", info.releaseUrl)
    }

    @Test
    fun `check skips plugin releases in the release list`() = runTest {
        DataStore.appUpdatePreRelease.set(true)
        val plugin = release("plugin-mieru-v3.37.0-0", assets = listOf("mieru-plugin.apk"))
        fakeGitHub.nextReleases = listOf(plugin, release("2.0.0"))

        assertEquals("2.0.0", checker().check()?.version)
    }

    @Test
    fun `check skips draft releases in the release list`() = runTest {
        DataStore.appUpdatePreRelease.set(true)
        val draft = release("9.9.9", draft = true)
        fakeGitHub.nextReleases = listOf(draft, release("2.0.0"))

        assertEquals("2.0.0", checker().check()?.version)
    }

    @Test
    fun `check uses custom github owner repo and token override from app-update json`() = runTest {
        DataStore.appUpdatePreRelease.set(false)
        DataStore.appUpdateToken.set("old-token")
        resolveRepository().configDir.resolve(APP_UPDATE_CONFIG_FILE_NAME).writeText(
            """
            {
              "provider": "github",
              "owner": "custom-org",
              "repo": "custom-husi",
              "token": "override-token",
              "allowPrerelease": true
            }
            """.trimIndent(),
        )
        fakeGitHub.nextReleases = listOf(release("9.9.9"))

        val info = assertNotNull(checker().check())

        val call = assertNotNull(fakeGitHub.lastCall)
        assertEquals(RecordedGitHubCall.Kind.RELEASES, call.kind)
        assertEquals("custom-org", call.owner)
        assertEquals("custom-husi", call.repo)
        assertEquals("Bearer override-token", call.authorization)
        assertEquals("Bearer override-token", info.headers["Authorization"])
    }

    @Test
    fun `check uses generic feed manifest when provider is generic`() = runTest {
        resolveRepository().configDir.resolve(APP_UPDATE_CONFIG_FILE_NAME).writeText(
            """
            {
              "provider": "generic",
              "url": "https://updates.example.com/husi",
              "channel": "beta",
              "headers": {
                "Authorization": "Bearer feed-secret"
              }
            }
            """.trimIndent(),
        )
        fakeHttp.nextResponseContent = """
            {
              "version": "9.9.9",
              "releaseNotes": "Generic release notes",
              "files": [
                {
                  "name": "fr.husi-9.9.9-linux-x86_64.AppImage",
                  "url": "fr.husi-9.9.9-linux-x86_64.AppImage",
                  "size": 123456,
                  "sha512": "$GENERIC_SHA512_BASE64",
                  "blockmapUrl": "fr.husi-9.9.9-linux-x86_64.AppImage.blockmap"
                }
              ]
            }
        """.trimIndent().encodeToByteArray()

        val info = assertNotNull(
            checker(platform = Platform.Linux) { assets ->
                SelectedUpdateAsset(assets.single(), assets.single().blockmapUrl)
            }.check(),
        )

        assertEquals("https://updates.example.com/husi/beta-linux.json", fakeHttp.lastRequest?.url)
        assertEquals("Bearer feed-secret", fakeHttp.lastRequest?.headers?.get("Authorization"))
        assertEquals("9.9.9", info.version)
        assertEquals("Generic release notes", info.releaseNotes)
        assertEquals("https://updates.example.com/husi/fr.husi-9.9.9-linux-x86_64.AppImage", info.downloadUrl)
        assertEquals(
            "https://updates.example.com/husi/fr.husi-9.9.9-linux-x86_64.AppImage.blockmap",
            info.blockmapUrl,
        )
        assertEquals(GENERIC_SHA512_BASE64, info.sha512)
        assertEquals("Bearer feed-secret", info.headers["Authorization"])
    }

    @Test
    fun `check throws when app-update json is invalid`() = runTest {
        resolveRepository().configDir.resolve(APP_UPDATE_CONFIG_FILE_NAME).writeText("{ invalid json")

        assertFailsWith<IllegalStateException> {
            checker().check()
        }
    }

    // endregion
}
