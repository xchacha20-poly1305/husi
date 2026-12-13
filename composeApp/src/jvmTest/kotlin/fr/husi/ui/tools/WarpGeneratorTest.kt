package fr.husi.ui.tools

import fr.husi.fmt.HttpVersion
import fr.husi.fmt.masque.MASQUEBean
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.ktx.b64Decode
import fr.husi.ktx.b64EncodeOneLine
import fr.husi.net.HttpRequestOptions
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WarpGeneratorTest {

    private class FakeWarpApi(
        var onRegister: (url: String, payload: WarpRegistrationRequest, jwt: String?) -> Response<WarpAccountResponse> =
            { _, _, _ -> error("Unexpected register") },
        var onGetDevice: (url: String, authorization: String) -> Response<WarpAccountResponse> =
            { _, _ -> error("Unexpected getDevice") },
        var onUpdateDevice: (url: String, authorization: String, payload: WarpDeviceUpdateRequest) -> Response<WarpAccountResponse> =
            { _, _, _ -> error("Unexpected updateDevice") },
        var onBindLicense: (url: String, authorization: String, payload: WarpLicenseRequest) -> Response<Unit> =
            { _, _, _ -> error("Unexpected bindLicense") },
        var onDeleteDevice: (url: String, authorization: String) -> Response<Unit> =
            { _, _ -> error("Unexpected deleteDevice") },
    ) : WarpApi {
        val methods = mutableListOf<String>()
        var lastRegisterJwt: String? = null
        var lastUpdateAuthorization: String? = null

        override suspend fun register(
            url: String,
            payload: WarpRegistrationRequest,
            userAgent: String,
            clientVersion: String,
            jwt: String?,
            options: HttpRequestOptions,
        ): Response<WarpAccountResponse> {
            methods.add("POST")
            lastRegisterJwt = jwt
            return onRegister(url, payload, jwt)
        }

        override suspend fun getDevice(
            url: String,
            authorization: String,
            userAgent: String,
            clientVersion: String,
            options: HttpRequestOptions,
        ): Response<WarpAccountResponse> {
            methods.add("GET")
            return onGetDevice(url, authorization)
        }

        override suspend fun updateDevice(
            url: String,
            authorization: String,
            payload: WarpDeviceUpdateRequest,
            userAgent: String,
            clientVersion: String,
            options: HttpRequestOptions,
        ): Response<WarpAccountResponse> {
            methods.add("PATCH")
            lastUpdateAuthorization = authorization
            return onUpdateDevice(url, authorization, payload)
        }

        override suspend fun bindLicense(
            url: String,
            authorization: String,
            payload: WarpLicenseRequest,
            userAgent: String,
            clientVersion: String,
            options: HttpRequestOptions,
        ): Response<Unit> {
            methods.add("PUT")
            return onBindLicense(url, authorization, payload)
        }

        override suspend fun deleteDevice(
            url: String,
            authorization: String,
            userAgent: String,
            clientVersion: String,
            options: HttpRequestOptions,
        ): Response<Unit> {
            methods.add("DELETE")
            return onDeleteDevice(url, authorization)
        }
    }

    @Test
    fun `generateMasqueKeyPair produces verifiable self-signed X509 certificate`() {
        val keyPair = WarpCrypto.generateMasqueKeyPair()

        assertTrue(keyPair.privateKeyPem.startsWith("-----BEGIN PRIVATE KEY-----"))
        assertTrue(keyPair.clientCertPem.startsWith("-----BEGIN CERTIFICATE-----"))

        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(keyPair.clientCertPem.byteInputStream()) as X509Certificate
        certificate.verify(certificate.publicKey)
        assertEquals(keyPair.publicKeyBase64, certificate.publicKey.encoded.b64EncodeOneLine())
    }

    @Test
    fun `peerPublicKeySha256Base64 matches raw base64 and PEM formats`() {
        val keyPair = WarpCrypto.generateMasqueKeyPair()
        val pem = "-----BEGIN PUBLIC KEY-----\n${keyPair.publicKeyBase64}\n-----END PUBLIC KEY-----"

        val fromRaw = WarpCrypto.peerPublicKeySha256Base64(keyPair.publicKeyBase64)
        val fromPem = WarpCrypto.peerPublicKeySha256Base64(pem)

        assertEquals(fromRaw, fromPem)
        assertEquals(32, fromRaw.b64Decode().size)
    }

    @Test
    fun `generate MASQUE with IPv6 registers, enrolls secp256r1, and builds MASQUEBean`() = runTest {
        val peerKeyPair = WarpCrypto.generateMasqueKeyPair()
        val api = FakeWarpApi(
            onRegister = { _, _, _ ->
                Response.success(
                    WarpAccountResponse(
                        id = "dev-123",
                        token = "tok-abc",
                        account = WarpAccountInfo(accountType = "free", warpPlus = false),
                    ),
                )
            },
            onUpdateDevice = { _, _, _ ->
                Response.success(
                    WarpAccountResponse(
                        id = "dev-123",
                        account = WarpAccountInfo(accountType = "free", warpPlus = false),
                        config = WarpDeviceConfig(
                            peers = listOf(
                                WarpPeerConfig(
                                    publicKey = peerKeyPair.publicKeyBase64,
                                    endpoint = WarpPeerEndpoint(
                                        v4 = "162.159.198.1:443",
                                        v6 = "[2606:4700:d0::a29f:c601]:443",
                                    ),
                                ),
                            ),
                            iface = WarpInterfaceConfig(
                                addresses = WarpInterfaceAddresses(
                                    v4 = "172.16.0.2",
                                    v6 = "2606:4700:110::2",
                                ),
                            ),
                        ),
                    ),
                )
            },
        )

        val generator = WarpGenerator(
            api = api,
            apiBase = "https://warp.test/v0",
            requestOptions = { HttpRequestOptions.DEFAULT },
        )
        val result = generator.generate(
            WarpGenerateParams(
                protocol = WarpProtocol.MASQUE,
                useIpv6 = true,
            ),
        )

        assertEquals(listOf("POST", "PATCH"), api.methods)
        assertEquals("Bearer tok-abc", api.lastUpdateAuthorization)
        assertEquals("dev-123", result.deviceId)
        assertEquals(WarpAccountType.Free, result.accountType)

        val bean = assertIs<MASQUEBean>(result.bean)
        assertTrue(bean.warp)
        assertTrue(bean.enableTLS)
        assertEquals(HttpVersion.HTTP_3, bean.httpVersion)
        assertEquals("2606:4700:d0:0:0:0:a29f:c601", bean.serverAddress)
        assertEquals(443, bean.serverPort)
        assertEquals("", bean.serverName)
        assertEquals("172.16.0.2/32\n2606:4700:110:0:0:0:0:2/128", bean.localAddress)
        assertEquals(WarpCrypto.peerPublicKeySha256Base64(peerKeyPair.publicKeyBase64), bean.certPublicKeySha256)
        assertTrue(bean.clientCert.startsWith("-----BEGIN CERTIFICATE-----"))
        assertTrue(bean.clientKey.startsWith("-----BEGIN PRIVATE KEY-----"))
        assertEquals("162.159.198.2:443", result.fallbackTipEndpoint)
    }

    @Test
    fun `generate MASQUE with Zero Trust JWT sets team SNI and ZeroTrust account type`() = runTest {
        val peerKeyPair = WarpCrypto.generateMasqueKeyPair()
        val api = FakeWarpApi(
            onRegister = { _, _, _ ->
                Response.success(
                    WarpAccountResponse(
                        id = "zt-1",
                        token = "zt-tok",
                        account = WarpAccountInfo(accountType = "team"),
                    ),
                )
            },
            onUpdateDevice = { _, _, _ ->
                Response.success(
                    WarpAccountResponse(
                        id = "zt-1",
                        account = WarpAccountInfo(accountType = "team"),
                        config = WarpDeviceConfig(
                            peers = listOf(
                                WarpPeerConfig(
                                    publicKey = peerKeyPair.publicKeyBase64,
                                    endpoint = WarpPeerEndpoint(
                                        v4 = "162.159.197.1:443",
                                        v6 = "[2606:4700:d0::a29f:c501]:443",
                                    ),
                                ),
                            ),
                            iface = WarpInterfaceConfig(
                                addresses = WarpInterfaceAddresses(v4 = "172.16.0.2"),
                            ),
                        ),
                    ),
                )
            },
        )

        val generator = WarpGenerator(
            api = api,
            apiBase = "https://warp.test/v0",
            requestOptions = { HttpRequestOptions.DEFAULT },
        )
        val result = generator.generate(
            WarpGenerateParams(
                protocol = WarpProtocol.MASQUE,
                useIpv6 = false,
                jwt = "my-team-jwt",
            ),
        )

        assertEquals("my-team-jwt", api.lastRegisterJwt)
        assertEquals(WarpAccountType.ZeroTrust, result.accountType)
        val bean = assertIs<MASQUEBean>(result.bean)
        assertEquals("zt-masque.cloudflareclient.com", bean.serverName)
        assertEquals("162.159.197.1", bean.serverAddress)
        assertEquals("162.159.197.2:443", result.fallbackTipEndpoint)
    }

    @Test
    fun `generate WireGuard with license binds account, refreshes config, and builds WireGuardBean`() = runTest {
        val peerWg = WarpCrypto.generateWireGuardKeyPair()
        val deviceConfig = WarpDeviceConfig(
            clientId = "AQID",
            peers = listOf(
                WarpPeerConfig(
                    publicKey = peerWg.publicKey,
                    endpoint = WarpPeerEndpoint(
                        v4 = "162.159.192.1:2408",
                        v6 = "[2606:4700:d0::a29f:c001]:2408",
                        host = "engage.cloudflareclient.com:2408",
                    ),
                ),
            ),
            iface = WarpInterfaceConfig(
                addresses = WarpInterfaceAddresses(
                    v4 = "172.16.0.2",
                    v6 = "2606:4700:110::2",
                ),
            ),
        )
        val api = FakeWarpApi(
            onRegister = { _, _, _ ->
                Response.success(
                    WarpAccountResponse(
                        id = "wg-1",
                        token = "wg-tok",
                        account = WarpAccountInfo(accountType = "free", warpPlus = false),
                        config = deviceConfig,
                    ),
                )
            },
            onBindLicense = { _, _, _ -> Response.success(Unit) },
            onGetDevice = { _, _ ->
                Response.success(
                    WarpAccountResponse(
                        id = "wg-1",
                        account = WarpAccountInfo(accountType = "unlimited", warpPlus = true),
                        config = deviceConfig,
                    ),
                )
            },
        )

        val generator = WarpGenerator(
            api = api,
            apiBase = "https://warp.test/v0",
            requestOptions = { HttpRequestOptions.DEFAULT },
        )
        val result = generator.generate(
            WarpGenerateParams(
                protocol = WarpProtocol.WireGuard,
                useIpv6 = true,
                license = "license-key-123",
            ),
        )

        assertEquals(listOf("POST", "PUT", "GET"), api.methods)
        assertEquals(WarpAccountType.WarpPlus, result.accountType)
        val bean = assertIs<WireGuardBean>(result.bean)
        assertEquals("2606:4700:d0:0:0:0:a29f:c001", bean.serverAddress)
        assertEquals(2408, bean.serverPort)
        assertEquals(peerWg.publicKey, bean.publicKey)
        assertEquals("AQID", bean.reserved)
        assertEquals(MASQUEBean.DEFAULT_MTU, bean.mtu)
        assertEquals(3, result.alternateEndpoints.size)
    }

    @Test
    fun `generate cleans up cloud device on failure after registration`() = runTest {
        val api = FakeWarpApi(
            onRegister = { _, _, _ ->
                Response.success(WarpAccountResponse(id = "temp-dev", token = "temp-tok"))
            },
            onUpdateDevice = { _, _, _ ->
                Response.error(500, """{"errors":[{"code":1001}]}""".toResponseBody("application/json".toMediaType()))
            },
            onDeleteDevice = { _, _ -> Response.success(204, Unit) },
        )

        val generator = WarpGenerator(
            api = api,
            apiBase = "https://warp.test/v0",
            requestOptions = { HttpRequestOptions.DEFAULT },
        )
        val error = assertFailsWith<Exception> {
            generator.generate(
                WarpGenerateParams(
                    protocol = WarpProtocol.MASQUE,
                    useIpv6 = true,
                ),
            )
        }
        assertNotNull(error.message)
        assertEquals(listOf("POST", "PATCH", "DELETE"), api.methods)
    }

    @Test
    fun `generate rejects simultaneous license and JWT before any HTTP request`() = runTest {
        val api = FakeWarpApi()
        val generator = WarpGenerator(
            api = api,
            apiBase = "https://warp.test/v0",
            requestOptions = { HttpRequestOptions.DEFAULT },
        )

        assertFailsWith<IllegalArgumentException> {
            generator.generate(
                WarpGenerateParams(
                    protocol = WarpProtocol.MASQUE,
                    useIpv6 = true,
                    license = "lic",
                    jwt = "jwt",
                ),
            )
        }
        assertTrue(api.methods.isEmpty())
    }
}
