package fr.husi.tailscale

import fr.husi.core.remote.CoreTarget
import fr.husi.proto.daemon.TailscaleEndpointStatus
import fr.husi.proto.daemon.TailscalePeer
import fr.husi.proto.daemon.TailscalePingResponse
import fr.husi.proto.daemon.TailscaleStatusUpdate
import fr.husi.proto.daemon.Version
import fr.husi.test.FakeCoreClient
import fr.husi.test.MainDispatcherTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TailscalePeerViewModelTest : MainDispatcherTest() {

    @Test
    fun `ping history keeps the latest thirty samples`() = runTest(dispatcher.scheduler) {
        val client = object : FakeCoreClient() {
            override fun tailscalePing(tag: String, ip: String): Flow<TailscalePingResponse> = flow {
                repeat(TAILSCALE_PING_HISTORY_SIZE + 1) { index ->
                    emit(TailscalePingResponse(latencyMs = (index + 1).toDouble()))
                }
            }
        }
        client.tailscaleStatusFlow.tryEmit(
            TailscaleStatusUpdate(
                endpoints = listOf(TailscaleEndpointStatus(endpointTag = "ts")),
            ),
        )
        val viewModel = TailscalePeerViewModel(
            endpointTag = "ts",
            peerId = "laptop",
            // Not backgroundScope: advanceUntilIdle stops once only background work is left.
            repository = TailscaleStatusRepository(
                MutableStateFlow(CoreTarget(client)),
                CoroutineScope(dispatcher),
            ),
            ioDispatcher = dispatcher,
        )
        advanceUntilIdle()

        viewModel.startPing("100.64.0.2")
        advanceUntilIdle()

        val history = viewModel.uiState.value.ping.latencyHistory
        assertEquals(TAILSCALE_PING_HISTORY_SIZE, history.size)
        assertEquals(2f, history.first())
        assertEquals((TAILSCALE_PING_HISTORY_SIZE + 1).toFloat(), history.last())
        assertFalse(viewModel.uiState.value.ping.running)
    }

    @Test
    fun `reauthenticate calls rpc and closes peer screen on success`() = runTest(dispatcher.scheduler) {
        val client = FakeCoreClient().apply {
            nextDaemonVersion = Version(apiVersion = TAILSCALE_MIN_API_VERSION_REAUTHENTICATE)
        }
        client.tailscaleStatusFlow.tryEmit(
            TailscaleStatusUpdate(
                endpoints = listOf(
                    TailscaleEndpointStatus(
                        endpointTag = "ts",
                        self = TailscalePeer(hostName = "laptop"),
                    ),
                ),
            ),
        )
        val viewModel = TailscalePeerViewModel(
            endpointTag = "ts",
            peerId = "laptop",
            repository = TailscaleStatusRepository(
                MutableStateFlow(CoreTarget(client)),
                CoroutineScope(dispatcher),
            ),
            ioDispatcher = dispatcher,
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.supportsReauthenticate)

        val closedEvent = backgroundScope.async { viewModel.closed.first() }
        viewModel.reauthenticate()
        advanceUntilIdle()

        assertEquals("ts", client.lastTailscaleReauthenticate)
        closedEvent.await()
    }

    @Test
    fun `reauthenticate emits error message without closing on failure`() = runTest(dispatcher.scheduler) {
        val client = FakeCoreClient().apply {
            nextDaemonVersion = Version(apiVersion = TAILSCALE_MIN_API_VERSION_REAUTHENTICATE - 1)
            tailscaleReauthenticateThrowable = IllegalStateException("not ready")
        }
        client.tailscaleStatusFlow.tryEmit(
            TailscaleStatusUpdate(
                endpoints = listOf(
                    TailscaleEndpointStatus(
                        endpointTag = "ts",
                        self = TailscalePeer(hostName = "laptop"),
                    ),
                ),
            ),
        )
        val viewModel = TailscalePeerViewModel(
            endpointTag = "ts",
            peerId = "laptop",
            repository = TailscaleStatusRepository(
                MutableStateFlow(CoreTarget(client)),
                CoroutineScope(dispatcher),
            ),
            ioDispatcher = dispatcher,
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.supportsReauthenticate)

        var closedCount = 0
        val closedJob = backgroundScope.async {
            viewModel.closed.collect { closedCount++ }
        }
        val uiEvent = backgroundScope.async { viewModel.uiEvent.first() }
        viewModel.reauthenticate()
        advanceUntilIdle()

        val event = assertIs<TailscaleUiEvent.Message>(uiEvent.await())
        assertEquals("not ready", event.message)
        assertEquals(0, closedCount)
        closedJob.cancel()
    }
}
