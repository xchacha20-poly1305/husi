package fr.husi.ui.profile

import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.resources.Res
import fr.husi.resources.can_not_be_empty
import fr.husi.resources.peers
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
    fun `validateBeforeSave allows saving when at least one peer exists`() {
        val viewModel = WireGuardSettingsViewModel()
        viewModel.onPeerEdited(WireGuardPeer(address = "vpn.example.com", port = 51820))

        assertTrue(viewModel.validateBeforeSave())
    }
}
