package fr.husi.fmt.anytls

import fr.husi.fmt.FmtTestConstant
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.ktx.JSONMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class AnyTLSFmtTest {

    @Test
    fun `parseAnyTLS should parse host default port and query flags`() {
        val bean = parseAnyTLS(FmtTestConstant.ANYTLS_URL)

        assertEquals("example.com", bean.serverAddress)
        assertEquals(443, bean.serverPort)
        assertEquals("secret", bean.password)
        assertEquals("edge.example.com", bean.serverName)
        assertTrue(bean.allowInsecure)
    }

    @Test
    fun `toUri should preserve serializable fields through parseAnyTLS`() {
        val source = AnyTLSBean().apply {
            serverAddress = "gateway.example.com"
            serverPort = 8443
            password = "pwd"
            serverName = "sni.example.com"
            allowInsecure = true
        }

        val parsed = parseAnyTLS(source.toUri())

        assertEquals(source.serverAddress, parsed.serverAddress)
        assertEquals(source.serverPort, parsed.serverPort)
        assertEquals(source.password, parsed.password)
        assertEquals(source.serverName, parsed.serverName)
        assertEquals(source.allowInsecure, parsed.allowInsecure)
    }

    @Test
    fun `buildSingBoxOutboundAnyTLSBean should map all supported AnyTLS and TLS fields`() = runTest {
        val bean = AnyTLSBean().apply {
            serverAddress = "edge.example.com"
            serverPort = 10443
            password = "secret"
            idleSessionCheckInterval = "10s"
            idleSessionTimeout = "40s"
            minIdleSession = 3

            serverName = "sni.example.com"
            allowInsecure = true
            disableSNI = true
            alpn = "h2,http/1.1"
            certificates = "cert-a\ncert-b"
            clientCert = "client-cert"
            clientKey = "client-key-a\nclient-key-b"
            certificateSha256 = "pin-a\npin-b"
            certPublicKeySha256 = "sha-a\nsha-b"
            utlsFingerprint = SingBoxConstants.FINGERPRINT_CHROME
            tlsFragment = SingBoxConstants.TLS_FRAGMENT_SEGMENT
            tlsFragmentFallbackDelay = "200ms"
            ech = true
            echConfig = "cfg-1\ncfg-2"
            echQueryServerName = "ech.example.com"
            tlsSpoof = "spoof.example.com"
            tlsSpoofMethod = "wrong-checksum"
        }

        val outbound = buildSingBoxOutboundAnyTLSBean(bean)

        assertEquals(SingBoxConstants.TYPE_ANYTLS, outbound.type)
        assertEquals("edge.example.com", outbound.server)
        assertEquals(10443, outbound.server_port)
        assertEquals("secret", outbound.password)
        assertEquals("10s", outbound.idle_session_check_interval)
        assertEquals("40s", outbound.idle_session_timeout)
        assertEquals(3, outbound.min_idle_session)

        val tls = assertNotNull(outbound.tls)
        assertEquals(true, tls.enabled)
        assertEquals("sni.example.com", tls.server_name)
        assertEquals(true, tls.insecure)
        assertEquals(true, tls.disable_sni)
        assertEquals(listOf("h2", "http/1.1"), tls.alpn?.toList())
        assertEquals(listOf("cert-a", "cert-b"), tls.certificate?.toList())
        assertEquals(listOf("client-cert"), tls.client_certificate?.toList())
        assertEquals(listOf("client-key-a", "client-key-b"), tls.client_key?.toList())
        assertEquals(listOf("pin-a", "pin-b"), tls.certificate_sha256?.toList())
        assertEquals(listOf("sha-a", "sha-b"), tls.certificate_public_key_sha256?.toList())
        assertEquals(bean.certificateSha256, bean.clone().certificateSha256)

        val utls = assertNotNull(tls.utls)
        assertEquals(true, utls.enabled)
        assertEquals(SingBoxConstants.FINGERPRINT_CHROME, utls.fingerprint)

        assertEquals(SingBoxConstants.TLS_FRAGMENT_SEGMENT, tls.fragment?.method)
        assertEquals("200ms", tls.fragment_fallback_delay)
        assertEquals("spoof.example.com", tls.spoof)
        assertEquals("wrong-checksum", tls.spoof_method)

        val ech = assertNotNull(tls.ech)
        assertEquals(true, ech.enabled)
        assertEquals(listOf("cfg-1", "cfg-2"), ech.config?.toList())
        assertEquals("ech.example.com", ech.query_server_name)
    }

    @Test
    fun `buildSingBoxOutboundAnyTLSBean should omit nullable fields for zero and blank values`() = runTest {
        val bean = AnyTLSBean().apply {
            serverAddress = "simple.example.com"
            serverPort = 443
            password = ""
            idleSessionCheckInterval = ""
            idleSessionTimeout = ""
            minIdleSession = 0
            serverName = ""
            alpn = ""
            certificates = ""
            clientCert = ""
            clientKey = ""
            certificateSha256 = ""
            certPublicKeySha256 = ""
            utlsFingerprint = ""
            tlsFragment = ""
            tlsFragmentFallbackDelay = ""
            ech = false
            echConfig = ""
            echQueryServerName = ""
            tlsSpoof = ""
            tlsSpoofMethod = ""
        }

        val outbound = buildSingBoxOutboundAnyTLSBean(bean)

        assertEquals("", outbound.password)
        assertNull(outbound.idle_session_check_interval)
        assertNull(outbound.idle_session_timeout)
        assertNull(outbound.min_idle_session)

        val tls = assertNotNull(outbound.tls)
        assertNull(tls.server_name)
        assertNotEquals(tls.insecure, true)
        assertNotEquals(tls.disable_sni, true)
        assertNull(tls.alpn)
        assertNull(tls.certificate)
        assertNull(tls.client_certificate)
        assertNull(tls.client_key)
        assertNull(tls.certificate_sha256)
        assertNull(tls.certificate_public_key_sha256)
        assertNull(tls.utls)
        assertNull(tls.fragment)
        assertNull(tls.fragment_fallback_delay)
        assertNull(tls.spoof)
        assertNull(tls.spoof_method)
        assertNull(tls.ech)
    }

    @Test
    fun `parseAnyTLSOutbound should map base outbound and nested tls fields`() {
        val json: JSONMap = mutableMapOf(
            "tag" to "node-a",
            "server" to "host.example.com",
            "server_port" to 9443L,
            "password" to "secret-pwd",
            "idle_session_check_interval" to "6s",
            "idle_session_timeout" to "12s",
            "min_idle_session" to "2",
            "tls" to mutableMapOf(
                "server_name" to "sni.example.com",
                "insecure" to true,
                "disable_sni" to true,
                "alpn" to listOf("h2", "http/1.1"),
                "certificate" to listOf("ca-1", "ca-2"),
                "client_certificate" to "cc-1",
                "client_key" to listOf("ck-1", "ck-2"),
                "certificate_sha256" to listOf("pin-1", "pin-2"),
                "certificate_public_key_sha256" to "sha-1",
                "utls" to mutableMapOf(
                    "enabled" to true,
                    "fingerprint" to SingBoxConstants.FINGERPRINT_FIREFOX,
                ),
                "fragment" to SingBoxConstants.TLS_FRAGMENT_DISORDER,
                "fragment_fallback_delay" to "350ms",
                "ech" to mutableMapOf(
                    "enabled" to true,
                    "config" to listOf("ech-a", "ech-b"),
                    "query_server_name" to "ech-query.example.com",
                ),
            ),
        )

        val bean = parseAnyTLSOutbound(json)

        assertEquals("node-a", bean.name)
        assertEquals("host.example.com", bean.serverAddress)
        assertEquals(9443, bean.serverPort)
        assertEquals("secret-pwd", bean.password)
        assertEquals("6s", bean.idleSessionCheckInterval)
        assertEquals("12s", bean.idleSessionTimeout)
        assertEquals(2, bean.minIdleSession)

        assertEquals("sni.example.com", bean.serverName)
        assertTrue(bean.allowInsecure)
        assertTrue(bean.disableSNI)
        assertEquals("h2,http/1.1", bean.alpn)
        assertEquals("ca-1\nca-2", bean.certificates)
        assertEquals("cc-1", bean.clientCert)
        assertEquals("ck-1\nck-2", bean.clientKey)
        assertEquals("pin-1\npin-2", bean.certificateSha256)
        assertEquals("sha-1", bean.certPublicKeySha256)
        assertEquals(SingBoxConstants.FINGERPRINT_FIREFOX, bean.utlsFingerprint)
        assertEquals(SingBoxConstants.TLS_FRAGMENT_DISORDER, bean.tlsFragment)
        assertEquals("350ms", bean.tlsFragmentFallbackDelay)
        assertTrue(bean.ech)
        assertEquals("ech-a\nech-b", bean.echConfig)
        assertEquals("ech-query.example.com", bean.echQueryServerName)
    }

    @Test
    fun `parseAnyTLSOutbound should migrate legacy boolean fragment fields`() {
        val segmentBean = parseAnyTLSOutbound(
            mutableMapOf(
                "server" to "host.example.com",
                "server_port" to 443L,
                "tls" to mutableMapOf(
                    "fragment" to true,
                    "fragment_fallback_delay" to "350ms",
                ),
            ),
        )
        assertEquals(SingBoxConstants.TLS_FRAGMENT_SEGMENT, segmentBean.tlsFragment)
        assertEquals("350ms", segmentBean.tlsFragmentFallbackDelay)

        val recordBean = parseAnyTLSOutbound(
            mutableMapOf(
                "server" to "host.example.com",
                "server_port" to 443L,
                "tls" to mutableMapOf(
                    "record_fragment" to true,
                ),
            ),
        )
        assertEquals(SingBoxConstants.TLS_FRAGMENT_RECORD, recordBean.tlsFragment)
    }

    @Test
    fun `buildSingBoxOutboundAnyTLSBean should omit fallback delay for disorder`() {
        val bean = AnyTLSBean().apply {
            serverAddress = "edge.example.com"
            serverPort = 443
            tlsFragment = SingBoxConstants.TLS_FRAGMENT_DISORDER
            tlsFragmentFallbackDelay = "200ms"
        }

        val outbound = buildSingBoxOutboundAnyTLSBean(bean)
        val tls = assertNotNull(outbound.tls)
        assertEquals(SingBoxConstants.TLS_FRAGMENT_DISORDER, tls.fragment?.method)
        assertNull(tls.fragment_fallback_delay)
    }
}
