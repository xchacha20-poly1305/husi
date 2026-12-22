package fr.husi.fmt.wireguard

import fr.husi.fmt.BeanConverters
import fr.husi.io.BinaryOutput
import fr.husi.ktx.JSONMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class WireGuardFmtTest {

    @Test
    fun `genReserved should encode three-element comma list as base64`() {
        assertEquals("AAEC", genReserved("0,1,2"))
    }

    @Test
    fun `genReserved should handle bracketed whitespace list`() {
        assertEquals("AAEC", genReserved("[0, 1, 2]"))
    }

    @Test
    fun `genReserved should pass through non-list string unchanged`() {
        assertEquals("AAEC", genReserved("AAEC"))
    }

    @Test
    fun `genReserved should pass through base64 string with single element`() {
        val base64 = "abc"
        assertEquals(base64, genReserved(base64))
    }

    @Test
    fun `buildSingBoxEndpointWireGuardBean should map all fields`() = runTest {
        val bean = WireGuardBean().apply {
            privateKey = "priv-key-base64"
            localAddress = "10.0.0.2/32\nfc00::2/128"
            mtu = 1420
            peers = mutableListOf(
                WireGuardPeer(
                    address = "vpn.example.com",
                    port = 51820,
                    publicKey = "pub-key-base64",
                    preSharedKey = "psk-base64",
                    persistentKeepaliveInterval = 25,
                    reserved = "AAEC",
                    tag = "  primary  ",
                ),
            )
        }

        val endpoint = buildSingBoxEndpointWireGuardBean(bean)

        assertEquals("wireguard", endpoint.type)
        assertEquals("priv-key-base64", endpoint.private_key)
        assertEquals(1420, endpoint.mtu)
        assertEquals(listOf("10.0.0.2/32", "fc00::2/128"), endpoint.address?.toList())

        val peer = assertNotNull(endpoint.peers?.singleOrNull())
        assertEquals("primary", peer.tag)
        assertEquals("vpn.example.com", peer.address)
        assertEquals(51820, peer.port)
        assertEquals("pub-key-base64", peer.public_key)
        assertEquals("psk-base64", peer.pre_shared_key)
        assertNull(peer.allowed_ips)
        assertEquals(25, peer.persistent_keepalive_interval)
        assertEquals("AAEC", peer.reserved)
    }

    @Test
    fun `buildSingBoxEndpointWireGuardBean should map multiple peers`() = runTest {
        val bean = WireGuardBean().apply {
            privateKey = "priv-key"
            localAddress = "10.0.0.2/32"
            mtu = 1400
            peers = mutableListOf(
                WireGuardPeer(
                    address = "vpn1.example.com",
                    port = 51820,
                    publicKey = "pub-1",
                    preSharedKey = "psk-1",
                    persistentKeepaliveInterval = 15,
                    reserved = "0,1,2",
                    tag = "jp",
                ),
                WireGuardPeer(
                    address = "vpn2.example.com",
                    port = 51821,
                    publicKey = "pub-2",
                ),
            )
        }

        val endpoint = buildSingBoxEndpointWireGuardBean(bean)
        val peers = assertNotNull(endpoint.peers)
        assertEquals(2, peers.size)

        assertEquals("jp", peers[0].tag)
        assertEquals("vpn1.example.com", peers[0].address)
        assertEquals(51820, peers[0].port)
        assertEquals("pub-1", peers[0].public_key)
        assertEquals("psk-1", peers[0].pre_shared_key)
        assertNull(peers[0].allowed_ips)
        assertEquals(15, peers[0].persistent_keepalive_interval)
        assertEquals("AAEC", peers[0].reserved)

        assertNull(peers[1].tag)
        assertEquals("vpn2.example.com", peers[1].address)
        assertEquals(51821, peers[1].port)
        assertEquals("pub-2", peers[1].public_key)
        assertNull(peers[1].pre_shared_key)
        assertNull(peers[1].allowed_ips)
        assertNull(peers[1].persistent_keepalive_interval)
        assertNull(peers[1].reserved)
    }

    @Test
    fun `buildSingBoxEndpointWireGuardBean should omit listen_port when zero`() = runTest {
        val bean = WireGuardBean().apply {
            privateKey = "priv-key"
            localAddress = "10.0.0.2/32"
            listenPort = 0
            peers = mutableListOf(
                WireGuardPeer(
                    address = "example.com",
                    port = 51820,
                ),
            )
        }

        val endpoint = buildSingBoxEndpointWireGuardBean(bean)

        assertNull(endpoint.listen_port)
    }

    @Test
    fun `parseWireGuardEndpoint should map tag address and multiple peers`() {
        val json: JSONMap = mutableMapOf(
            "tag" to "wg-node",
            "mtu" to 1420L,
            "address" to listOf("10.0.0.2/32", "fc00::2/128"),
            "listen_port" to 12345L,
            "private_key" to "priv-key-base64",
            "peers" to listOf(
                mutableMapOf(
                    "tag" to "peer-1",
                    "address" to "vpn1.example.com",
                    "port" to 51820L,
                    "public_key" to "pub-key-1",
                    "pre_shared_key" to "psk-1",
                    "persistent_keepalive_interval" to 25L,
                    "reserved" to "AAEC",
                ),
                mutableMapOf(
                    "address" to "vpn2.example.com",
                    "port" to 51821L,
                    "public_key" to "pub-key-2",
                    "reserved" to listOf(0L, 1L, 2L),
                ),
            ),
        )

        val bean = assertNotNull(parseWireGuardEndpoint(json))

        assertEquals("wg-node", bean.name)
        assertEquals(1420, bean.mtu)
        assertEquals("10.0.0.2/32\nfc00::2/128", bean.localAddress)
        assertEquals(12345, bean.listenPort)
        assertEquals("priv-key-base64", bean.privateKey)
        assertEquals(2, bean.peers.size)

        assertEquals("peer-1", bean.peers[0].tag)
        assertEquals("vpn1.example.com", bean.peers[0].address)
        assertEquals(51820, bean.peers[0].port)
        assertEquals("pub-key-1", bean.peers[0].publicKey)
        assertEquals("psk-1", bean.peers[0].preSharedKey)
        assertEquals(25, bean.peers[0].persistentKeepaliveInterval)
        assertEquals("AAEC", bean.peers[0].reserved)

        assertEquals("", bean.peers[1].tag)

        assertEquals("vpn2.example.com", bean.peers[1].address)
        assertEquals(51821, bean.peers[1].port)
        assertEquals("pub-key-2", bean.peers[1].publicKey)
        assertEquals("0,1,2", bean.peers[1].reserved)
    }

    @Test
    fun `parseWireGuardEndpoint should return null when peers is missing`() {
        val json: JSONMap = mutableMapOf(
            "tag" to "wg-node",
            "private_key" to "key",
        )

        assertNull(parseWireGuardEndpoint(json))
    }

    @Test
    fun `parseWireGuardConfig should merge multiple peers into one bean`() {
        val conf = """
            [Interface]
            PrivateKey = priv-key
            Address = 10.0.0.2/32, fc00::2/128
            MTU = 1380
            ListenPort = 51822

            [Peer]
            PublicKey = pub-1
            PresharedKey = psk-1
            Endpoint = vpn1.example.com:51820
            PersistentKeepalive = 25

            [Peer]
            PublicKey = pub-2
            Endpoint = [2001:db8::1]:51821
        """.trimIndent()

        val bean = parseWireGuardConfig(conf)

        assertEquals("priv-key", bean.privateKey)
        assertEquals("10.0.0.2/32\nfc00::2/128", bean.localAddress)
        assertEquals(1380, bean.mtu)
        assertEquals(51822, bean.listenPort)
        assertEquals(2, bean.peers.size)

        assertEquals("vpn1.example.com", bean.peers[0].address)
        assertEquals(51820, bean.peers[0].port)
        assertEquals("pub-1", bean.peers[0].publicKey)
        assertEquals("psk-1", bean.peers[0].preSharedKey)
        assertEquals(25, bean.peers[0].persistentKeepaliveInterval)

        assertEquals("2001:db8::1", bean.peers[1].address)
        assertEquals(51821, bean.peers[1].port)
        assertEquals("pub-2", bean.peers[1].publicKey)
        assertEquals("", bean.peers[1].preSharedKey)
        assertEquals(0, bean.peers[1].persistentKeepaliveInterval)
    }

    @Test
    fun `binary serialize and deserialize should round trip multiple peers`() {
        val original = WireGuardBean().apply {
            name = "multi-wg"
            localAddress = "10.0.0.2/32"
            privateKey = "priv"
            mtu = 1400
            listenPort = 1234
            peers = mutableListOf(
                WireGuardPeer(
                    address = "a.example.com",
                    port = 51820,
                    publicKey = "pub-a",
                    preSharedKey = "psk-a",
                    reserved = "AAEC",
                    persistentKeepaliveInterval = 20,
                    tag = "tokyo",
                ),
                WireGuardPeer(
                    address = "b.example.com",
                    port = 51821,
                    publicKey = "pub-b",
                    tag = "osaka",
                ),
            )
        }

        val bytes = BeanConverters.serialize(original)
        val restored = BeanConverters.deserialize(WireGuardBean(), bytes)

        assertEquals(original.name, restored.name)
        assertEquals(original.localAddress, restored.localAddress)
        assertEquals(original.privateKey, restored.privateKey)
        assertEquals(original.mtu, restored.mtu)
        assertEquals(original.listenPort, restored.listenPort)
        assertEquals(original.peers, restored.peers)
    }

    @Test
    fun `deserialize should read version 3 peers with empty tags`() {
        val output = BinaryOutput()
        output.writeInt(3)
        output.writeString("127.0.0.1")
        output.writeInt(51820)
        output.writeString("10.0.0.5/32")
        output.writeString("v3-priv")
        output.writeInt(1420)
        output.writeInt(0)
        output.writeInt(2)
        output.writeString("a.example.com")
        output.writeInt(51820)
        output.writeString("pub-a")
        output.writeString("psk-a")
        output.writeString("AAEC")
        output.writeInt(25)
        output.writeString("b.example.com")
        output.writeInt(51821)
        output.writeString("pub-b")
        output.writeString("")
        output.writeString("")
        output.writeInt(0)
        // AbstractBean extra metadata
        output.writeInt(4)
        output.writeString("v3-wg")
        output.writeString("")
        output.writeString("")
        output.writeBoolean(false)
        output.writeBoolean(false)
        output.writeInt(0)
        output.writeInt(8)
        output.writeBoolean(false)
        output.writeInt(0)

        val restored = BeanConverters.deserialize(WireGuardBean(), output.toByteArray())

        assertEquals("v3-wg", restored.name)
        assertEquals(2, restored.peers.size)
        assertEquals("", restored.peers[0].tag)
        assertEquals("a.example.com", restored.peers[0].address)
        assertEquals("", restored.peers[1].tag)
        assertEquals("b.example.com", restored.peers[1].address)
    }

    @Test
    fun `deserialize should migrate legacy version 2 bean into single peer`() {
        val output = BinaryOutput()
        output.writeInt(2)
        output.writeString("legacy.example.com")
        output.writeInt(51825)
        output.writeString("10.0.0.5/32")
        output.writeString("legacy-priv")
        output.writeString("legacy-pub")
        output.writeString("legacy-psk")
        output.writeInt(1390)
        output.writeString("1,2,3")
        output.writeInt(11111)
        output.writeInt(30)
        // AbstractBean extra metadata
        output.writeInt(4)
        output.writeString("legacy-wg")
        output.writeString("")
        output.writeString("")
        output.writeBoolean(false)
        output.writeBoolean(false)
        output.writeInt(0)
        output.writeInt(8)
        output.writeBoolean(false)
        output.writeInt(0)

        val restored = BeanConverters.deserialize(WireGuardBean(), output.toByteArray())

        assertEquals("legacy-wg", restored.name)
        assertEquals("10.0.0.5/32", restored.localAddress)
        assertEquals("legacy-priv", restored.privateKey)
        assertEquals(1390, restored.mtu)
        assertEquals(11111, restored.listenPort)
        val peer = assertNotNull(restored.peers.singleOrNull())
        assertEquals("legacy.example.com", peer.address)
        assertEquals(51825, peer.port)
        assertEquals("legacy-pub", peer.publicKey)
        assertEquals("legacy-psk", peer.preSharedKey)
        assertEquals("1,2,3", peer.reserved)
        assertEquals(30, peer.persistentKeepaliveInterval)
    }

    @Test
    fun `displayAddress and canICMPing reflect peer count`() {
        val empty = WireGuardBean()
        assertEquals("", empty.displayAddress())
        assertFalse(empty.canICMPing)

        val single = WireGuardBean().apply {
            peers = mutableListOf(WireGuardPeer(address = "vpn.example.com", port = 51820))
        }
        assertEquals("vpn.example.com:51820", single.displayAddress())
        assertTrue(single.canICMPing)

        val multiple = WireGuardBean().apply {
            peers = mutableListOf(
                WireGuardPeer(address = "vpn1.example.com", port = 51820),
                WireGuardPeer(address = "vpn2.example.com", port = 51821),
            )
        }
        assertEquals("2 peers", multiple.displayAddress())
        assertFalse(multiple.canICMPing)
    }
}
