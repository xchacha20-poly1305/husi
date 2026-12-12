package fr.husi.vpn

import fr.husi.proto.daemon.IKEv2EndpointStatus
import fr.husi.proto.daemon.IKEv2TunnelInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class IKEv2StatusTest {

    @Test
    fun `IKEv2EndpointStatus maps all fields to state`() {
        val proto = IKEv2EndpointStatus(
            endpointTag = "corp-ikev2",
            state = IKEV2_STATE_CONNECTED,
            stateText = "Connected",
            error = "",
            lastError = "temporary timeout",
            tunnelInfo = IKEv2TunnelInfo(
                server = "vpn.example.com",
                transport = "udp_encapsulation",
                localAddress = "192.0.2.10:4500",
                remoteAddress = "198.51.100.1:4500",
                ipv4 = listOf("10.0.0.2/32"),
                ipv6 = listOf("fd00::2/128"),
                dns = listOf("10.0.0.1"),
                mtu = 1380,
                connectedSince = 1_700_000_000L,
            ),
        )

        val state = proto.toState()
        assertEquals("corp-ikev2", state.tag)
        assertEquals(IKEV2_STATE_CONNECTED, state.state)
        assertEquals("Connected", state.stateText)
        assertEquals("", state.error)
        assertEquals("temporary timeout", state.lastError)

        val info = assertNotNull(state.tunnelInfo)
        assertEquals("vpn.example.com", info.server)
        assertEquals("udp_encapsulation", info.transport)
        assertEquals("192.0.2.10:4500", info.localAddress)
        assertEquals("198.51.100.1:4500", info.remoteAddress)
        assertEquals(listOf("10.0.0.2/32"), info.ipv4)
        assertEquals(listOf("fd00::2/128"), info.ipv6)
        assertEquals(listOf("10.0.0.1"), info.dns)
        assertEquals(1380, info.mtu)
        assertEquals(1_700_000_000L, info.connectedSince)
    }
}
