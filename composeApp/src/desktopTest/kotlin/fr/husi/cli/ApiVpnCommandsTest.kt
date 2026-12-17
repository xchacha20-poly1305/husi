package fr.husi.cli

import com.squareup.wire.GrpcStatus
import fr.husi.core.CoreRpcException
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.VPN_ENDPOINT_TYPE_IKEV2
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENCONNECT
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENVPN
import fr.husi.vpn.VpnEndpointState
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApiVpnCommandsTest {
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
