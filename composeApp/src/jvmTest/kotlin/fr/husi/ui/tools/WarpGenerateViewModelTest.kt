package fr.husi.ui.tools

import fr.husi.database.ProxyEntity
import fr.husi.fmt.AbstractBean
import fr.husi.fmt.masque.MASQUEBean
import fr.husi.net.HttpRequestOptions
import fr.husi.test.MainDispatcherTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WarpGenerateViewModelTest : MainDispatcherTest() {

    private class StubWarpApi(
        private val onRegister: () -> Response<WarpAccountResponse> = { error("unused") },
        private val onUpdate: () -> Response<WarpAccountResponse> = { error("unused") },
    ) : WarpApi {
        override suspend fun register(
            url: String,
            payload: WarpRegistrationRequest,
            userAgent: String,
            clientVersion: String,
            jwt: String?,
            options: HttpRequestOptions,
        ) = onRegister()

        override suspend fun getDevice(
            url: String,
            authorization: String,
            userAgent: String,
            clientVersion: String,
            options: HttpRequestOptions,
        ): Response<WarpAccountResponse> = error("unused")

        override suspend fun updateDevice(
            url: String,
            authorization: String,
            payload: WarpDeviceUpdateRequest,
            userAgent: String,
            clientVersion: String,
            options: HttpRequestOptions,
        ) = onUpdate()

        override suspend fun bindLicense(
            url: String,
            authorization: String,
            payload: WarpLicenseRequest,
            userAgent: String,
            clientVersion: String,
            options: HttpRequestOptions,
        ): Response<Unit> = error("unused")

        override suspend fun deleteDevice(
            url: String,
            authorization: String,
            userAgent: String,
            clientVersion: String,
            options: HttpRequestOptions,
        ): Response<Unit> = Response.success(204, Unit)
    }

    @Test
    fun `initial state defaults to MASQUE with IPv6 enabled and TOS unchecked`() {
        val viewModel = WarpGenerateViewModel(
            generator = WarpGenerator(
                api = StubWarpApi(),
                requestOptions = { HttpRequestOptions.DEFAULT },
            ),
            importProfile = { error("unused") },
            ioDispatcher = dispatcher,
        )

        val state = viewModel.uiState.value
        assertEquals(WarpProtocol.MASQUE, state.protocol)
        assertTrue(state.useIpv6)
        assertFalse(state.acceptTos)
        assertFalse(state.canGenerate)
    }

    @Test
    fun `setting both license and JWT marks conflict and disables generate`() {
        val viewModel = WarpGenerateViewModel(
            generator = WarpGenerator(
                api = StubWarpApi(),
                requestOptions = { HttpRequestOptions.DEFAULT },
            ),
            importProfile = { error("unused") },
            ioDispatcher = dispatcher,
        )

        viewModel.setAcceptTos(true)
        assertTrue(viewModel.uiState.value.canGenerate)

        viewModel.setLicense("lic-1")
        viewModel.setJwt("jwt-1")
        assertTrue(viewModel.uiState.value.hasConflictingCredentials)
        assertFalse(viewModel.uiState.value.canGenerate)
    }

    @Test
    fun `generate imports profile and exposes result summary`() = runTest(dispatcher.scheduler) {
        val peerKey = WarpCrypto.generateMasqueKeyPair()
        val importedBeans = mutableListOf<AbstractBean>()
        val generator = WarpGenerator(
            api = StubWarpApi(
                onRegister = { Response.success(WarpAccountResponse(id = "dev-42", token = "tok-42")) },
                onUpdate = {
                    Response.success(
                        WarpAccountResponse(
                            id = "dev-42",
                            account = WarpAccountInfo(accountType = "free", warpPlus = false),
                            config = WarpDeviceConfig(
                                peers = listOf(
                                    WarpPeerConfig(
                                        publicKey = peerKey.publicKeyBase64,
                                        endpoint = WarpPeerEndpoint(
                                            v4 = "162.159.198.1:443",
                                            v6 = "[2606:4700:d0::a29f:c601]:443",
                                        ),
                                    ),
                                ),
                                iface = WarpInterfaceConfig(
                                    addresses = WarpInterfaceAddresses(
                                        v4 = "172.16.0.2",
                                        v6 = "2606:4700:110::2",
                                    ),
                                ),
                            ),
                        ),
                    )
                },
            ),
            apiBase = "https://warp.test/v0",
            requestOptions = { HttpRequestOptions.DEFAULT },
        )
        val viewModel = WarpGenerateViewModel(
            generator = generator,
            importProfile = { bean ->
                importedBeans.add(bean)
                ProxyEntity(id = 99L, type = ProxyEntity.TYPE_MASQUE)
            },
            ioDispatcher = dispatcher,
        )

        val event = backgroundScope.async { viewModel.uiEvent.first() }
        viewModel.setAcceptTos(true)
        viewModel.generate()
        advanceUntilIdle()

        assertEquals(WarpGenerateUiEvent.Imported, event.await())
        assertEquals(1, importedBeans.size)
        assertIs<MASQUEBean>(importedBeans.single())

        val result = assertNotNull(viewModel.uiState.value.result)
        assertEquals(99L, result.profileId)
        assertEquals(ProxyEntity.TYPE_MASQUE, result.profileType)
        assertEquals("dev-42", result.deviceId)
        assertEquals(WarpAccountType.Free, result.accountType)
        assertFalse(viewModel.uiState.value.isGenerating)
        assertNull(viewModel.uiState.value.alert)
    }

    @Test
    fun `generate surfaces error in alert when transport fails`() = runTest(dispatcher.scheduler) {
        val generator = WarpGenerator(
            api = StubWarpApi(
                onRegister = {
                    Response.error(403, "".toResponseBody("application/json".toMediaType()))
                },
            ),
            apiBase = "https://warp.test/v0",
            requestOptions = { HttpRequestOptions.DEFAULT },
        )
        val viewModel = WarpGenerateViewModel(
            generator = generator,
            importProfile = { error("Should not import on failure") },
            ioDispatcher = dispatcher,
        )

        viewModel.setAcceptTos(true)
        viewModel.generate()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isGenerating)
        assertNull(viewModel.uiState.value.result)
        assertNotNull(viewModel.uiState.value.alert)

        viewModel.dismissAlert()
        assertNull(viewModel.uiState.value.alert)
    }
}
