package fr.husi.vpn

import fr.husi.proto.daemon.NetBirdActiveExitNode
import fr.husi.proto.daemon.NetBirdEndpointStatus
import fr.husi.proto.daemon.NetBirdExitNodeSelection
import fr.husi.proto.daemon.NetBirdExitNodeStatus
import fr.husi.proto.daemon.NetBirdNetwork
import fr.husi.proto.daemon.NetBirdPeer
import fr.husi.proto.daemon.NetBirdPingResponse
import fr.husi.proto.daemon.VPNEndpointStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NetBirdStatusTest {

    @Test
    fun `peer display name falls back from hostName to first IP to publicKey`() {
        assertEquals(
            "laptop",
            NetBirdPeer(publicKey = "pk1", hostName = "laptop", netBirdIPs = listOf("100.64.0.1")).displayName,
        )
        assertEquals(
            "100.64.0.2",
            NetBirdPeer(publicKey = "pk2", netBirdIPs = listOf("100.64.0.2")).displayName,
        )
        assertEquals(
            "pk3",
            NetBirdPeer(publicKey = "pk3").displayName,
        )
    }

    @Test
    fun `formatNetBirdFqdn strips trailing dots`() {
        assertEquals("peer.netbird.selfhosted", formatNetBirdFqdn("peer.netbird.selfhosted."))
        assertEquals("peer.netbird.selfhosted", formatNetBirdFqdn("peer.netbird.selfhosted"))
    }

    @Test
    fun `sortedPeers groups by connection priority then display name`() {
        val status = NetBirdEndpointStatus(
            peers = listOf(
                NetBirdPeer(publicKey = "d1", hostName = "alpha", connection = "disconnected"),
                NetBirdPeer(publicKey = "i1", hostName = "bravo", connection = NETBIRD_CONNECTION_IDLE),
                NetBirdPeer(publicKey = "c2", hostName = "zulu", connection = NETBIRD_CONNECTION_CONNECTED),
                NetBirdPeer(publicKey = "c1", hostName = "charlie", connection = NETBIRD_CONNECTION_CONNECTED),
                NetBirdPeer(publicKey = "k1", hostName = "alpha-conn", connection = NETBIRD_CONNECTION_CONNECTING),
            ),
        )
        assertEquals(
            listOf("c1", "c2", "k1", "i1", "d1"),
            status.sortedPeers().map { it.publicKey },
        )
    }

    @Test
    fun `exit node helpers detect options, missing selection, and active matches`() {
        val peer = NetBirdPeer(publicKey = "pk-exit", hostName = "exit-box", exitNodeOption = true)
        val network = NetBirdNetwork(id = "corp-exit", enabled = true)
        val status = NetBirdEndpointStatus(
            peers = listOf(peer),
            exitNodes = listOf(network),
            exitNode = NetBirdExitNodeStatus(
                selection = NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_PEER, publicKey = "pk-exit"),
                ipv4 = NetBirdActiveExitNode(publicKey = "pk-exit"),
            ),
        )

        assertTrue(status.hasExitNodeOptions)
        assertEquals("exit-box", status.exitNodeSelectionName)
        assertFalse(status.exitNode.hasMissingSelection(status.exitNodes, listOf(peer)))
        assertTrue(
            NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_PEER, publicKey = "pk-exit")
                .matchesActiveNode(NetBirdActiveExitNode(publicKey = "pk-exit")),
        )

        val missingPeerStatus = NetBirdExitNodeStatus(
            selection = NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_PEER, publicKey = "gone"),
        )
        assertTrue(missingPeerStatus.hasMissingSelection(status.exitNodes, listOf(peer)))

        val missingNetworkStatus = NetBirdExitNodeStatus(
            selection = NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_NETWORK, networkID = "gone-net"),
        )
        assertTrue(missingNetworkStatus.hasMissingSelection(status.exitNodes, listOf(peer)))
    }

    @Test
    fun `status state reconciles optimistic pending network updates`() {
        val initial = NetBirdEndpointStatus(
            status = VPNEndpointStatus(state = VPN_ENDPOINT_STATE_CONNECTED),
            networks = listOf(
                NetBirdNetwork(id = "net-a", enabled = false),
                NetBirdNetwork(id = "net-b", enabled = true),
            ),
        )
        var state = NetBirdStatusState().applyStatus(initial)
        assertFalse(state.suspended)
        assertFalse(state.isEnabled(initial.networks[0]))

        state = state.withPendingNetwork("net-a", true)
        assertTrue(state.isEnabled(initial.networks[0]))

        // Still pending when server hasn't caught up yet
        state = state.applyStatus(initial)
        assertEquals(mapOf("net-a" to true), state.pendingNetworks)

        // Cleared once server confirms enabled = true
        val confirmed = initial.copy(
            networks = listOf(
                NetBirdNetwork(id = "net-a", enabled = true),
                NetBirdNetwork(id = "net-b", enabled = true),
            ),
        )
        state = state.applyStatus(confirmed)
        assertTrue(state.pendingNetworks.isEmpty())

        // Suspended state is reflected from status
        val suspended = confirmed.copy(status = VPNEndpointStatus(state = VPN_ENDPOINT_STATE_SUSPENDED))
        assertTrue(state.applyStatus(suspended).suspended)
    }

    @Test
    fun `ping state caps latency history and records errors`() {
        var ping = NetBirdPingState(running = true)
        for (index in 1..(NETBIRD_PING_HISTORY_SIZE + 5)) {
            ping = ping.applyResult(
                NetBirdPingResponse(
                    latencyMs = index.toDouble(),
                    isDirect = true,
                    endpoint = "1.2.3.4:51820",
                ),
            )
        }
        assertEquals(NETBIRD_PING_HISTORY_SIZE, ping.latencyHistory.size)
        assertEquals(6f, ping.latencyHistory.first())
        assertEquals(35f, ping.latencyHistory.last())
        assertEquals("", ping.error)

        val errored = ping.applyResult(NetBirdPingResponse(error = "timeout"))
        assertEquals("timeout", errored.error)
        assertEquals(NETBIRD_PING_HISTORY_SIZE, errored.latencyHistory.size)
    }
}
