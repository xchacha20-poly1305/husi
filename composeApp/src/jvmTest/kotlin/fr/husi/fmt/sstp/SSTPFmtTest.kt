package fr.husi.fmt.sstp

import fr.husi.fmt.BeanConverters
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.ValidateResult
import fr.husi.fmt.isEndpoint
import fr.husi.fmt.parseOutbound
import fr.husi.fmt.parseUniversal
import fr.husi.fmt.toUniversalLink
import fr.husi.ktx.JSONMap
import fr.husi.ktx.applyDefaultValues
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SSTPFmtTest {

    @Test
    fun `binary roundtrip preserves all fields`() {
        val original = SSTPBean().apply {
            name = "office-sstp"
            serverAddress = "sstp.example.com"
            serverPort = 8443
            host = "vpn.example.com"
            mtu = 1400
            authMethods = "peap,mschapv2"
            username = "alice"
            password = "secret"
            identity = "alice@example.com"
            mppe = true
            eapTlsServerName = "radius.example.com"
            eapTlsInsecure = true
            eapTlsCertificate = "-----BEGIN CERTIFICATE-----\nEAP-CA\n-----END CERTIFICATE-----"
            eapTlsClientCertificate = "-----BEGIN CERTIFICATE-----\nEAP-CLIENT\n-----END CERTIFICATE-----"
            eapTlsClientKey = "-----BEGIN PRIVATE KEY-----\nEAP-KEY\n-----END PRIVATE KEY-----"
            serverName = "sni.example.com"
            alpn = "http/1.1"
            certificates = "-----BEGIN CERTIFICATE-----\nCA\n-----END CERTIFICATE-----"
            certificateSha256 = "cert-sha256"
            certPublicKeySha256 = "pubkey-sha256"
            utlsFingerprint = SingBoxConstants.FINGERPRINT_CHROME
            allowInsecure = true
            disableSNI = true
            tlsFragment = SingBoxConstants.TLS_FRAGMENT_SEGMENT
            tlsFragmentFallbackDelay = "250ms"
            tlsSpoof = "spoof.example.com"
            tlsSpoofMethod = SingBoxConstants.TLS_SPOOF_WRONG_CHECKSUM
            ech = true
            echConfig = "ech-cfg-1"
            echQueryServerName = "ech.example.com"
            clientCert = "-----BEGIN CERTIFICATE-----\nMTLS-CERT\n-----END CERTIFICATE-----"
            clientKey = "-----BEGIN PRIVATE KEY-----\nMTLS-KEY\n-----END PRIVATE KEY-----"
        }

        val restored = BeanConverters.deserialize(SSTPBean(), BeanConverters.serialize(original))

        assertEquals(original.name, restored.name)
        assertEquals(original.serverAddress, restored.serverAddress)
        assertEquals(original.serverPort, restored.serverPort)
        assertEquals(original.host, restored.host)
        assertEquals(original.mtu, restored.mtu)
        assertEquals(original.authMethods, restored.authMethods)
        assertEquals(original.username, restored.username)
        assertEquals(original.password, restored.password)
        assertEquals(original.identity, restored.identity)
        assertEquals(original.mppe, restored.mppe)
        assertEquals(original.eapTlsServerName, restored.eapTlsServerName)
        assertEquals(original.eapTlsInsecure, restored.eapTlsInsecure)
        assertEquals(original.eapTlsCertificate, restored.eapTlsCertificate)
        assertEquals(original.eapTlsClientCertificate, restored.eapTlsClientCertificate)
        assertEquals(original.eapTlsClientKey, restored.eapTlsClientKey)
        assertEquals(original.serverName, restored.serverName)
        assertEquals(original.alpn, restored.alpn)
        assertEquals(original.certificates, restored.certificates)
        assertEquals(original.certificateSha256, restored.certificateSha256)
        assertEquals(original.certPublicKeySha256, restored.certPublicKeySha256)
        assertEquals(original.utlsFingerprint, restored.utlsFingerprint)
        assertEquals(original.allowInsecure, restored.allowInsecure)
        assertEquals(original.disableSNI, restored.disableSNI)
        assertEquals(original.tlsFragment, restored.tlsFragment)
        assertEquals(original.tlsFragmentFallbackDelay, restored.tlsFragmentFallbackDelay)
        assertEquals(original.tlsSpoof, restored.tlsSpoof)
        assertEquals(original.tlsSpoofMethod, restored.tlsSpoofMethod)
        assertEquals(original.ech, restored.ech)
        assertEquals(original.echConfig, restored.echConfig)
        assertEquals(original.echQueryServerName, restored.echQueryServerName)
        assertEquals(original.clientCert, restored.clientCert)
        assertEquals(original.clientKey, restored.clientKey)
    }

    @Test
    fun `universal link roundtrip`() {
        val original = SSTPBean().applyDefaultValues().apply {
            name = "corp-sstp"
            serverAddress = "198.51.100.20"
            host = "vpn.corp.example"
            authMethods = "mschapv2"
            username = "bob"
            password = "pw"
            mppe = true
        }

        val parsed = assertIs<SSTPBean>(parseUniversal(original.toUniversalLink()))
        assertEquals("corp-sstp", parsed.name)
        assertEquals("198.51.100.20", parsed.serverAddress)
        assertEquals(SSTPBean.DEFAULT_PORT, parsed.serverPort)
        assertEquals("vpn.corp.example", parsed.host)
        assertEquals("mschapv2", parsed.authMethods)
        assertEquals("bob", parsed.username)
        assertEquals("pw", parsed.password)
        assertTrue(parsed.mppe)
    }

    @Test
    fun `buildSingBoxEndpointSSTPBean emits full TLS and omits empty eap_tls by default`() {
        val bean = SSTPBean().applyDefaultValues().apply {
            serverAddress = "sstp.example.com"
            host = "edge.example.com"
            mtu = 1380
            username = "alice"
            password = "secret"
            identity = "alice-eap"
            mppe = true
            serverName = "sni.example.com"
            allowInsecure = true
            disableSNI = true
            alpn = "http/1.1,h2"
            certificates = "ca-1\nca-2"
            certificateSha256 = "sha-1\nsha-2"
            certPublicKeySha256 = "pk-1"
            utlsFingerprint = SingBoxConstants.FINGERPRINT_FIREFOX
            tlsFragment = SingBoxConstants.TLS_FRAGMENT_SEGMENT
            tlsFragmentFallbackDelay = "300ms"
            tlsSpoof = "spoof.example.com"
            tlsSpoofMethod = SingBoxConstants.TLS_SPOOF_WRONG_CHECKSUM
            ech = true
            echConfig = "ech-1\nech-2"
            echQueryServerName = "ech.example.com"
            clientCert = "client-cert"
            clientKey = "client-key"
        }

        val endpoint = buildSingBoxEndpointSSTPBean(bean)
        assertEquals(SingBoxConstants.TYPE_SSTP_CLIENT, endpoint.type)
        assertTrue(isEndpoint(endpoint.type!!))
        assertEquals("sstp.example.com", endpoint.server)
        assertEquals(443, endpoint.server_port)
        assertEquals("edge.example.com", endpoint.host)
        assertEquals(1380, endpoint.mtu)
        assertNull(endpoint.auth_methods)
        assertEquals(true, endpoint.mppe)
        assertEquals("alice", endpoint.username)
        assertEquals("secret", endpoint.password)
        assertEquals("alice-eap", endpoint.identity)
        assertNull(endpoint.eap_tls)

        val tls = assertNotNull(endpoint.tls)
        assertEquals(true, tls.enabled)
        assertEquals("sni.example.com", tls.server_name)
        assertEquals(true, tls.insecure)
        assertEquals(true, tls.disable_sni)
        assertEquals(listOf("http/1.1", "h2"), tls.alpn?.toList())
        assertEquals(listOf("ca-1", "ca-2"), tls.certificate?.toList())
        assertEquals(listOf("sha-1", "sha-2"), tls.certificate_sha256?.toList())
        assertEquals(listOf("pk-1"), tls.certificate_public_key_sha256?.toList())
        assertEquals(SingBoxConstants.FINGERPRINT_FIREFOX, tls.utls?.fingerprint)
        assertEquals(SingBoxConstants.TLS_FRAGMENT_SEGMENT, tls.fragment?.method)
        assertEquals("300ms", tls.fragment_fallback_delay)
        assertEquals("spoof.example.com", tls.spoof)
        assertEquals(SingBoxConstants.TLS_SPOOF_WRONG_CHECKSUM, tls.spoof_method)
        assertEquals(true, tls.ech?.enabled)
        assertEquals(listOf("ech-1", "ech-2"), tls.ech?.config?.toList())
        assertEquals("ech.example.com", tls.ech?.query_server_name)
        assertEquals(listOf("client-cert"), tls.client_certificate?.toList())
        assertEquals(listOf("client-key"), tls.client_key?.toList())
    }

    @Test
    fun `buildSingBoxEndpointSSTPBean respects auth_methods combinations`() {
        val eapTlsOnly = SSTPBean().applyDefaultValues().apply {
            serverAddress = "sstp.example.com"
            authMethods = "eap-tls"
            username = "ignored"
            password = "ignored"
            identity = "alice@example.com"
            eapTlsServerName = "radius.example.com"
            eapTlsInsecure = true
            eapTlsCertificate = "EAP-CA"
            eapTlsClientCertificate = "EAP-CERT"
            eapTlsClientKey = "EAP-KEY"
        }

        val eapTlsEndpoint = buildSingBoxEndpointSSTPBean(eapTlsOnly)
        assertEquals(listOf("eap-tls"), eapTlsEndpoint.auth_methods?.toList())
        assertNull(eapTlsEndpoint.username)
        assertNull(eapTlsEndpoint.password)
        assertEquals("alice@example.com", eapTlsEndpoint.identity)
        val eapTls = assertNotNull(eapTlsEndpoint.eap_tls)
        assertEquals("radius.example.com", eapTls.server_name)
        assertEquals(true, eapTls.insecure)
        assertEquals(listOf("EAP-CA"), eapTls.certificate?.toList())
        assertEquals(listOf("EAP-CERT"), eapTls.client_certificate?.toList())
        assertEquals(listOf("EAP-KEY"), eapTls.client_key?.toList())

        val mschapv2Only = SSTPBean().applyDefaultValues().apply {
            serverAddress = "sstp.example.com"
            authMethods = "mschapv2"
            username = "bob"
            password = "pw"
            identity = "ignored"
        }
        val mschapEndpoint = buildSingBoxEndpointSSTPBean(mschapv2Only)
        assertEquals(listOf("mschapv2"), mschapEndpoint.auth_methods?.toList())
        assertEquals("bob", mschapEndpoint.username)
        assertEquals("pw", mschapEndpoint.password)
        assertNull(mschapEndpoint.identity)
        assertNull(mschapEndpoint.eap_tls)

        val peap = SSTPBean().applyDefaultValues().apply {
            serverAddress = "sstp.example.com"
            authMethods = "peap"
            username = "carol"
            password = "pw"
            identity = "carol@example.com"
            eapTlsServerName = "peap.example.com"
        }
        val peapEndpoint = buildSingBoxEndpointSSTPBean(peap)
        assertEquals(listOf("peap"), peapEndpoint.auth_methods?.toList())
        assertEquals("carol", peapEndpoint.username)
        assertEquals("pw", peapEndpoint.password)
        assertEquals("carol@example.com", peapEndpoint.identity)
        assertEquals("peap.example.com", assertNotNull(peapEndpoint.eap_tls).server_name)
    }

    @Test
    fun `parseOutbound parses sstp-client JSON`() {
        val json: JSONMap = mutableMapOf(
            "type" to SingBoxConstants.TYPE_SSTP_CLIENT,
            "tag" to "office",
            "server" to "sstp.corp.example",
            "server_port" to 8443L,
            "host" to "vpn.corp.example",
            "mtu" to 1360L,
            "auth_methods" to listOf("peap", "mschapv2"),
            "mppe" to true,
            "username" to "alice",
            "password" to "secret",
            "identity" to "alice@corp.example",
            "eap_tls" to mutableMapOf(
                "server_name" to "radius.corp.example",
                "insecure" to true,
                "certificate" to listOf("EAP-CA"),
                "client_certificate" to listOf("EAP-CLIENT"),
                "client_key" to listOf("EAP-KEY"),
            ),
            "tls" to mutableMapOf(
                "enabled" to true,
                "server_name" to "sstp.corp.example",
                "insecure" to false,
                "disable_sni" to true,
                "alpn" to listOf("http/1.1"),
                "certificate" to listOf("CA-PEM"),
                "certificate_sha256" to listOf("pin-1"),
                "certificate_public_key_sha256" to listOf("pk-1"),
                "utls" to mutableMapOf(
                    "enabled" to true,
                    "fingerprint" to SingBoxConstants.FINGERPRINT_CHROME,
                ),
                "fragment" to SingBoxConstants.TLS_FRAGMENT_SEGMENT,
                "fragment_fallback_delay" to "400ms",
                "spoof" to "spoof.corp.example",
                "spoof_method" to SingBoxConstants.TLS_SPOOF_WRONG_SEQUENCE,
                "ech" to mutableMapOf(
                    "enabled" to true,
                    "config" to listOf("ech-cfg"),
                    "query_server_name" to "ech.corp.example",
                ),
                "client_certificate" to listOf("MTLS-CERT"),
                "client_key" to listOf("MTLS-KEY"),
            ),
        )

        val parsed = assertIs<SSTPBean>(parseOutbound(json))
        assertEquals("office", parsed.name)
        assertEquals("sstp.corp.example", parsed.serverAddress)
        assertEquals(8443, parsed.serverPort)
        assertEquals("vpn.corp.example", parsed.host)
        assertEquals(1360, parsed.mtu)
        assertEquals("peap,mschapv2", parsed.authMethods)
        assertTrue(parsed.mppe)
        assertEquals("alice", parsed.username)
        assertEquals("secret", parsed.password)
        assertEquals("alice@corp.example", parsed.identity)
        assertEquals("radius.corp.example", parsed.eapTlsServerName)
        assertTrue(parsed.eapTlsInsecure)
        assertEquals("EAP-CA", parsed.eapTlsCertificate)
        assertEquals("EAP-CLIENT", parsed.eapTlsClientCertificate)
        assertEquals("EAP-KEY", parsed.eapTlsClientKey)
        assertEquals("sstp.corp.example", parsed.serverName)
        assertFalse(parsed.allowInsecure)
        assertTrue(parsed.disableSNI)
        assertEquals("http/1.1", parsed.alpn)
        assertEquals("CA-PEM", parsed.certificates)
        assertEquals("pin-1", parsed.certificateSha256)
        assertEquals("pk-1", parsed.certPublicKeySha256)
        assertEquals(SingBoxConstants.FINGERPRINT_CHROME, parsed.utlsFingerprint)
        assertEquals(SingBoxConstants.TLS_FRAGMENT_SEGMENT, parsed.tlsFragment)
        assertEquals("400ms", parsed.tlsFragmentFallbackDelay)
        assertEquals("spoof.corp.example", parsed.tlsSpoof)
        assertEquals(SingBoxConstants.TLS_SPOOF_WRONG_SEQUENCE, parsed.tlsSpoofMethod)
        assertTrue(parsed.ech)
        assertEquals("ech-cfg", parsed.echConfig)
        assertEquals("ech.corp.example", parsed.echQueryServerName)
        assertEquals("MTLS-CERT", parsed.clientCert)
        assertEquals("MTLS-KEY", parsed.clientKey)
    }

    @Test
    fun `isInsecure checks outer TLS and EAP-TLS insecure flags`() {
        val secure = SSTPBean().applyDefaultValues().apply {
            serverAddress = "sstp.example.com"
        }
        assertEquals(ValidateResult.Secure.Continue, secure.isInsecure())

        val outerInsecure = SSTPBean().applyDefaultValues().apply {
            serverAddress = "sstp.example.com"
            allowInsecure = true
        }
        assertIs<ValidateResult.Insecure>(outerInsecure.isInsecure())

        val eapTlsInsecure = SSTPBean().applyDefaultValues().apply {
            serverAddress = "sstp.example.com"
            authMethods = "eap-tls"
            this.eapTlsInsecure = true
        }
        assertIs<ValidateResult.Insecure>(eapTlsInsecure.isInsecure())

        val loopback = SSTPBean().applyDefaultValues().apply {
            serverAddress = "127.0.0.1"
            allowInsecure = true
        }
        assertEquals(ValidateResult.Secure.Stop, loopback.isInsecure())
    }
}
