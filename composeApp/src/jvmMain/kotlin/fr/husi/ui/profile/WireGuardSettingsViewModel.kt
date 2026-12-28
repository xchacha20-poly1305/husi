package fr.husi.ui.profile

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.ernestoyaquello.dragdropswipelazycolumn.OrderedItem
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.ktx.applyDefaultValues
import fr.husi.resources.Res
import fr.husi.resources.can_not_be_empty
import fr.husi.resources.peers
import fr.husi.resources.wireguard_duplicate_peer_tag
import fr.husi.resources.wireguard_peer_in_use
import fr.husi.resources.wireguard_peer_tag
import fr.husi.ui.StringOrRes
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

@Immutable
internal data class WireGuardPeerListItem(
    val id: Long,
    val peer: WireGuardPeer,
)

@Immutable
internal data class WireGuardUiState(
    override val customConfig: String = "",
    override val customOutbound: String = "",
    val name: String = "",
    val congestionControl: String = "",
    val localAddress: String = "",
    val privateKey: String = "",
    val mtu: Int = 1420,
    val listenPort: Int = 0,
    val peers: ImmutableList<WireGuardPeerListItem> = persistentListOf(),
) : ProfileEditorUiState

@Stable
internal class WireGuardSettingsViewModel : ProfileEditorViewModel<WireGuardBean>() {
    override fun createBean() = WireGuardBean().applyDefaultValues()

    override val uiState: StateFlow<WireGuardUiState>
        field = MutableStateFlow(WireGuardUiState())

    private var nextPeerItemId = 0L

    /** The peer index that is currently being edited, or -1 when adding a new peer. */
    var editingPeerIndex = -1

    override suspend fun WireGuardBean.writeToUiState() {
        val peerItems = peers.map { peer ->
            WireGuardPeerListItem(
                id = nextPeerItemId++,
                peer = peer.copy(),
            )
        }.toImmutableList()
        uiState.update {
            it.copy(
                customConfig = customConfigJson,
                customOutbound = customOutboundJson,
                name = name,
                congestionControl = congestionControl,
                localAddress = localAddress,
                privateKey = privateKey,
                mtu = mtu,
                listenPort = listenPort,
                peers = peerItems,
            )
        }
    }

    override fun WireGuardBean.loadFromUiState() {
        val state = uiState.value

        customConfigJson = state.customConfig
        customOutboundJson = state.customOutbound
        name = state.name
        congestionControl = state.congestionControl
        localAddress = state.localAddress
        privateKey = state.privateKey
        mtu = state.mtu
        listenPort = state.listenPort
        peers = state.peers.map { it.peer.copy(tag = it.peer.tag.trim()) }.toMutableList()
        val singlePeer = peers.singleOrNull()
        if (singlePeer != null) {
            serverAddress = singlePeer.address
            serverPort = singlePeer.port
        } else {
            serverAddress = "127.0.0.1"
            serverPort = defaultPort
        }
    }

    override suspend fun validateBeforeSave(): Boolean {
        val peers = uiState.value.peers
        if (peers.isEmpty()) {
            emitAlert(
                title = StringOrRes.Res(Res.string.peers),
                message = StringOrRes.Res(Res.string.can_not_be_empty),
            )
            return false
        }
        val seenTags = HashSet<String>()
        for (item in peers) {
            val tag = item.peer.tag.trim()
            if (tag.isEmpty()) continue
            if (!seenTags.add(tag)) {
                emitAlert(
                    title = StringOrRes.Res(Res.string.wireguard_peer_tag),
                    message = StringOrRes.ResWithParams(Res.string.wireguard_duplicate_peer_tag, tag),
                )
                return false
            }
        }
        if (isNew) return true
        val removed = bean.peers.map { it.tag.trim() }.filter { it.isNotEmpty() }.toSet() - seenTags
        if (removed.isEmpty()) return true
        val [tag, owner] = findWireGuardPeerReference(editingId, removed) ?: return true
        emitAlert(
            title = StringOrRes.Res(Res.string.wireguard_peer_tag),
            message = StringOrRes.ResWithParams(Res.string.wireguard_peer_in_use, tag, owner),
        )
        return false
    }

    override fun setCustomConfig(config: String) {
        uiState.update { it.copy(customConfig = config) }
    }

    override fun setCustomOutbound(outbound: String) {
        uiState.update { it.copy(customOutbound = outbound) }
    }

    fun setCongestionControl(value: String) {
        uiState.update { it.copy(congestionControl = value) }
    }

    fun setName(name: String) {
        uiState.update { it.copy(name = name) }
    }

    fun setLocalAddress(address: String) {
        uiState.update { it.copy(localAddress = address) }
    }

    fun setPrivateKey(key: String) {
        uiState.update { it.copy(privateKey = key) }
    }

    fun setMtu(mtu: Int) {
        uiState.update { it.copy(mtu = mtu) }
    }

    fun setListenPort(port: Int) {
        uiState.update { it.copy(listenPort = port) }
    }

    fun onPeerEdited(peer: WireGuardPeer) {
        val targetIndex = editingPeerIndex
        editingPeerIndex = -1
        val normalized = peer.copy(tag = peer.tag.trim())
        uiState.update { state ->
            val updated = state.peers.toMutableList()
            if (targetIndex in updated.indices) {
                val existing = updated[targetIndex]
                updated[targetIndex] = existing.copy(peer = normalized)
            } else {
                updated.add(
                    WireGuardPeerListItem(
                        id = nextPeerItemId++,
                        peer = normalized,
                    ),
                )
            }
            state.copy(peers = updated.toImmutableList())
        }
    }

    fun removePeer(index: Int) {
        editingPeerIndex = -1
        uiState.update { state ->
            if (index !in state.peers.indices) return@update state
            val updated = state.peers.toMutableList()
            updated.removeAt(index)
            state.copy(peers = updated.toImmutableList())
        }
    }

    fun submitPeerReorder(changes: List<OrderedItem<WireGuardPeerListItem>>) {
        uiState.update { state ->
            val currentPeers = state.peers
            val changesMap = changes.associate { it.value.id to it.newIndex }
            val reordered = currentPeers.sortedBy { item ->
                changesMap[item.id] ?: currentPeers.indexOf(item)
            }
            state.copy(peers = reordered.toImmutableList())
        }
    }
}
