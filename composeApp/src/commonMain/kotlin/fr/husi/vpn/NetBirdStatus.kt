package fr.husi.vpn

import fr.husi.proto.daemon.NetBirdActiveExitNode
import fr.husi.proto.daemon.NetBirdEndpointStatus
import fr.husi.proto.daemon.NetBirdExitNodeSelection
import fr.husi.proto.daemon.NetBirdExitNodeStatus
import fr.husi.proto.daemon.NetBirdNetwork
import fr.husi.proto.daemon.NetBirdPeer
import fr.husi.proto.daemon.NetBirdPingResponse

const val NETBIRD_EXIT_NODE_DEFAULT = "default"
const val NETBIRD_EXIT_NODE_DISABLED = "disabled"
const val NETBIRD_EXIT_NODE_NETWORK = "network"
const val NETBIRD_EXIT_NODE_PEER = "peer"

const val NETBIRD_CONNECTION_CONNECTED = "connected"
const val NETBIRD_CONNECTION_CONNECTING = "connecting"
const val NETBIRD_CONNECTION_IDLE = "idle"
const val NETBIRD_CONNECTION_SUSPENDED = "suspended"

const val NETBIRD_PING_HISTORY_SIZE = 30

val NetBirdPeer.displayName: String
    get() = hostName.ifEmpty { netBirdIPs.firstOrNull() ?: publicKey }

private val NetBirdPeer.sortOrder: Int
    get() = when (connection) {
        NETBIRD_CONNECTION_CONNECTED -> 0
        NETBIRD_CONNECTION_CONNECTING, NETBIRD_CONNECTION_IDLE -> 1
        else -> 2
    }

fun formatNetBirdFqdn(fqdn: String): String = fqdn.trimEnd('.')

val NetBirdEndpointStatus.hasExitNodeOptions: Boolean
    get() {
        val currentExitNode = exitNode
        val mode = currentExitNode?.selection?.mode.orEmpty()
        return exitNodes.isNotEmpty() ||
            currentExitNode?.defaultExitNode.orEmpty().isNotEmpty() ||
            mode == NETBIRD_EXIT_NODE_NETWORK ||
            mode == NETBIRD_EXIT_NODE_PEER
    }

fun NetBirdEndpointStatus.peerName(publicKey: String): String =
    peers.firstOrNull { it.publicKey == publicKey }?.displayName ?: publicKey

val NetBirdEndpointStatus.exitNodeSelectionName: String
    get() {
        val currentExitNode = exitNode ?: return ""
        val selection = currentExitNode.selection
        return when (selection?.mode) {
            NETBIRD_EXIT_NODE_NETWORK -> selection.networkID
            NETBIRD_EXIT_NODE_PEER -> peerName(selection.publicKey)
            else -> currentExitNode.defaultExitNode
        }
    }

fun NetBirdEndpointStatus.sortedPeers(): List<NetBirdPeer> =
    peers.sortedWith(compareBy({ it.sortOrder }, { it.displayName }))

fun NetBirdExitNodeSelection?.normalized(): NetBirdExitNodeSelection = when (this?.mode) {
    NETBIRD_EXIT_NODE_DISABLED -> NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_DISABLED)
    NETBIRD_EXIT_NODE_NETWORK -> NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_NETWORK, networkID = networkID)
    NETBIRD_EXIT_NODE_PEER -> NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_PEER, publicKey = publicKey)
    else -> NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_DEFAULT)
}

fun NetBirdExitNodeSelection.matchesActiveNode(node: NetBirdActiveExitNode): Boolean = when (mode) {
    NETBIRD_EXIT_NODE_NETWORK -> node.networkID == networkID
    NETBIRD_EXIT_NODE_PEER -> node.publicKey == publicKey
    else -> false
}

fun NetBirdExitNodeStatus?.hasMissingSelection(
    exitNodes: List<NetBirdNetwork>,
    exitNodePeers: List<NetBirdPeer>,
): Boolean {
    val current = this?.selection.normalized()
    return when (current.mode) {
        NETBIRD_EXIT_NODE_NETWORK -> exitNodes.none { it.id == current.networkID }
        NETBIRD_EXIT_NODE_PEER -> exitNodePeers.none { it.publicKey == current.publicKey }
        else -> false
    }
}

data class NetBirdStatusState(
    val endpoint: NetBirdEndpointStatus? = null,
    val pendingNetworks: Map<String, Boolean> = emptyMap(),
    val subscriptionEnded: Boolean = false,
    val subscriptionError: String? = null,
) {
    val suspended: Boolean
        get() = endpoint?.status?.state == VPN_ENDPOINT_STATE_SUSPENDED

    fun isEnabled(network: NetBirdNetwork): Boolean = pendingNetworks[network.id] ?: network.enabled

    fun applyStatus(status: NetBirdEndpointStatus): NetBirdStatusState {
        val sorted = status.copy(peers = status.sortedPeers())
        val remainingPending = pendingNetworks.filter { [id, enabled] ->
            sorted.networks.any { it.id == id && it.enabled != enabled }
        }
        return NetBirdStatusState(
            endpoint = sorted,
            pendingNetworks = remainingPending,
        )
    }

    fun withPendingNetwork(id: String, enabled: Boolean): NetBirdStatusState =
        copy(pendingNetworks = pendingNetworks + (id to enabled))

    fun withoutPendingNetwork(id: String): NetBirdStatusState =
        copy(pendingNetworks = pendingNetworks - id)
}

data class NetBirdPingState(
    val running: Boolean = false,
    val lastResult: NetBirdPingResponse? = null,
    val latencyHistory: List<Float> = emptyList(),
    val error: String = "",
) {
    fun applyResult(result: NetBirdPingResponse): NetBirdPingState = if (result.error.isEmpty()) {
        copy(
            lastResult = result,
            latencyHistory = (latencyHistory + result.latencyMs.toFloat()).takeLast(NETBIRD_PING_HISTORY_SIZE),
            error = "",
        )
    } else {
        copy(error = result.error)
    }
}
