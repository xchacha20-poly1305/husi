package fr.husi.fmt.trusttunnel

import fr.husi.fmt.singbox.SingBoxConstants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

class TrustTunnelFmtTest {

    // No URL test. Because already tested in sing-trusttunnel

    @Test
    fun `buildSingBoxOutboundTrustTunnelBean should map all TLS and connection fields`() = runTest {
        val bean = TrustTunnelBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            username = "user"
            password = "pass"
            healthCheck = true
            quic = true
            quicCongestionControl = "bbr"
            serverName = "sni.example.com"
            allowInsecure = true
            alpn = "h2,http/1.1"
            certificates = "cert-a\ncert-b"
            certificateSha256 = "pin-a\npin-b"
            certPublicKeySha256 = "sha-a\nsha-b"
            clientCert = "client-cert"
            clientKey = "client-key"
            utlsFingerprint = SingBoxConstants.FINGERPRINT_CHROME
            tlsFragment = SingBoxConstants.TLS_FRAGMENT_SEGMENT
            tlsFragmentFallbackDelay = "200ms"
            ech = true
            echConfig = "cfg-1\ncfg-2"
            echQueryServerName = "ech.example.com"
        }

        val outbound = buildSingBoxOutboundTrustTunnelBean(bean)

        assertEquals(SingBoxConstants.TYPE_TRUST_TUNNEL, outbound.type)
        assertEquals("example.com", outbound.server)
        assertEquals(443, outbound.server_port)
        assertEquals("user", outbound.username)
        assertEquals("pass", outbound.password)
        assertEquals(true, outbound.health_check)
        assertEquals(true, outbound.quic)
        assertEquals("bbr", outbound.quic_congestion_control)

        val tls = assertNotNull(outbound.tls)
        assertEquals(true, tls.enabled)
        assertEquals("sni.example.com", tls.server_name)
        assertEquals(true, tls.insecure)
        assertEquals(listOf("h2", "http/1.1"), tls.alpn?.toList())
        assertEquals(listOf("cert-a", "cert-b"), tls.certificate?.toList())
        assertEquals(listOf("pin-a", "pin-b"), tls.certificate_sha256?.toList())
        assertEquals(listOf("sha-a", "sha-b"), tls.certificate_public_key_sha256?.toList())
        assertEquals("pin-a\npin-b", bean.clone().certificateSha256)
        assertEquals(listOf("client-cert"), tls.client_certificate?.toList())
        assertEquals(listOf("client-key"), tls.client_key?.toList())

        val utls = assertNotNull(tls.utls)
        assertEquals(SingBoxConstants.FINGERPRINT_CHROME, utls.fingerprint)

        assertNull(tls.fragment)
        assertNull(tls.fragment_fallback_delay)

        val echOpts = assertNotNull(tls.ech)
        assertEquals(true, echOpts.enabled)
        assertEquals(listOf("cfg-1", "cfg-2"), echOpts.config?.toList())
        assertEquals("ech.example.com", echOpts.query_server_name)
    }

    @Test
    fun `buildSingBoxOutboundTrustTunnelBean should omit optional fields for default values`() = runTest {
        val bean = TrustTunnelBean().apply {
            serverAddress = "example.com"
            serverPort = 443
        }

        val outbound = buildSingBoxOutboundTrustTunnelBean(bean)

        val tls = assertNotNull(outbound.tls)
        assertNull(tls.server_name)
        assertNull(tls.alpn)
        assertNull(tls.certificate)
        assertNull(tls.certificate_sha256)
        assertNull(tls.certificate_public_key_sha256)
        assertNull(tls.utls)
        assertNull(tls.ech)
        assertNull(tls.fragment_fallback_delay)
    }

    @Test
    fun `buildSingBoxOutboundTrustTunnelBean should set fragment and fallback delay for segment when quic is disabled`() = runTest {
        val bean = TrustTunnelBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            quic = false
            tlsFragment = SingBoxConstants.TLS_FRAGMENT_SEGMENT
            tlsFragmentFallbackDelay = "200ms"
        }

        val outbound = buildSingBoxOutboundTrustTunnelBean(bean)

        val tls = assertNotNull(outbound.tls)
        assertEquals(SingBoxConstants.TLS_FRAGMENT_SEGMENT, tls.fragment?.method)
        assertEquals("200ms", tls.fragment_fallback_delay)
    }

    @Test
    fun `buildSingBoxOutboundTrustTunnelBean should omit fallback delay for non-segment fragment`() = runTest {
        val bean = TrustTunnelBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            quic = false
            tlsFragment = SingBoxConstants.TLS_FRAGMENT_RECORD
            tlsFragmentFallbackDelay = "200ms"
        }

        val outbound = buildSingBoxOutboundTrustTunnelBean(bean)

        val tls = assertNotNull(outbound.tls)
        assertEquals(SingBoxConstants.TLS_FRAGMENT_RECORD, tls.fragment?.method)
        assertNull(tls.fragment_fallback_delay)
    }

    @Test
    fun `buildSingBoxOutboundTrustTunnelBean should map TLS spoof fields when quic is disabled`() = runTest {
        val bean = TrustTunnelBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            quic = false
            tlsSpoof = "spoof.example.com"
            tlsSpoofMethod = "wrong-checksum"
        }

        val outbound = buildSingBoxOutboundTrustTunnelBean(bean)

        val tls = assertNotNull(outbound.tls)
        assertEquals("spoof.example.com", tls.spoof)
        assertEquals("wrong-checksum", tls.spoof_method)
    }

    @Test
    fun `buildSingBoxOutboundTrustTunnelBean should suppress TLS spoof fields when quic is enabled`() = runTest {
        val bean = TrustTunnelBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            quic = true
            tlsSpoof = "spoof.example.com"
            tlsSpoofMethod = "wrong-checksum"
        }

        val outbound = buildSingBoxOutboundTrustTunnelBean(bean)

        val tls = assertNotNull(outbound.tls)
        assertNull(tls.spoof)
        assertNull(tls.spoof_method)
    }
}
