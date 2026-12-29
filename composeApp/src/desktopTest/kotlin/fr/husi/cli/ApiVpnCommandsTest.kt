@file:OptIn(ExperimentalCoroutinesApi::class)

package fr.husi.cli

import com.squareup.wire.GrpcStatus
import fr.husi.core.CoreRpcException
import fr.husi.test.FakeCoreClient
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.VPN_ENDPOINT_STATE_SUSPENDED
import fr.husi.vpn.VPN_ENDPOINT_TYPE_IKEV2
import fr.husi.vpn.VPN_ENDPOINT_TYPE_NETBIRD
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENCONNECT
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENVPN
import fr.husi.vpn.VpnAuthChallengeState
import fr.husi.vpn.VpnAuthLinksState
import fr.husi.vpn.VpnAuthUrlState
import fr.husi.vpn.VpnEndpointState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApiVpnCommandsTest {
    @Test
    fun `device option requests a code when an existing NetBird challenge gains the capability`() = runTest {
        val watcher = VpnStatusWatcher()
        val client = FakeCoreClient()
        val first = VpnAuthChallengeState("c1", links = VpnAuthLinksState())
        val endpoint = VpnEndpointState(
            tag = "office",
            endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
            state = VPN_ENDPOINT_STATE_AUTH_PENDING,
            authChallenge = first,
        )
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(VpnAuthEndpointStatus(endpoint)), 1, null)
        val loop = launch {
            runVpnAuthLoop(
                client = client,
                authCommand = "netbird login",
                endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
                callbackPort = DEFAULT_CALLBACK_PORT,
                watcher = watcher,
                input = InteractiveConsoleInput(),
                endpointTag = "office",
                device = true,
            )
        }
        runCurrent()
        val local = VpnAuthUrlState("http://localhost", local = true)
        val updated = first.copy(links = VpnAuthLinksState(listOf(local), canRequestDeviceCode = true))
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(
            listOf(VpnAuthEndpointStatus(endpoint.copy(authChallenge = updated))),
            2,
            null,
        )
        runCurrent()
        assertEquals("office" to "c1", client.lastVPNDeviceCodeRequest)
        val connected = endpoint.copy(state = VPN_ENDPOINT_STATE_CONNECTED, authChallenge = null)
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(VpnAuthEndpointStatus(connected)), 3, null)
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
        val endpoint = VpnEndpointState(
            tag = "office",
            endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
            state = VPN_ENDPOINT_STATE_AUTH_PENDING,
            authChallenge = challenge,
        )
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(VpnAuthEndpointStatus(endpoint)), 1, null)
        val loop = launch {
            runVpnAuthLoop(
                client = client,
                authCommand = "netbird login",
                endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
                callbackPort = DEFAULT_CALLBACK_PORT,
                watcher = watcher,
                input = InteractiveConsoleInput(),
                endpointTag = "office",
                device = true,
            )
        }
        runCurrent()
        assertEquals("office" to "c1", client.lastVPNDeviceCodeRequest)
        val connected = endpoint.copy(state = VPN_ENDPOINT_STATE_CONNECTED, authChallenge = null)
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(VpnAuthEndpointStatus(connected)), 2, null)
        loop.join()
    }

    @Test
    fun `non-NetBird endpoints do not request device codes`() = runTest {
        val watcher = VpnStatusWatcher()
        val client = FakeCoreClient()
        val challenge = VpnAuthChallengeState(
            "c1",
            links = VpnAuthLinksState(canRequestDeviceCode = true),
        )
        val endpoint = VpnEndpointState(
            tag = "office",
            endpointType = VPN_ENDPOINT_TYPE_OPENCONNECT,
            state = VPN_ENDPOINT_STATE_AUTH_PENDING,
            authChallenge = challenge,
        )
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(VpnAuthEndpointStatus(endpoint)), 1, null)
        val loop = launch {
            runVpnAuthLoop(
                client = client,
                authCommand = "openconnect auth",
                endpointType = VPN_ENDPOINT_TYPE_OPENCONNECT,
                callbackPort = DEFAULT_CALLBACK_PORT,
                watcher = watcher,
                input = InteractiveConsoleInput(),
                endpointTag = "office",
                device = true,
            )
        }
        runCurrent()
        assertNull(client.lastVPNDeviceCodeRequest)
        val connected = endpoint.copy(state = VPN_ENDPOINT_STATE_CONNECTED, authChallenge = null)
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(VpnAuthEndpointStatus(connected)), 2, null)
        loop.join()
    }

    @Test
    fun `runVpnAuthLoop fails when endpoint becomes suspended`() = runTest {
        val watcher = VpnStatusWatcher()
        val client = FakeCoreClient()
        val endpoint = VpnEndpointState("office", state = VPN_ENDPOINT_STATE_SUSPENDED)
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(listOf(VpnAuthEndpointStatus(endpoint)), 1, null)
        val error = assertFailsWith<VpnCliException> {
            runVpnAuthLoop(
                client = client,
                authCommand = "openconnect auth",
                endpointType = VPN_ENDPOINT_TYPE_OPENCONNECT,
                callbackPort = DEFAULT_CALLBACK_PORT,
                watcher = watcher,
                input = InteractiveConsoleInput(),
                endpointTag = "office",
            )
        }
        assertEquals("endpoint office is suspended", error.message)
    }

    @Test
    fun `runVpnAuthLoop finishes when NetBird endpoint is registered`() = runTest {
        val watcher = VpnStatusWatcher()
        val client = FakeCoreClient()
        val endpoint = VpnEndpointState("nb", endpointType = VPN_ENDPOINT_TYPE_NETBIRD, state = "connecting")
        watcher.snapshots.value = VpnStatusWatcher.Snapshot(
            listOf(VpnAuthEndpointStatus(endpoint, netBirdRegistered = true)),
            1,
            null,
        )
        runVpnAuthLoop(
            client = client,
            authCommand = "netbird login",
            endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
            callbackPort = DEFAULT_CALLBACK_PORT,
            watcher = watcher,
            input = InteractiveConsoleInput(),
            endpointTag = "nb",
        )
    }

    @Test
    fun `isPlaintextRemoteApiUrl only warns for non-HTTPS non-loopback targets`() {
        for (url in listOf("", "local", "localhost:9090", "http://127.0.0.1:9090", "http://[::1]:9090", "https://vpn.example:9090")) {
            assertFalse(isPlaintextRemoteApiUrl(url), url)
        }
        assertTrue(isPlaintextRemoteApiUrl("vpn.example:9090"))
        assertTrue(isPlaintextRemoteApiUrl("http://vpn.example:9090"))
    }

    @Test
    fun `activeVpnAuthUrls filters per-link deadlines`() {
        val local = VpnAuthUrlState("http://localhost", local = true)
        val device = VpnAuthUrlState("https://login", code = "ABCD", deadline = 50)
        val links = VpnAuthLinksState(listOf(local, device), canRequestDeviceCode = true)
        assertEquals(listOf(local, device), activeVpnAuthUrls(links, 49))
        assertEquals(listOf(local), activeVpnAuthUrls(links, 50))
    }

    @Test
    fun `describeVpnEndpoint formats links before message using sing-box labels`() {
        val challenge = VpnAuthChallengeState(
            id = "c1",
            message = "Open the login page",
            deadline = 200,
            links = VpnAuthLinksState(
                urls = listOf(
                    VpnAuthUrlState("http://127.0.0.1:8080/login", local = true),
                    VpnAuthUrlState("https://login.example/device", local = false, code = "ABCD", deadline = 160),
                ),
                canRequestDeviceCode = true,
            ),
        )
        val endpoint = VpnEndpointState("nb", state = VPN_ENDPOINT_STATE_AUTH_PENDING, authChallenge = challenge)
        val block = BlockWriter()
        describeVpnEndpoint(block, endpoint, nowEpochSeconds = 100)
        val rendered = block.render()
        assertContains(rendered, "Challenge:    links")
        assertContains(rendered, "Local URL:    http://127.0.0.1:8080/login")
        assertContains(rendered, "URL:          https://login.example/device")
        assertContains(rendered, "Code:         ABCD")
        assertContains(rendered, "URL expires:  in 1m0s")
        assertContains(rendered, "Device code:  available")
        assertContains(rendered, "Message:      Open the login page")
        assertContains(rendered, "Deadline:     in 1m40s")
        assertTrue(rendered.indexOf("Device code:") < rendered.indexOf("Message:"))
    }

    @Test
    fun `api command registers openconnect openvpn ikev2 and sstp matching sing-box`() {
        val subcommands = ApiCommand().registeredSubcommands().associateBy { it.commandName }
        assertFalse("vpn" in subcommands)
        assertTrue("openconnect" in subcommands)
        assertTrue("openvpn" in subcommands)
        assertTrue("ikev2" in subcommands)
        assertTrue("sstp" in subcommands)

        val openConnectSub = subcommands.getValue("openconnect").registeredSubcommands().associateBy { it.commandName }
        assertEquals(setOf("status", "auth"), openConnectSub.keys)
        val openConnectAuthFlags = openConnectSub.getValue("auth").registeredOptions().flatMap { it.names }
        assertTrue("--callback-port" in openConnectAuthFlags)
        assertFalse("--device" in openConnectAuthFlags)

        val openVpnSub = subcommands.getValue("openvpn").registeredSubcommands().associateBy { it.commandName }
        assertEquals(setOf("status", "auth"), openVpnSub.keys)
        val openVpnAuthFlags = openVpnSub.getValue("auth").registeredOptions().flatMap { it.names }
        assertFalse("--callback-port" in openVpnAuthFlags)
        assertFalse("--device" in openVpnAuthFlags)

        assertEquals(setOf("status"), subcommands.getValue("ikev2").registeredSubcommands().map { it.commandName }.toSet())
        assertEquals(setOf("status"), subcommands.getValue("sstp").registeredSubcommands().map { it.commandName }.toSet())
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
