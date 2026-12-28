package fr.husi.cli

import com.squareup.wire.GrpcStatus
import fr.husi.core.CoreRpcException
import fr.husi.test.FakeCoreClient
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.VPN_ENDPOINT_TYPE_IKEV2
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENCONNECT
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENVPN
import fr.husi.vpn.VpnAuthChallengeState
import fr.husi.vpn.VpnAuthLinksState
import fr.husi.vpn.VpnAuthUrlState
import fr.husi.vpn.VpnEndpointState
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ApiVpnCommandsTest {
    @Test
    fun `device option requests a code when an existing challenge gains the capability`() = runTest {
        val watcher = VpnStatusWatcher()
        val client = FakeCoreClient()
        val first = VpnAuthChallengeState("c1", links = VpnAuthLinksState())
        val endpoint = VpnEndpointState("office", state = VPN_ENDPOINT_STATE_AUTH_PENDING, authChallenge = first)
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(endpoint), 1, null)
        val loop = launch {
            runVpnAuthLoop(client, "vpn", 8020, watcher, InteractiveConsoleInput(), "office", device = true)
        }
        runCurrent()
        val local = VpnAuthUrlState("http://localhost", local = true)
        val updated = first.copy(links = VpnAuthLinksState(listOf(local), canRequestDeviceCode = true))
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(endpoint.copy(authChallenge = updated)), 2, null)
        runCurrent()
        assertEquals("office" to "c1", client.lastVPNDeviceCodeRequest)
        val connected = endpoint.copy(state = VPN_ENDPOINT_STATE_CONNECTED, authChallenge = null)
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(connected), 3, null)
        loop.join()
    }

    @Test
    fun `device code request treats failed precondition as withdrawn`() = runTest {
        val watcher = VpnStatusWatcher()
        val client = FakeCoreClient().apply {
            requestVPNDeviceCodeThrowable = CoreRpcException(GrpcStatus.FAILED_PRECONDITION, "no pending challenge")
        }
        val challenge = VpnAuthChallengeState(
            "c1",
            links = VpnAuthLinksState(canRequestDeviceCode = true),
        )
        val endpoint = VpnEndpointState("office", state = VPN_ENDPOINT_STATE_AUTH_PENDING, authChallenge = challenge)
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(endpoint), 1, null)
        val loop = launch {
            runVpnAuthLoop(client, "vpn", 8020, watcher, InteractiveConsoleInput(), "office", device = true)
        }
        runCurrent()
        assertEquals("office" to "c1", client.lastVPNDeviceCodeRequest)
        val connected = endpoint.copy(state = VPN_ENDPOINT_STATE_CONNECTED, authChallenge = null)
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(connected), 2, null)
        loop.join()
    }

    @Test
    fun `only remote API targets hide local login links`() {
        for (url in listOf("", "local", "localhost:9090", "https://127.0.0.1", "http://[::1]:9090")) {
            assertFalse(isRemoteVpnTarget(url), url)
        }
        assertTrue(isRemoteVpnTarget("vpn.example:9090"))
    }

    @Test
    fun `same challenge gains a device link which expires independently`() {
        val local = VpnAuthUrlState("http://localhost", local = true)
        val device = VpnAuthUrlState("https://login", code = "ABCD", deadline = 50)
        val first = VpnAuthChallengeState("c", links = VpnAuthLinksState(listOf(local), true))
        val updated = first.copy(links = VpnAuthLinksState(listOf(local, device)))
        assertEquals(listOf(local), first.activeUrls(49))
        assertEquals(listOf(local, device), updated.activeUrls(49))
        assertEquals(listOf(local), updated.activeUrls(50))
        assertTrue(updated.copy(deadline = 40).activeUrls(40).isEmpty())
    }

    @Test
    fun `api command registers vpn openconnect and openvpn without ikev2`() {
        val names = ApiCommand().registeredSubcommands().map { it.commandName }
        assertTrue("vpn" in names)
        assertTrue("openconnect" in names)
        assertTrue("openvpn" in names)
        assertFalse("ikev2" in names)
    }

    @Test
    fun `filterVpnEndpoints filters by endpointType and endpointTag`() {
        val endpoints = listOf(
            VpnEndpointState(tag = "oc", endpointType = VPN_ENDPOINT_TYPE_OPENCONNECT, state = VPN_ENDPOINT_STATE_CONNECTED),
            VpnEndpointState(tag = "ovpn", endpointType = VPN_ENDPOINT_TYPE_OPENVPN, state = VPN_ENDPOINT_STATE_CONNECTED),
            VpnEndpointState(tag = "ike", endpointType = VPN_ENDPOINT_TYPE_IKEV2, state = VPN_ENDPOINT_STATE_CONNECTED),
        )

        assertEquals(listOf("oc", "ovpn", "ike"), filterVpnEndpoints(endpoints, "", null).map { it.tag })
        assertEquals(listOf("oc"), filterVpnEndpoints(endpoints, VPN_ENDPOINT_TYPE_OPENCONNECT, null).map { it.tag })
        assertEquals(listOf("ovpn"), filterVpnEndpoints(endpoints, VPN_ENDPOINT_TYPE_OPENVPN, null).map { it.tag })
        assertEquals(listOf("ike"), filterVpnEndpoints(endpoints, "", "ike").map { it.tag })
        assertEquals(emptyList(), filterVpnEndpoints(endpoints, VPN_ENDPOINT_TYPE_OPENCONNECT, "ovpn"))
    }

    @Test
    fun `resolveVpnEndpoint returns the explicit tag when present`() {
        assertEquals("beta", resolveVpnEndpoint(listOf("alpha", "beta"), "beta", "openvpn") { it })
    }

    @Test
    fun `resolveVpnEndpoint throws when the explicit tag is missing`() {
        val error = assertFailsWith<VpnCliException> {
            resolveVpnEndpoint(listOf("alpha"), "x", "openvpn") { it }
        }
        assertEquals("endpoint not found: x", error.message)
    }

    @Test
    fun `resolveVpnEndpoint throws when no endpoint is configured`() {
        val error = assertFailsWith<VpnCliException> {
            resolveVpnEndpoint(emptyList<String>(), null, "openvpn") { it }
        }
        assertEquals("no openvpn endpoint is configured", error.message)
    }

    @Test
    fun `resolveVpnEndpoint implies the single configured endpoint`() {
        assertEquals("only", resolveVpnEndpoint(listOf("only"), null, "openvpn") { it })
    }

    @Test
    fun `resolveVpnEndpoint requires -e when several endpoints exist`() {
        val error = assertFailsWith<VpnCliException> {
            resolveVpnEndpoint(listOf("alpha", "beta"), null, "openvpn") { it }
        }
        assertContains(error.message, "alpha")
        assertContains(error.message, "beta")
        assertContains(error.message, "-e")
    }

    @Test
    fun `classifyVpnSubmitError maps fatal stale and rejected outcomes`() {
        assertEquals(
            VpnSubmitOutcome.FATAL,
            classifyVpnSubmitError(CoreRpcException(GrpcStatus.UNAVAILABLE, "connection lost")),
        )
        assertEquals(
            VpnSubmitOutcome.STALE,
            classifyVpnSubmitError(CoreRpcException(GrpcStatus.FAILED_PRECONDITION, "stale")),
        )
        assertEquals(
            VpnSubmitOutcome.STALE,
            classifyVpnSubmitError(CoreRpcException(GrpcStatus.INVALID_ARGUMENT, "no pending challenge")),
        )
        assertEquals(
            VpnSubmitOutcome.REJECTED,
            classifyVpnSubmitError(CoreRpcException(GrpcStatus.INVALID_ARGUMENT, "wrong password")),
        )
    }

    @Test
    fun `deadline and connected since treat zero as unset`() {
        assertEquals("", formatVpnRemainingSuffix(0L))
        assertEquals("", formatVpnConnectedSince(0L))
    }

    @Test
    fun `a passed deadline reads as zero rather than as a negative duration`() {
        val longGone = System.currentTimeMillis() / 1000 - 60
        assertEquals(" (0s remaining)", formatVpnRemainingSuffix(longGone))
    }
}
