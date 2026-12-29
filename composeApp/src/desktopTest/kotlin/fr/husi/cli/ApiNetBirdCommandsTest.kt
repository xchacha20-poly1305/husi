@file:OptIn(ExperimentalCoroutinesApi::class)

package fr.husi.cli

import fr.husi.proto.daemon.NetBirdActiveExitNode
import fr.husi.proto.daemon.NetBirdEndpointStatus
import fr.husi.proto.daemon.NetBirdExitNodeSelection
import fr.husi.proto.daemon.NetBirdPeer
import fr.husi.proto.daemon.NetBirdPingResponse
import fr.husi.proto.daemon.VPNAuthChallenge
import fr.husi.proto.daemon.VPNAuthLinks
import fr.husi.proto.daemon.VPNEndpointStatus
import fr.husi.test.FakeCoreClient
import fr.husi.ui.vpn.NetBirdControl
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTING
import fr.husi.vpn.VPN_ENDPOINT_STATE_SUSPENDED
import fr.husi.vpn.VPN_ENDPOINT_TYPE_NETBIRD
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApiNetBirdCommandsTest {

    private class FakeNetBirdControl(
        private val flows: List<MutableSharedFlow<NetBirdEndpointStatus>>,
    ) : NetBirdControl {
        var statusCalls = 0
        val loginTags = mutableListOf<String>()

        override fun status(tag: String): Flow<NetBirdEndpointStatus> {
            val index = statusCalls.coerceAtMost(flows.lastIndex)
            statusCalls += 1
            return flows[index]
        }

        override fun ping(tag: String, publicKey: String): Flow<NetBirdPingResponse> = emptyFlow()
        override suspend fun login(tag: String) {
            loginTags += tag
        }

        override suspend fun logout(tag: String) = Unit
        override suspend fun selectExitNode(tag: String, selection: NetBirdExitNodeSelection) = Unit
        override suspend fun setNetworksEnabled(tag: String, ids: List<String>, enabled: Boolean) = Unit
    }

    @Test
    fun `netbird command registers status and login with device flag`() {
        val subcommands = ApiNetBirdCommand().registeredSubcommands().associateBy { it.commandName }
        assertEquals(
            setOf("status", "peer", "exit-node", "network", "ping", "login", "logout"),
            subcommands.keys,
        )
        val loginFlags = subcommands.getValue("login").registeredOptions().flatMap { it.names }
        assertTrue("-e" in loginFlags)
        assertTrue("--endpoint" in loginFlags)
        assertTrue("--device" in loginFlags)
        val statusFlags = subcommands.getValue("status").registeredOptions().flatMap { it.names }
        assertTrue("-e" in statusFlags)
        assertTrue("--endpoint" in statusFlags)
    }

    @Test
    fun `validateNetBirdStatus rejects suspended endpoints`() {
        val suspended = NetBirdEndpointStatus(
            status = VPNEndpointStatus(endpointTag = "nb", state = VPN_ENDPOINT_STATE_SUSPENDED),
        )
        val error = assertFailsWith<VpnCliException> {
            validateNetBirdStatus(suspended)
        }
        assertEquals("endpoint nb is suspended", error.message)

        val active = NetBirdEndpointStatus(
            status = VPNEndpointStatus(endpointTag = "nb", state = VPN_ENDPOINT_STATE_CONNECTING),
        )
        assertEquals(active, validateNetBirdStatus(active))
    }

    @Test
    fun `runNetBirdLogin calls login and resubscribes when unregistered without challenge`() = runTest {
        val initialFlow = MutableSharedFlow<NetBirdEndpointStatus>(replay = 1, extraBufferCapacity = 4)
        val retryFlow = MutableSharedFlow<NetBirdEndpointStatus>(replay = 1, extraBufferCapacity = 4)
        initialFlow.tryEmit(
            NetBirdEndpointStatus(
                status = VPNEndpointStatus(
                    endpointTag = "nb",
                    endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
                    state = VPN_ENDPOINT_STATE_CONNECTING,
                ),
                registered = false,
            ),
        )
        retryFlow.tryEmit(
            NetBirdEndpointStatus(
                status = VPNEndpointStatus(
                    endpointTag = "nb",
                    endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
                    state = VPN_ENDPOINT_STATE_AUTH_PENDING,
                    authChallenge = VPNAuthChallenge(id = "c1", links = VPNAuthLinks(canRequestDeviceCode = true)),
                ),
                registered = false,
            ),
        )
        val fakeNetBird = FakeNetBirdControl(listOf(initialFlow, retryFlow))
        val client = FakeCoreClient().apply {
            netBird = fakeNetBird
        }

        val job = launch {
            runNetBirdLogin(client, endpointTag = "", device = true)
        }
        runCurrent()
        assertEquals(listOf("nb"), fakeNetBird.loginTags)
        assertEquals(2, fakeNetBird.statusCalls)
        assertEquals("nb" to "c1", client.lastVPNDeviceCodeRequest)

        retryFlow.emit(
            NetBirdEndpointStatus(
                status = VPNEndpointStatus(
                    endpointTag = "nb",
                    endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
                    state = VPN_ENDPOINT_STATE_CONNECTING,
                ),
                registered = true,
            ),
        )
        job.join()
    }

    @Test
    fun `runNetBirdLogin resumes existing challenge without calling login RPC`() = runTest {
        val flow = MutableSharedFlow<NetBirdEndpointStatus>(replay = 1, extraBufferCapacity = 4)
        flow.tryEmit(
            NetBirdEndpointStatus(
                status = VPNEndpointStatus(
                    endpointTag = "nb",
                    endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
                    state = VPN_ENDPOINT_STATE_AUTH_PENDING,
                    authChallenge = VPNAuthChallenge(id = "c2", links = VPNAuthLinks(canRequestDeviceCode = true)),
                ),
                registered = false,
            ),
        )
        val fakeNetBird = FakeNetBirdControl(listOf(flow))
        val client = FakeCoreClient().apply {
            netBird = fakeNetBird
        }

        val job = launch {
            runNetBirdLogin(client, endpointTag = "nb", device = true)
        }
        runCurrent()
        assertEquals(emptyList(), fakeNetBird.loginTags)
        assertEquals(1, fakeNetBird.statusCalls)
        assertEquals("nb" to "c2", client.lastVPNDeviceCodeRequest)

        flow.emit(
            NetBirdEndpointStatus(
                status = VPNEndpointStatus(
                    endpointTag = "nb",
                    endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
                    state = VPN_ENDPOINT_STATE_CONNECTING,
                ),
                registered = true,
            ),
        )
        job.join()
    }

    @Test
    fun `netBirdPeerEntries puts self first followed by peers`() {
        val self = NetBirdPeer(publicKey = "self-key", hostName = "my-box")
        val peer1 = NetBirdPeer(publicKey = "peer-1", hostName = "server")
        val endpoint = NetBirdEndpointStatus(self = self, peers = listOf(peer1))

        val entries = netBirdPeerEntries(endpoint)
        assertEquals(2, entries.size)
        assertTrue(entries[0].self)
        assertEquals("self-key", entries[0].peer.publicKey)
        assertEquals("peer-1", entries[1].peer.publicKey)
    }

    @Test
    fun `netBirdPeerName falls back across fqdn hostName publicKey`() {
        val withFqdn = NetBirdPeer(fqdn = "node1.netbird.cloud.", hostName = "node1", publicKey = "key1")
        assertEquals("node1.netbird.cloud", netBirdPeerName(withFqdn))

        val withHost = NetBirdPeer(hostName = "node2", publicKey = "key2")
        assertEquals("node2", netBirdPeerName(withHost))

        val withKeyOnly = NetBirdPeer(publicKey = "key3")
        assertEquals("key3", netBirdPeerName(withKeyOnly))
    }

    @Test
    fun `netBirdPeerAddress returns first IP or empty`() {
        val withIps = NetBirdPeer(netBirdIPs = listOf("100.64.0.1", "fd00::1"))
        assertEquals("100.64.0.1", netBirdPeerAddress(withIps))

        val withoutIps = NetBirdPeer()
        assertEquals("", netBirdPeerAddress(withoutIps))
    }

    @Test
    fun `formatNetBirdConnection handles self disconnected relayed and direct`() {
        assertEquals("", formatNetBirdConnection(NetBirdPeerEntry(NetBirdPeer(connection = "connected"), self = true)))
        assertEquals("idle", formatNetBirdConnection(NetBirdPeerEntry(NetBirdPeer(connection = "idle"))))
        assertEquals(
            "relayed",
            formatNetBirdConnection(NetBirdPeerEntry(NetBirdPeer(connection = "connected", relayed = true))),
        )
        assertEquals(
            "direct",
            formatNetBirdConnection(NetBirdPeerEntry(NetBirdPeer(connection = "connected", relayed = false))),
        )
    }

    @Test
    fun `formatNetBirdActiveExitNode resolves peer name or falls back to public key`() {
        val peer = NetBirdPeer(publicKey = "pk-1", fqdn = "exit.netbird.cloud.")
        val endpoint = NetBirdEndpointStatus(peers = listOf(peer))

        assertEquals("none", formatNetBirdActiveExitNode(endpoint, null))
        assertEquals(
            "net-1 via exit.netbird.cloud",
            formatNetBirdActiveExitNode(endpoint, NetBirdActiveExitNode(networkID = "net-1", publicKey = "pk-1")),
        )
        assertEquals(
            "net-2 via pk-missing",
            formatNetBirdActiveExitNode(endpoint, NetBirdActiveExitNode(networkID = "net-2", publicKey = "pk-missing")),
        )
    }

    @Test
    fun `formatNetBirdPong formats direct relayed and unnamed relay replies`() {
        assertEquals(
            "pong from node1 (100.64.0.2) via 1.2.3.4:51820 in 12ms",
            formatNetBirdPong(
                "node1",
                "100.64.0.2",
                NetBirdPingResponse(endpoint = "1.2.3.4:51820", latencyMs = 12.3),
            ),
        )
        assertEquals(
            "pong from node1 (100.64.0.2) via relay rel.example.com in 45ms",
            formatNetBirdPong(
                "node1",
                "100.64.0.2",
                NetBirdPingResponse(relayServer = "rel.example.com", latencyMs = 45.0),
            ),
        )
        assertEquals(
            "pong from node1 (100.64.0.2) via relay in 45ms",
            formatNetBirdPong(
                "node1",
                "100.64.0.2",
                NetBirdPingResponse(relayServer = "", latencyMs = 45.0),
            ),
        )
    }

    @Test
    fun `resolveNetBirdPeer matches by publicKey IP fqdn label and hostName`() {
        val p1 = NetBirdPeerEntry(NetBirdPeer(publicKey = "pk-1", netBirdIPs = listOf("100.64.0.10")))
        val p2 = NetBirdPeerEntry(NetBirdPeer(publicKey = "pk-2", fqdn = "nas.netbird.cloud."))
        val p3 = NetBirdPeerEntry(NetBirdPeer(publicKey = "pk-3", hostName = "raspberrypi"))
        val entries = listOf(p1, p2, p3)

        assertEquals("pk-1", resolveNetBirdPeer(entries, "pk-1").entry?.peer?.publicKey)
        assertEquals("pk-1", resolveNetBirdPeer(entries, "100.64.0.10").entry?.peer?.publicKey)
        assertEquals("pk-2", resolveNetBirdPeer(entries, "nas.netbird.cloud").entry?.peer?.publicKey)
        assertEquals("pk-2", resolveNetBirdPeer(entries, "nas.netbird.cloud.").entry?.peer?.publicKey)
        assertEquals("pk-2", resolveNetBirdPeer(entries, "nas").entry?.peer?.publicKey)
        assertEquals("pk-3", resolveNetBirdPeer(entries, "raspberrypi").entry?.peer?.publicKey)
    }

    @Test
    fun `resolveNetBirdPeer reports ambiguous error and not found`() {
        val p1 = NetBirdPeerEntry(
            NetBirdPeer(publicKey = "pk-1", hostName = "server", netBirdIPs = listOf("100.64.0.1")),
        )
        val p2 = NetBirdPeerEntry(
            NetBirdPeer(publicKey = "pk-2", hostName = "server", netBirdIPs = listOf("100.64.0.2")),
        )
        val ambiguous = resolveNetBirdPeer(listOf(p1, p2), "server")
        assertNull(ambiguous.entry)
        assertNotNull(ambiguous.error)
        assertContains(ambiguous.error, "ambiguous peer: server")
        assertContains(ambiguous.error, "pk-1")
        assertContains(ambiguous.error, "pk-2")

        val missing = resolveNetBirdPeer(listOf(p1), "nonexistent")
        assertNull(missing.entry)
        assertEquals("peer not found: nonexistent", missing.error)
    }
}
