package fr.husi.ui.profile

import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.test.MainDispatcherTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class WireGuardPeerEditorViewModelTest : MainDispatcherTest() {

    @Test
    fun `initialPeer populates uiState`() {
        val peer = WireGuardPeer(
            address = "vpn.example.com",
            port = 51821,
            publicKey = "pub-key",
            preSharedKey = "psk",
            reserved = "0,1,2",
            persistentKeepaliveInterval = 25,
            tag = "jp",
        )
        val viewModel = WireGuardPeerEditorViewModel(peer)
        val state = viewModel.uiState.value

        assertEquals("jp", state.tag)
        assertEquals("vpn.example.com", state.address)
        assertEquals(51821, state.port)
        assertEquals("pub-key", state.publicKey)
        assertEquals("psk", state.preSharedKey)
        assertEquals("0,1,2", state.reserved)
        assertEquals(25, state.persistentKeepaliveInterval)
        assertEquals(peer, viewModel.toPeer())
    }

    @Test
    fun `isDirty tracks changes relative to initialPeer`() = runTest(dispatcher.scheduler) {
        val viewModel = WireGuardPeerEditorViewModel(WireGuardPeer(address = "initial.example.com"))
        val collector = backgroundScope.launch { viewModel.isDirty.collect {} }

        advanceUntilIdle()
        assertFalse(viewModel.isDirty.value)

        viewModel.setAddress("changed.example.com")
        advanceUntilIdle()
        assertTrue(viewModel.isDirty.value)

        viewModel.setAddress("initial.example.com")
        advanceUntilIdle()
        assertFalse(viewModel.isDirty.value)

        collector.cancel()
    }

    @Test
    fun `setters update toPeer result`() {
        val viewModel = WireGuardPeerEditorViewModel(WireGuardPeer())

        viewModel.setTag("  sg  ")
        viewModel.setAddress("peer.example.com")
        viewModel.setPort(51900)
        viewModel.setPublicKey("pub")
        viewModel.setPreSharedKey("psk")
        viewModel.setReserved("AAEC")
        viewModel.setPersistentKeepaliveInterval(15)

        assertEquals(
            WireGuardPeer(
                address = "peer.example.com",
                port = 51900,
                publicKey = "pub",
                preSharedKey = "psk",
                reserved = "AAEC",
                persistentKeepaliveInterval = 15,
                tag = "sg",
            ),
            viewModel.toPeer(),
        )
    }
}
