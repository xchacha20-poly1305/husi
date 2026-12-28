package fr.husi.fmt

import fr.husi.fmt.ikev2.IKEv2Bean
import fr.husi.fmt.masque.MASQUEBean
import fr.husi.fmt.netbird.NetBirdBean
import fr.husi.fmt.openconnect.OpenConnectBean
import fr.husi.fmt.openvpn.OpenVPNBean
import fr.husi.fmt.sstp.SSTPBean
import fr.husi.fmt.tailscale.TailscaleBean
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.io.BinaryInput
import fr.husi.ktx.toJsonMapKxs
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.reflect.KMutableProperty1
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

class EndpointCongestionControlTest {

    @Test
    fun `WireGuard preserves endpoint congestion control and reads legacy profiles`() = runTest {
        checkEndpoint(
            bean = WireGuardBean(),
            control = WireGuardBean::congestionControl,
            legacyProfile = "BAAAADEyNy4wLjAusQAAAACBgYwFAAAAAAAAAAAAAAQAAABsZWdhY/mBgQAAAAAAAAgAAAAAAAAAAA==",
        )
    }

    @Test
    fun `OpenConnect preserves endpoint congestion control and reads legacy profiles`() = runTest {
        checkEndpoint(
            bean = OpenConnectBean(),
            control = OpenConnectBean::congestionControl,
            legacyProfile = "AgAAADEyNy4wLjAusTgEAABodHRwczovLzEyNy4wLjAusYGBgYGBgQCBgYGBgYGBAAAAAIEAgYEEAAAA" +
                "bGVnYWP5gYEAAAAAAAAIAAAAAAAAAAA=",
        )
    }

    @Test
    fun `OpenVPN preserves endpoint congestion control and reads legacy profiles`() = runTest {
        checkEndpoint(
            bean = OpenVPNBean(),
            control = OpenVPNBean::congestionControl,
            legacyProfile = "AQAAADEyNy4wLjAusaoEAAB1ZPCBgYGBgYGBgYGBgYEA3AUAAIGBgYGBBAAAAGxlZ2Fj+YGBAAAAAAAA" +
                "CAAAAAAAAAAA",
        )
    }

    @Test
    fun `MASQUE preserves endpoint congestion control and reads legacy profiles`() = runTest {
        checkEndpoint(
            bean = MASQUEBean(),
            control = MASQUEBean::congestionControl,
            legacyProfile = "AwAAADEyNy4wLjAusbsBAACBgYGBAwAAAAABgYGBgYEAAIE1MDBt8wCBgYGBgYEABQAAgQCBBAAAAGxl" +
                "Z2Fj+YGBAAAAAAAACAAAAAAAAAAA",
        )
    }

    @Test
    fun `Tailscale preserves endpoint congestion control and reads legacy profiles`() = runTest {
        checkEndpoint(
            bean = TailscaleBean(),
            control = TailscaleBean::congestionControl,
            legacyProfile = "AAAAADEyNy4wLjAusTgEAACBgYEAgQCBAIEAgQAAAAAAgQAEAAAAbGVnYWP5gYEAAAAAAAAIAAAAAAAA" +
                "AAA=",
        )
    }

    @Test
    fun `NetBird preserves endpoint congestion control and reads legacy profiles`() = runTest {
        checkEndpoint(
            bean = NetBirdBean(),
            control = NetBirdBean::congestionControl,
            legacyProfile = "AAAAADEyNy4wLjAusTgEAACBgYGBgQQAAABsZWdhY/mBgQAAAAAAAAgAAAAAAAAAAA==",
        )
    }

    @Test
    fun `IKEv2 preserves endpoint congestion control and reads legacy profiles`() = runTest {
        checkEndpoint(
            bean = IKEv2Bean(),
            control = IKEv2Bean::congestionControl,
            legacyProfile = "AAAAADEyNy4wLjAusfQBAACBgQAAAACBgYGBgYGBgYGBgYEAAAAAAAAAAAAAAAAAgQQAAABsZWdhY/mB" +
                "gQAAAAAAAAgAAAAAAAAAAA==",
        )
    }

    @Test
    fun `SSTP preserves endpoint congestion control and reads legacy profiles`() = runTest {
        checkEndpoint(
            bean = SSTPBean(),
            control = SSTPBean::congestionControl,
            legacyProfile = "AAAAADEyNy4wLjAusbsBAACBAAAAAIGBgYEAgQCBgYGBgYGBgYEAAIE1MDBt84GBAIGBgYEEAAAAbGVn" +
                "YWP5gYEAAAAAAAAIAAAAAAAAAAA=",
        )
    }

    // Captured from profiles named "legacy" before endpoint congestion control was added.
    private suspend inline fun <reified T : AbstractBean> checkEndpoint(
        bean: T,
        control: KMutableProperty1<T, String>,
        legacyProfile: String,
    ) {
        bean.deserializeFromBuffer(BinaryInput(Base64.decode(legacyProfile)))
        assertEquals("legacy", bean.name)
        assertEquals("", control.get(bean))

        if (bean is WireGuardBean) {
            bean.peers.add(WireGuardPeer(address = "vpn.example.com"))
        }
        val defaults = buildSingBoxOutbound(bean).toJsonMapKxs()
        assertFalse("congestion_control" in defaults)

        for (algorithm in listOf("bbr", "cubic", "reno")) {
            control.set(bean, algorithm)
            val restored = assertIs<T>(bean.clone())
            assertEquals(algorithm, control.get(restored))
            assertEquals("legacy", restored.name)

            val endpoint = buildSingBoxOutbound(restored).toJsonMapKxs()
            assertEquals(algorithm, endpoint["congestion_control"])
            if (bean is TailscaleBean) {
                continue
            }

            val parsed = assertIs<T>(parseOutbound(endpoint))
            assertEquals(algorithm, control.get(parsed))
            control.set(parsed, "")
            val cleared = buildSingBoxOutbound(parsed).toJsonMapKxs()
            assertFalse("congestion_control" in cleared)
        }
    }
}
