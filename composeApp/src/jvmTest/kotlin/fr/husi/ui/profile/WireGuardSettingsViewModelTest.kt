package fr.husi.ui.profile

import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.resources.Res
import fr.husi.resources.can_not_be_empty
import fr.husi.resources.peers
import fr.husi.resources.wireguard_duplicate_peer_tag
import fr.husi.resources.wireguard_peer_tag
import fr.husi.test.MainDispatcherTest
import fr.husi.ui.StringOrRes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class WireGuardSettingsViewModelTest : MainDispatcherTest() {

    @Test
    fun `validateBeforeSave rejects empty peers and emits alert`() = runTest(dispatcher.scheduler) {
        val viewModel = WireGuardSettingsViewModel()
        val eventDeferred = backgroundScope.async { viewModel.uiEvent.first() }

        assertFalse(viewModel.validateBeforeSave())
        advanceUntilIdle()

        val alert = assertIs<ProfileEditorUiEvent.Alert>(eventDeferred.await())
        assertEquals(StringOrRes.Res(Res.string.peers), alert.title)
        assertEquals(StringOrRes.Res(Res.string.can_not_be_empty), alert.message)
    }

    @Test
    fun `validateBeforeSave allows saving when at least one peer exists`() = runTest(dispatcher.scheduler) {
        val viewModel = WireGuardSettingsViewModel()
        viewModel.onPeerEdited(WireGuardPeer(address = "vpn.example.com", port = 51820))

        assertTrue(viewModel.validateBeforeSave())
    }

    @Test
    fun `validateBeforeSave allows multiple peers with blank or distinct tags`() = runTest(dispatcher.scheduler) {
        val viewModel = WireGuardSettingsViewModel()
        viewModel.onPeerEdited(WireGuardPeer(address = "a.example.com", tag = ""))
        viewModel.onPeerEdited(WireGuardPeer(address = "b.example.com", tag = "   "))
        viewModel.onPeerEdited(WireGuardPeer(address = "c.example.com", tag = "jp"))
        viewModel.onPeerEdited(WireGuardPeer(address = "d.example.com", tag = "us"))

        assertTrue(viewModel.validateBeforeSave())
    }

    @Test
    fun `validateBeforeSave rejects duplicate non-empty peer tags and emits alert`() =
        runTest(dispatcher.scheduler) {
            val viewModel = WireGuardSettingsViewModel()
            viewModel.onPeerEdited(WireGuardPeer(address = "a.example.com", tag = "jp"))
            viewModel.onPeerEdited(WireGuardPeer(address = "b.example.com", tag = " jp "))
            val eventDeferred = backgroundScope.async { viewModel.uiEvent.first() }

            assertFalse(viewModel.validateBeforeSave())
            advanceUntilIdle()

            val alert = assertIs<ProfileEditorUiEvent.Alert>(eventDeferred.await())
            assertEquals(StringOrRes.Res(Res.string.wireguard_peer_tag), alert.title)
            val message = assertIs<StringOrRes.ResWithParams>(alert.message)
            assertEquals(Res.string.wireguard_duplicate_peer_tag, message.resource)
            assertEquals(listOf<Any>("jp"), message.params.toList())
        }
}
