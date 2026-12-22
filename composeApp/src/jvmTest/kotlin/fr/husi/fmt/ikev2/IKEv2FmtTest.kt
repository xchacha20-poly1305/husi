package fr.husi.fmt.ikev2

import fr.husi.fmt.BeanConverters
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.isEndpoint
import fr.husi.fmt.parseOutbound
import fr.husi.fmt.parseUniversal
import fr.husi.fmt.toUniversalLink
import fr.husi.ktx.JSONMap
import fr.husi.ktx.applyDefaultValues
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IKEv2FmtTest {

    @Test
    fun `binary roundtrip preserves all fields`() {
        val original = IKEv2Bean().apply {
            name = "office-ikev2"
            serverAddress = "vpn.example.com"
            serverPort = 500
            localId = "client@example.com"
            remoteId = "vpn.example.com"
            authType = IKEv2Bean.AUTH_EAP_TLS
            preSharedKey = "psk-secret"
            username = "alice"
            password = "secret"
            certificate = "-----BEGIN CERTIFICATE-----\nCA\n-----END CERTIFICATE-----"
            clientCertificate = "-----BEGIN CERTIFICATE-----\nCLIENT\n-----END CERTIFICATE-----"
            clientKey = "-----BEGIN PRIVATE KEY-----\nKEY\n-----END PRIVATE KEY-----"
            eapTlsIdentity = "eap-alice"
            eapTlsServerName = "radius.example.com"
            eapTlsCertificate = "-----BEGIN CERTIFICATE-----\nEAP-CA\n-----END CERTIFICATE-----"
            eapTlsClientCertificate = "-----BEGIN CERTIFICATE-----\nEAP-CLIENT\n-----END CERTIFICATE-----"
            eapTlsClientKey = "-----BEGIN PRIVATE KEY-----\nEAP-KEY\n-----END PRIVATE KEY-----"
            transport = IKEv2Bean.TRANSPORT_UDP_ENCAPSULATION
            natTraversalPort = 4501
            tcpFallback = true
            tcpFallbackPort = 443
            mtu = 1380
            postQuantum = IKEv2Bean.POST_QUANTUM_PREFERRED
        }

        val restored = BeanConverters.deserialize(IKEv2Bean(), BeanConverters.serialize(original))

        assertEquals(original.name, restored.name)
        assertEquals(original.serverAddress, restored.serverAddress)
        assertEquals(original.serverPort, restored.serverPort)
        assertEquals(original.localId, restored.localId)
        assertEquals(original.remoteId, restored.remoteId)
        assertEquals(original.authType, restored.authType)
        assertEquals(original.preSharedKey, restored.preSharedKey)
        assertEquals(original.username, restored.username)
        assertEquals(original.password, restored.password)
        assertEquals(original.certificate, restored.certificate)
        assertEquals(original.clientCertificate, restored.clientCertificate)
        assertEquals(original.clientKey, restored.clientKey)
        assertEquals(original.eapTlsIdentity, restored.eapTlsIdentity)
        assertEquals(original.eapTlsServerName, restored.eapTlsServerName)
        assertEquals(original.eapTlsCertificate, restored.eapTlsCertificate)
        assertEquals(original.eapTlsClientCertificate, restored.eapTlsClientCertificate)
        assertEquals(original.eapTlsClientKey, restored.eapTlsClientKey)
        assertEquals(original.transport, restored.transport)
        assertEquals(original.natTraversalPort, restored.natTraversalPort)
        assertEquals(original.tcpFallback, restored.tcpFallback)
        assertEquals(original.tcpFallbackPort, restored.tcpFallbackPort)
        assertEquals(original.mtu, restored.mtu)
        assertEquals(original.postQuantum, restored.postQuantum)
    }

    @Test
    fun `universal link roundtrip`() {
        val original = IKEv2Bean().applyDefaultValues().apply {
            name = "home"
            serverAddress = "198.51.100.10"
            authType = IKEv2Bean.AUTH_PSK
            preSharedKey = "shared-key"
        }

        val parsed = assertIs<IKEv2Bean>(parseUniversal(original.toUniversalLink()))
        assertEquals("home", parsed.name)
        assertEquals("198.51.100.10", parsed.serverAddress)
        assertEquals(IKEv2Bean.DEFAULT_PORT, parsed.serverPort)
        assertEquals(IKEv2Bean.AUTH_PSK, parsed.authType)
        assertEquals("shared-key", parsed.preSharedKey)
    }

    @Test
    fun `buildSingBoxEndpointIKEv2Bean emits PSK and transport options`() {
        val bean = IKEv2Bean().applyDefaultValues().apply {
            serverAddress = "vpn.example.com"
            serverPort = 500
            localId = "client"
            remoteId = "server"
            authType = IKEv2Bean.AUTH_PSK
            preSharedKey = "my-psk"
            username = "ignored"
            password = "ignored"
            transport = IKEv2Bean.TRANSPORT_UDP
            natTraversalPort = 4500
            tcpFallback = true
            tcpFallbackPort = 443
            mtu = 1400
            postQuantum = IKEv2Bean.POST_QUANTUM_REQUIRED
        }

        val endpoint = buildSingBoxEndpointIKEv2Bean(bean)
        assertEquals(SingBoxConstants.TYPE_IKEV2_CLIENT, endpoint.type)
        assertEquals("vpn.example.com", endpoint.server)
        assertEquals(500, endpoint.server_port)
        assertEquals("client", endpoint.local_id)
        assertEquals("server", endpoint.remote_id)
        assertEquals("my-psk", endpoint.pre_shared_key)
        assertNull(endpoint.username)
        assertNull(endpoint.password)
        assertNull(endpoint.eap_tls)
        assertEquals("udp", endpoint.transport)
        assertEquals(4500, endpoint.nat_traversal_port)
        assertEquals(true, endpoint.tcp_fallback)
        assertEquals(443, endpoint.tcp_fallback_port)
        assertEquals(1400, endpoint.mtu)
        assertEquals("required", endpoint.post_quantum)
    }

    @Test
    fun `buildSingBoxEndpointIKEv2Bean omits NAT-T and TCP fallback when transport is tcp`() {
        val bean = IKEv2Bean().applyDefaultValues().apply {
            serverAddress = "vpn.example.com"
            authType = IKEv2Bean.AUTH_PASSWORD
            username = "alice"
            password = "secret"
            certificate = "CA-PEM"
            transport = IKEv2Bean.TRANSPORT_TCP
            natTraversalPort = 4500
            tcpFallback = true
            tcpFallbackPort = 443
        }

        val endpoint = buildSingBoxEndpointIKEv2Bean(bean)
        assertEquals("tcp", endpoint.transport)
        assertNull(endpoint.nat_traversal_port)
        assertNull(endpoint.tcp_fallback)
        assertNull(endpoint.tcp_fallback_port)
        assertEquals("alice", endpoint.username)
        assertEquals("secret", endpoint.password)
        assertEquals<List<String>?>(listOf("CA-PEM"), endpoint.certificate)
        assertTrue(isEndpoint(endpoint.type!!))
    }

    @Test
    fun `buildSingBoxEndpointIKEv2Bean emits EAP-TLS options`() {
        val bean = IKEv2Bean().applyDefaultValues().apply {
            serverAddress = "vpn.example.com"
            authType = IKEv2Bean.AUTH_EAP_TLS
            certificate = "IKE-CA"
            eapTlsIdentity = "alice@example.com"
            eapTlsServerName = "radius.example.com"
            eapTlsCertificate = "EAP-CA"
            eapTlsClientCertificate = "EAP-CERT"
            eapTlsClientKey = "EAP-KEY"
        }

        val endpoint = buildSingBoxEndpointIKEv2Bean(bean)
        assertEquals<List<String>?>(listOf("IKE-CA"), endpoint.certificate)
        val eapTls = endpoint.eap_tls
        assertTrue(eapTls != null)
        assertEquals("alice@example.com", eapTls.identity)
        assertEquals("radius.example.com", eapTls.server_name)
        assertEquals<List<String>?>(listOf("EAP-CA"), eapTls.certificate)
        assertEquals<List<String>?>(listOf("EAP-CERT"), eapTls.client_certificate)
        assertEquals<List<String>?>(listOf("EAP-KEY"), eapTls.client_key)
    }

    @Test
    fun `parseOutbound parses ikev2-client JSON and infers authType`() {
        val json: JSONMap = mutableMapOf(
            "type" to SingBoxConstants.TYPE_IKEV2_CLIENT,
            "tag" to "corp",
            "server" to "vpn.corp.example",
            "server_port" to 4500,
            "local_id" to "user@corp.example",
            "remote_id" to "vpn.corp.example",
            "transport" to "udp_encapsulation",
            "post_quantum" to "preferred",
            "mtu" to 1360,
            "certificate" to listOf("CA-PEM"),
            "client_certificate" to listOf("CLIENT-PEM"),
            "client_key" to listOf("KEY-PEM"),
        )

        val parsed = assertIs<IKEv2Bean>(parseOutbound(json))
        assertEquals("corp", parsed.name)
        assertEquals("vpn.corp.example", parsed.serverAddress)
        assertEquals(4500, parsed.serverPort)
        assertEquals("user@corp.example", parsed.localId)
        assertEquals("vpn.corp.example", parsed.remoteId)
        assertEquals(IKEv2Bean.TRANSPORT_UDP_ENCAPSULATION, parsed.transport)
        assertEquals(IKEv2Bean.POST_QUANTUM_PREFERRED, parsed.postQuantum)
        assertEquals(1360, parsed.mtu)
        assertEquals(IKEv2Bean.AUTH_CERT, parsed.authType)
        assertEquals("CA-PEM", parsed.certificate)
        assertEquals("CLIENT-PEM", parsed.clientCertificate)
        assertEquals("KEY-PEM", parsed.clientKey)
    }
}
