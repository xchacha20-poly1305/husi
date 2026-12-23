package fr.husi.fmt.masque

import fr.husi.fmt.HttpVersion
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.parseOutbound
import fr.husi.ktx.JSONMap
import fr.husi.ktx.applyDefaultValues
import fr.husi.ktx.asKxsMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MASQUEFmtTest {

    @Test
    fun `buildSingBoxEndpointMASQUEBean should default to HTTP 3 with TLS`() {
        val bean = MASQUEBean().applyDefaultValues()

        val endpoint = buildSingBoxEndpointMASQUEBean(bean)

        assertEquals(SingBoxConstants.TYPE_MASQUE_CLIENT, endpoint.type)
        assertEquals("127.0.0.1", endpoint.server)
        assertEquals(443, endpoint.server_port)
        assertEquals(HttpVersion.HTTP_3, endpoint.version)
        assertEquals(MASQUEBean.DEFAULT_MTU, endpoint.mtu)
        assertEquals(false, endpoint.disable_version_fallback)
        assertNull(endpoint.username)
        assertNull(endpoint.password)
        assertNull(endpoint.protocol)
        assertNull(endpoint.path)
        assertNull(endpoint.headers)
        assertNull(endpoint.http2_connect_mode)
        assertNull(endpoint.disable_capsule_context_id)
        assertNull(endpoint.address)
        val tls = assertNotNull(endpoint.tls)
        assertEquals(true, tls.enabled)
        assertNull(tls.server_name)
    }

    @Test
    fun `buildSingBoxEndpointMASQUEBean should apply WARP mode defaults`() {
        val bean = MASQUEBean().apply {
            serverAddress = "162.159.198.2"
            serverPort = 443
            warp = true
            localAddress = "172.16.0.2/32\n2606:4700:110::2/128"
            clientCert = "client-cert"
            clientKey = "client-key"
        }

        val endpoint = buildSingBoxEndpointMASQUEBean(bean)

        assertEquals(MASQUE_WARP_PROTOCOL, endpoint.protocol)
        assertEquals(MASQUE_WARP_PATH, endpoint.path)
        assertEquals(MASQUE_HTTP2_CONNECT_MODE_PLAIN, endpoint.http2_connect_mode)
        assertEquals(true, endpoint.disable_capsule_context_id)
        assertEquals(listOf("172.16.0.2/32", "2606:4700:110::2/128"), endpoint.address?.toList())
        assertEquals(listOf(MASQUE_WARP_CONNECT_HOST), endpoint.headers?.get("Host")?.toList())
        assertEquals(listOf(MASQUE_WARP_PROTOCOL), endpoint.headers?.get("cf-connect-proto")?.toList())
        assertEquals(listOf("false"), endpoint.headers?.get("pq-enabled")?.toList())
        assertEquals(MASQUE_WARP_SNI, endpoint.tls?.server_name)
    }

    @Test
    fun `buildSingBoxEndpointMASQUEBean should preserve explicit overrides in WARP mode`() {
        val bean = MASQUEBean().apply {
            serverAddress = "162.159.198.2"
            serverPort = 443
            warp = true
            path = "/custom"
            headers = "host:custom.example.com\nx-extra:1"
            serverName = "zt-masque.cloudflareclient.com"
        }

        val endpoint = buildSingBoxEndpointMASQUEBean(bean)

        assertEquals("/custom", endpoint.path)
        assertEquals(listOf("custom.example.com"), endpoint.headers?.get("host")?.toList())
        assertNull(endpoint.headers?.get("Host"))
        assertEquals(listOf("1"), endpoint.headers?.get("x-extra")?.toList())
        assertEquals(listOf(MASQUE_WARP_PROTOCOL), endpoint.headers?.get("cf-connect-proto")?.toList())
        assertEquals(listOf("false"), endpoint.headers?.get("pq-enabled")?.toList())
        assertEquals("zt-masque.cloudflareclient.com", endpoint.tls?.server_name)
    }

    @Test
    fun `build then parse should round trip WARP mode`() {
        val source = MASQUEBean().apply {
            name = "warp-node"
            serverAddress = "162.159.198.2"
            serverPort = 443
            warp = true
            localAddress = "172.16.0.2/32\n2606:4700:110::2/128"
            headers = "x-extra:1"
            clientCert = "client-cert"
            clientKey = "client-key"
        }

        val restored = parseMASQUEEndpoint(
            buildSingBoxEndpointMASQUEBean(source).apply { tag = source.name }.asKxsMap(),
        )

        assertTrue(restored.warp)
        assertEquals(source.localAddress, restored.localAddress)
        assertEquals("", restored.path)
        assertEquals("x-extra:1", restored.headers)
        assertEquals("", restored.serverName)
        assertTrue(restored.enableTLS)
        assertEquals(source.clientCert, restored.clientCert)
        assertEquals(source.clientKey, restored.clientKey)
    }

    @Test
    fun `parseMASQUEEndpoint should detect WARP from individual WARP fields and single address`() {
        assertTrue(parseMASQUEEndpoint(mutableMapOf("disable_capsule_context_id" to true)).warp)
        assertFalse(parseMASQUEEndpoint(mutableMapOf("disable_capsule_context_id" to false)).warp)

        val h2Warp = parseMASQUEEndpoint(
            mutableMapOf(
                "type" to SingBoxConstants.TYPE_MASQUE_CLIENT,
                "server" to "162.159.198.2",
                "server_port" to 443L,
                "http2_connect_mode" to "plain",
                "address" to "172.16.0.2/32",
                "tls" to mutableMapOf(
                    "enabled" to true,
                    "server_name" to "zt-masque.cloudflareclient.com",
                ),
            ),
        )

        assertTrue(h2Warp.warp)
        assertEquals("172.16.0.2/32", h2Warp.localAddress)
        assertEquals("zt-masque.cloudflareclient.com", h2Warp.serverName)
    }

    @Test
    fun `buildSingBoxEndpointMASQUEBean should omit TLS when disabled`() {
        val bean = MASQUEBean().apply {
            serverAddress = "plain.example.com"
            serverPort = 443
            enableTLS = false
            httpVersion = HttpVersion.HTTP_2
            username = "user"
            password = "secret"
            path = "/connect"
            headers = "x-token:abc"
            mtu = 1400
        }

        val endpoint = buildSingBoxEndpointMASQUEBean(bean)

        assertNull(endpoint.tls)
        assertEquals(HttpVersion.HTTP_2, endpoint.version)
        assertEquals("user", endpoint.username)
        assertEquals("secret", endpoint.password)
        assertEquals("/connect", endpoint.path)
        assertEquals(listOf("abc"), endpoint.headers?.get("x-token")?.toList())
        assertEquals(1400, endpoint.mtu)
    }

    @Test
    fun `parseMASQUEEndpoint should map a full masque-client endpoint`() {
        val json = fullEndpoint(version = 2L)

        val bean = assertIs<MASQUEBean>(parseOutbound(json))

        assertEquals("node-a", bean.name)
        assertEquals("edge.example.com", bean.serverAddress)
        assertEquals(8443, bean.serverPort)
        assertEquals("user", bean.username)
        assertEquals("secret", bean.password)
        assertEquals("/masque", bean.path)
        assertEquals("x-token:abc", bean.headers)
        assertEquals(HttpVersion.HTTP_2, bean.httpVersion)
        assertTrue(bean.disableVersionFallback)
        assertEquals("5m", bean.connectionRotationInterval)
        assertFalse(bean.warp)
        assertEquals("192.0.2.2/32\n2001:db8::2/128", bean.localAddress)
        assertEquals(1400, bean.mtu)
        assertTrue(bean.enableTLS)
        assertEquals("sni.example.com", bean.serverName)
        assertTrue(bean.allowInsecure)
        assertTrue(bean.disableSNI)
        assertEquals("h2,http/1.1", bean.alpn)
        assertEquals("cert-a\ncert-b", bean.certificates)
        assertEquals("client-cert", bean.clientCert)
        assertEquals("client-key-a\nclient-key-b", bean.clientKey)
        assertEquals("sha-a\nsha-b", bean.certPublicKeySha256)
        assertEquals(SingBoxConstants.FINGERPRINT_CHROME, bean.utlsFingerprint)
        assertEquals(SingBoxConstants.TLS_FRAGMENT_SEGMENT, bean.tlsFragment)
        assertEquals("200ms", bean.tlsFragmentFallbackDelay)
        assertEquals("spoof.example.com", bean.tlsSpoof)
        assertEquals("wrong-checksum", bean.tlsSpoofMethod)
        assertTrue(bean.ech)
        assertEquals("cfg-1\ncfg-2", bean.echConfig)
        assertEquals("ech.example.com", bean.echQueryServerName)
    }

    @Test
    fun `parseMASQUEEndpoint should use HTTP 3 when version is absent or zero`() {
        val absent = parseMASQUEEndpoint(
            mutableMapOf(
                "type" to SingBoxConstants.TYPE_MASQUE_CLIENT,
                "server" to "example.com",
                "server_port" to 443L,
            ),
        )
        assertEquals(HttpVersion.HTTP_3, absent.httpVersion)
        assertFalse(absent.enableTLS)

        val zero = parseMASQUEEndpoint(
            mutableMapOf(
                "type" to SingBoxConstants.TYPE_MASQUE_CLIENT,
                "server" to "example.com",
                "server_port" to 443L,
                "version" to 0L,
                "tls" to mutableMapOf("enabled" to true),
            ),
        )
        assertEquals(HttpVersion.HTTP_3, zero.httpVersion)
        assertTrue(zero.enableTLS)
    }

    @Test
    fun `parseMASQUEEndpoint should turn TLS off when enabled is not true`() {
        val bean = parseMASQUEEndpoint(
            mutableMapOf(
                "server" to "example.com",
                "server_port" to 443L,
                "tls" to mutableMapOf(
                    "enabled" to false,
                    "server_name" to "should-not-be-set",
                ),
            ),
        )

        assertFalse(bean.enableTLS)
        assertEquals("", bean.serverName)
    }

    @Test
    fun `build then parse should round trip MASQUE fields`() {
        val source = MASQUEBean().apply {
            name = "node-a"
            serverAddress = "edge.example.com"
            serverPort = 8443
            username = "user"
            password = "secret"
            path = "/masque"
            headers = "x-token:abc"
            httpVersion = HttpVersion.HTTP_2
            disableVersionFallback = true
            connectionRotationInterval = "5m"
            enableTLS = true
            localAddress = "192.0.2.2/32\n2001:db8::2/128"
            mtu = 1400
            serverName = "sni.example.com"
            allowInsecure = true
            disableSNI = true
            alpn = "h2,http/1.1"
            certificates = "cert-a\ncert-b"
            clientCert = "client-cert"
            clientKey = "client-key-a\nclient-key-b"
            certPublicKeySha256 = "sha-a\nsha-b"
            utlsFingerprint = SingBoxConstants.FINGERPRINT_CHROME
            tlsFragment = SingBoxConstants.TLS_FRAGMENT_SEGMENT
            tlsFragmentFallbackDelay = "200ms"
            tlsSpoof = "spoof.example.com"
            tlsSpoofMethod = "wrong-checksum"
            ech = true
            echConfig = "cfg-1\ncfg-2"
            echQueryServerName = "ech.example.com"
        }

        val restored = parseMASQUEEndpoint(
            buildSingBoxEndpointMASQUEBean(source).apply { tag = source.name }.asKxsMap(),
        )

        assertEquals(source.name, restored.name)
        assertEquals(source.serverAddress, restored.serverAddress)
        assertEquals(source.serverPort, restored.serverPort)
        assertEquals(source.username, restored.username)
        assertEquals(source.password, restored.password)
        assertEquals(source.path, restored.path)
        assertEquals(source.headers, restored.headers)
        assertEquals(source.httpVersion, restored.httpVersion)
        assertEquals(source.disableVersionFallback, restored.disableVersionFallback)
        assertEquals(source.connectionRotationInterval, restored.connectionRotationInterval)
        assertEquals(source.warp, restored.warp)
        assertEquals(source.enableTLS, restored.enableTLS)
        assertEquals(source.localAddress, restored.localAddress)
        assertEquals(source.mtu, restored.mtu)
        assertEquals(source.serverName, restored.serverName)
        assertEquals(source.allowInsecure, restored.allowInsecure)
        assertEquals(source.disableSNI, restored.disableSNI)
        assertEquals(source.alpn, restored.alpn)
        assertEquals(source.certificates, restored.certificates)
        assertEquals(source.clientCert, restored.clientCert)
        assertEquals(source.clientKey, restored.clientKey)
        assertEquals(source.certPublicKeySha256, restored.certPublicKeySha256)
        assertEquals(source.utlsFingerprint, restored.utlsFingerprint)
        assertEquals(source.tlsFragment, restored.tlsFragment)
        assertEquals(source.tlsFragmentFallbackDelay, restored.tlsFragmentFallbackDelay)
        assertEquals(source.tlsSpoof, restored.tlsSpoof)
        assertEquals(source.tlsSpoofMethod, restored.tlsSpoofMethod)
        assertEquals(source.ech, restored.ech)
        assertEquals(source.echConfig, restored.echConfig)
        assertEquals(source.echQueryServerName, restored.echQueryServerName)
    }

    @Test
    fun `serialize then deserialize should round trip MASQUE fields`() {
        val source = MASQUEBean().apply {
            name = "node-a"
            serverAddress = "edge.example.com"
            serverPort = 8443
            username = "user"
            password = "secret"
            path = "/masque"
            headers = "x-token:abc"
            httpVersion = HttpVersion.HTTP_2
            disableVersionFallback = true
            connectionRotationInterval = "10m"
            enableTLS = false
            localAddress = "172.16.0.2/32\n2606:4700:110::2/128"
            mtu = 1400
            serverName = "sni.example.com"
            alpn = "h2"
            certificates = "cert-a"
            certPublicKeySha256 = "sha-a"
            utlsFingerprint = SingBoxConstants.FINGERPRINT_FIREFOX
            allowInsecure = true
            disableSNI = true
            tlsFragment = SingBoxConstants.TLS_FRAGMENT_DISORDER
            tlsFragmentFallbackDelay = "200ms"
            ech = true
            echConfig = "cfg-1"
            echQueryServerName = "ech.example.com"
            clientCert = "client-cert"
            clientKey = "client-key"
            tlsSpoof = "spoof.example.com"
            tlsSpoofMethod = "wrong-checksum"
        }

        val restored = source.clone()

        assertEquals(source.name, restored.name)
        assertEquals(source.serverAddress, restored.serverAddress)
        assertEquals(source.serverPort, restored.serverPort)
        assertEquals(source.username, restored.username)
        assertEquals(source.password, restored.password)
        assertEquals(source.path, restored.path)
        assertEquals(source.headers, restored.headers)
        assertEquals(HttpVersion.HTTP_2, restored.httpVersion)
        assertTrue(restored.disableVersionFallback)
        assertEquals("10m", restored.connectionRotationInterval)
        assertFalse(restored.enableTLS)
        assertEquals(source.localAddress, restored.localAddress)
        assertFalse(restored.warp)
        assertEquals(source.mtu, restored.mtu)
        assertEquals(source.serverName, restored.serverName)
        assertEquals(source.alpn, restored.alpn)
        assertEquals(source.certificates, restored.certificates)
        assertEquals(source.certPublicKeySha256, restored.certPublicKeySha256)
        assertEquals(source.utlsFingerprint, restored.utlsFingerprint)
        assertEquals(source.allowInsecure, restored.allowInsecure)
        assertEquals(source.disableSNI, restored.disableSNI)
        assertEquals(source.tlsFragment, restored.tlsFragment)
        assertEquals(source.tlsFragmentFallbackDelay, restored.tlsFragmentFallbackDelay)
        assertEquals(source.ech, restored.ech)
        assertEquals(source.echConfig, restored.echConfig)
        assertEquals(source.echQueryServerName, restored.echQueryServerName)
        assertEquals(source.clientCert, restored.clientCert)
        assertEquals(source.clientKey, restored.clientKey)
        assertEquals(source.tlsSpoof, restored.tlsSpoof)
        assertEquals(source.tlsSpoofMethod, restored.tlsSpoofMethod)
    }

    @Test
    fun `serialize then deserialize should round trip WARP mode with TLS`() {
        val source = MASQUEBean().apply {
            enableTLS = true
            warp = true
            localAddress = "172.16.0.2/32"
        }

        val restored = source.clone()

        assertTrue(restored.enableTLS)
        assertTrue(restored.warp)
        assertEquals("172.16.0.2/32", restored.localAddress)
    }

    @Test
    fun `initializeDefaultValues should disable warp when TLS is disabled`() {
        val bean = MASQUEBean().apply {
            enableTLS = false
            warp = true
        }.applyDefaultValues()

        assertFalse(bean.warp)
    }

    @Test
    fun `buildSingBoxEndpointMASQUEBean should omit connection_rotation_interval for HTTP 1`() {
        val bean = MASQUEBean().apply {
            serverAddress = "edge.example.com"
            serverPort = 443
            httpVersion = HttpVersion.HTTP_1
            connectionRotationInterval = "5m"
        }

        val endpoint = buildSingBoxEndpointMASQUEBean(bean)

        assertNull(endpoint.connection_rotation_interval)
    }

    @Test
    fun `applyFeatureSettings should copy connectionRotationInterval`() {
        val source = MASQUEBean().apply {
            connectionRotationInterval = "15m"
        }
        val target = MASQUEBean()

        source.applyFeatureSettings(target)

        assertEquals("15m", target.connectionRotationInterval)
    }

    private fun fullEndpoint(version: Long): JSONMap = mutableMapOf(
        "type" to SingBoxConstants.TYPE_MASQUE_CLIENT,
        "tag" to "node-a",
        "server" to "edge.example.com",
        "server_port" to 8443L,
        "username" to "user",
        "password" to "secret",
        "path" to "/masque",
        "headers" to mutableMapOf<String, Any?>("X-Token" to listOf("abc")),
        "version" to version,
        "disable_version_fallback" to true,
        "connection_rotation_interval" to "5m",
        "address" to listOf("192.0.2.2/32", "2001:db8::2/128"),
        "mtu" to 1400L,
        "tls" to mutableMapOf(
            "enabled" to true,
            "server_name" to "sni.example.com",
            "insecure" to true,
            "disable_sni" to true,
            "alpn" to listOf("h2", "http/1.1"),
            "certificate" to listOf("cert-a", "cert-b"),
            "client_certificate" to "client-cert",
            "client_key" to listOf("client-key-a", "client-key-b"),
            "certificate_public_key_sha256" to listOf("sha-a", "sha-b"),
            "utls" to mutableMapOf(
                "enabled" to true,
                "fingerprint" to SingBoxConstants.FINGERPRINT_CHROME,
            ),
            "fragment" to SingBoxConstants.TLS_FRAGMENT_SEGMENT,
            "fragment_fallback_delay" to "200ms",
            "spoof" to "spoof.example.com",
            "spoof_method" to "wrong-checksum",
            "ech" to mutableMapOf(
                "enabled" to true,
                "config" to listOf("cfg-1", "cfg-2"),
                "query_server_name" to "ech.example.com",
            ),
        ),
    )
}
