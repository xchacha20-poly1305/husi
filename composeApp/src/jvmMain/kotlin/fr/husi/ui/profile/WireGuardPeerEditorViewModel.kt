package fr.husi.ui.profile

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.husi.fmt.wireguard.DEFAULT_WIREGUARD_PORT
import fr.husi.fmt.wireguard.WireGuardPeer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

@Immutable
internal data class WireGuardPeerEditorUiState(
    val tag: String = "",
    val address: String = "",
    val port: Int = DEFAULT_WIREGUARD_PORT,
    val publicKey: String = "",
    val preSharedKey: String = "",
    val reserved: String = "",
    val persistentKeepaliveInterval: Int = 0,
)

@Stable
internal class WireGuardPeerEditorViewModel(
    initialPeer: WireGuardPeer,
) : ViewModel() {

    private val initialState = WireGuardPeerEditorUiState(
        tag = initialPeer.tag.trim(),
        address = initialPeer.address,
        port = initialPeer.port,
        publicKey = initialPeer.publicKey,
        preSharedKey = initialPeer.preSharedKey,
        reserved = initialPeer.reserved,
        persistentKeepaliveInterval = initialPeer.persistentKeepaliveInterval,
    )

    val uiState: StateFlow<WireGuardPeerEditorUiState>
        field = MutableStateFlow(initialState)

    val isDirty: StateFlow<Boolean> = uiState
        .map { it != initialState }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    fun toPeer(): WireGuardPeer {
        val state = uiState.value
        return WireGuardPeer(
            address = state.address,
            port = state.port,
            publicKey = state.publicKey,
            preSharedKey = state.preSharedKey,
            reserved = state.reserved,
            persistentKeepaliveInterval = state.persistentKeepaliveInterval,
            tag = state.tag.trim(),
        )
    }

    fun setTag(tag: String) {
        uiState.update { it.copy(tag = tag.trim()) }
    }

    fun setAddress(address: String) {
        uiState.update { it.copy(address = address) }
    }

    fun setPort(port: Int) {
        uiState.update { it.copy(port = port) }
    }

    fun setPublicKey(publicKey: String) {
        uiState.update { it.copy(publicKey = publicKey) }
    }

    fun setPreSharedKey(preSharedKey: String) {
        uiState.update { it.copy(preSharedKey = preSharedKey) }
    }

    fun setReserved(reserved: String) {
        uiState.update { it.copy(reserved = reserved) }
    }

    fun setPersistentKeepaliveInterval(interval: Int) {
        uiState.update { it.copy(persistentKeepaliveInterval = interval) }
    }
}
