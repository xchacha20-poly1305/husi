package fr.husi.ui.tools

import fr.husi.fmt.AbstractBean
import fr.husi.fmt.HttpVersion
import fr.husi.fmt.masque.MASQUEBean
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.ktx.Logs
import fr.husi.ktx.applyDefaultValues
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.joinAddress
import fr.husi.net.HttpRequestOptions
import fr.husi.net.HttpStatus
import fr.husi.net.localHttpProxy
import fr.husi.net.requireOkBody
import fr.husi.net.statusError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.koin.core.context.GlobalContext
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Tag
import retrofit2.http.Url
import java.io.IOException
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

const val WARP_TOS_URL = "https://www.cloudflare.com/application/terms/"

internal enum class WarpProtocol {
    MASQUE,
    WireGuard,
}

internal enum class WarpAccountType {
    Free,
    WarpPlus,
    ZeroTrust,
    Unknown,
}

internal data class WarpAlternateEndpoint(
    val label: String,
    val address: String,
    val source: String = "",
)

internal data class WarpGenerateParams(
    val protocol: WarpProtocol,
    val useIpv6: Boolean,
    val license: String = "",
    val jwt: String = "",
)

internal data class WarpGeneratedConfig(
    val protocol: WarpProtocol,
    val bean: AbstractBean,
    val deviceId: String,
    val accountType: WarpAccountType,
    val selectedEndpoint: String,
    val alternateEndpoints: List<WarpAlternateEndpoint>,
    val fallbackTipEndpoint: String? = null,
)

@Serializable
internal data class WarpRegistrationRequest(
    val key: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    @SerialName("install_id")
    val installId: String = "",
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    @SerialName("fcm_token")
    val fcmToken: String = "",
    val tos: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val model: String = WARP_DEFAULT_MODEL,
    @SerialName("serial_number")
    val serialNumber: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    @SerialName("os_version")
    val osVersion: String = "",
    @SerialName("key_type")
    val keyType: String,
    @SerialName("tunnel_type")
    val tunnelType: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val locale: String = WARP_DEFAULT_LOCALE,
) {
    companion object {
        const val WARP_DEFAULT_MODEL = "PC"
        const val WARP_DEFAULT_LOCALE = "en_US"
    }
}

@Serializable
internal data class WarpDeviceUpdateRequest(
    val key: String,
    @SerialName("key_type") val keyType: String,
    @SerialName("tunnel_type") val tunnelType: String,
)

@Serializable
internal data class WarpLicenseRequest(
    val license: String,
)

@Serializable
internal data class WarpAccountInfo(
    @SerialName("account_type") val accountType: String = "",
    @SerialName("warp_plus") val warpPlus: Boolean = false,
    val license: String = "",
)

@Serializable
internal data class WarpPeerEndpoint(
    val v4: String = "",
    val v6: String = "",
    val host: String = "",
)

@Serializable
internal data class WarpPeerConfig(
    @SerialName("public_key") val publicKey: String = "",
    val endpoint: WarpPeerEndpoint = WarpPeerEndpoint(),
)

@Serializable
internal data class WarpInterfaceAddresses(
    val v4: String = "",
    val v6: String = "",
)

@Serializable
internal data class WarpInterfaceConfig(
    val addresses: WarpInterfaceAddresses = WarpInterfaceAddresses(),
)

@Serializable
internal data class WarpDeviceConfig(
    @SerialName("client_id") val clientId: String = "",
    val peers: List<WarpPeerConfig> = emptyList(),
    @SerialName("interface") val iface: WarpInterfaceConfig = WarpInterfaceConfig(),
)

@Serializable
internal data class WarpAccountResponse(
    val id: String = "",
    val token: String = "",
    val key: String = "",
    @SerialName("tunnel_type") val tunnelType: String = "",
    val account: WarpAccountInfo? = null,
    val config: WarpDeviceConfig = WarpDeviceConfig(),
)

internal interface WarpApi {

    private companion object {
        const val WARP_API_USER_AGENT = "WARP for Android"
        const val WARP_API_CLIENT_VERSION = "a-6.35-4471"
    }

    @POST
    suspend fun register(
        @Url url: String,
        @Body payload: WarpRegistrationRequest,
        @Header("User-Agent") userAgent: String = WARP_API_USER_AGENT,
        @Header("CF-Client-Version") clientVersion: String = WARP_API_CLIENT_VERSION,
        @Header("CF-Access-Jwt-Assertion") jwt: String? = null,
        @Tag options: HttpRequestOptions = HttpRequestOptions.DEFAULT,
    ): Response<WarpAccountResponse>

    @GET
    suspend fun getDevice(
        @Url url: String,
        @Header("Authorization") authorization: String,
        @Header("User-Agent") userAgent: String = WARP_API_USER_AGENT,
        @Header("CF-Client-Version") clientVersion: String = WARP_API_CLIENT_VERSION,
        @Tag options: HttpRequestOptions = HttpRequestOptions.DEFAULT,
    ): Response<WarpAccountResponse>

    @PATCH
    suspend fun updateDevice(
        @Url url: String,
        @Header("Authorization") authorization: String,
        @Body payload: WarpDeviceUpdateRequest,
        @Header("User-Agent") userAgent: String = WARP_API_USER_AGENT,
        @Header("CF-Client-Version") clientVersion: String = WARP_API_CLIENT_VERSION,
        @Tag options: HttpRequestOptions = HttpRequestOptions.DEFAULT,
    ): Response<WarpAccountResponse>

    @PUT
    suspend fun bindLicense(
        @Url url: String,
        @Header("Authorization") authorization: String,
        @Body payload: WarpLicenseRequest,
        @Header("User-Agent") userAgent: String = WARP_API_USER_AGENT,
        @Header("CF-Client-Version") clientVersion: String = WARP_API_CLIENT_VERSION,
        @Tag options: HttpRequestOptions = HttpRequestOptions.DEFAULT,
    ): Response<Unit>

    @DELETE
    suspend fun deleteDevice(
        @Url url: String,
        @Header("Authorization") authorization: String,
        @Header("User-Agent") userAgent: String = WARP_API_USER_AGENT,
        @Header("CF-Client-Version") clientVersion: String = WARP_API_CLIENT_VERSION,
        @Tag options: HttpRequestOptions = HttpRequestOptions.DEFAULT,
    ): Response<Unit>
}

internal fun resolveWarpApi(): WarpApi = GlobalContext.get().get()

internal class WarpGenerator(
    private val api: WarpApi = resolveWarpApi(),
    apiBase: String = WARP_API_BASE_URL,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val requestOptions: suspend () -> HttpRequestOptions = {
        HttpRequestOptions(proxy = localHttpProxy())
    },
) {

    private companion object {
        const val WARP_API_BASE_URL = "https://api.cloudflareclient.com/v0a4471"

        const val WARP_ZERO_TRUST_SNI = "zt-masque.cloudflareclient.com"

        const val WARP_TUNNEL_WIREGUARD = "wireguard"
        const val WARP_TUNNEL_MASQUE = "masque"
        const val WARP_KEY_TYPE_CURVE25519 = "curve25519"
        const val WARP_KEY_TYPE_SECP256R1 = "secp256r1"

        const val WARP_DEFAULT_ENDPOINT_H2_V4 = "162.159.198.2"
        const val WARP_DEFAULT_ENDPOINT_ZT_H2_V4 = "162.159.197.2"

        const val WARP_MASQUE_DEFAULT_PORT = 443
        const val WARP_WIREGUARD_DEFAULT_PORT = 2408
    }

    private val normalizedApiBase = apiBase.trimEnd('/')

    suspend fun generate(params: WarpGenerateParams): WarpGeneratedConfig {
        val license = params.license.trim()
        val jwt = params.jwt.trim()
        require(license.isEmpty() || jwt.isEmpty()) {
            "WARP+ license and Zero Trust JWT cannot be used together"
        }

        val options = requestOptions()
        val wireGuardKeys = WarpCrypto.generateWireGuardKeyPair()
        val registrationPayload = WarpRegistrationRequest(
            key = wireGuardKeys.publicKey,
            tos = Instant.fromEpochMilliseconds(nowMillis()).toString(),
            serialNumber = WarpCrypto.generateSerialHex(),
            keyType = WARP_KEY_TYPE_CURVE25519,
            tunnelType = WARP_TUNNEL_WIREGUARD,
        )

        val regResp = api.register(
            url = "$normalizedApiBase/reg",
            payload = registrationPayload,
            jwt = jwt.blankAsNull(),
            options = options,
        ).requireOkBody()

        val deviceId = validateDeviceId(regResp.id)
        val authorization = "Bearer ${validateBearerToken(regResp.token)}"

        var shouldCleanup = true
        try {
            verifyRemoteKey(wireGuardKeys.publicKey, regResp)
            val isZeroTrust = jwt.isNotEmpty() || isZeroTrustResponse(regResp)
            if (license.isNotEmpty() && isZeroTrust) {
                throw IllegalArgumentException("WARP+ license cannot be used with a Zero Trust account")
            }

            if (license.isNotEmpty()) {
                val bindResp = api.bindLicense(
                    url = "$normalizedApiBase/reg/$deviceId/account",
                    authorization = authorization,
                    payload = WarpLicenseRequest(license = license),
                    options = options,
                )
                if (bindResp.code() != HttpStatus.OK && bindResp.code() != HttpStatus.NO_CONTENT) {
                    throw bindResp.statusError()
                }
            }

            val result = when (params.protocol) {
                WarpProtocol.MASQUE -> enrollAndBuildMasque(
                    deviceId = deviceId,
                    authorization = authorization,
                    license = license,
                    useIpv6 = params.useIpv6,
                    initialZeroTrust = isZeroTrust,
                    options = options,
                )

                WarpProtocol.WireGuard -> finalizeAndBuildWireGuard(
                    deviceId = deviceId,
                    authorization = authorization,
                    wireGuardKeys = wireGuardKeys,
                    regResp = regResp,
                    license = license,
                    useIpv6 = params.useIpv6,
                    initialZeroTrust = isZeroTrust,
                    options = options,
                )
            }
            shouldCleanup = false
            return result
        } finally {
            if (shouldCleanup) {
                cleanupDeviceBestEffort(deviceId, authorization, options)
            }
        }
    }

    private suspend fun enrollAndBuildMasque(
        deviceId: String,
        authorization: String,
        license: String,
        useIpv6: Boolean,
        initialZeroTrust: Boolean,
        options: HttpRequestOptions,
    ): WarpGeneratedConfig {
        val masqueKeys = WarpCrypto.generateMasqueKeyPair(nowMillis())
        var finalResp = api.updateDevice(
            url = "$normalizedApiBase/reg/$deviceId",
            authorization = authorization,
            payload = WarpDeviceUpdateRequest(
                key = masqueKeys.publicKeyBase64,
                keyType = WARP_KEY_TYPE_SECP256R1,
                tunnelType = WARP_TUNNEL_MASQUE,
            ),
            options = options,
        ).requireOkBody()
        validateResponseDeviceId(deviceId, finalResp)
        verifyRemoteKey(masqueKeys.publicKeyBase64, finalResp)

        var isZeroTrust = initialZeroTrust || isZeroTrustResponse(finalResp)
        if (license.isNotEmpty()) {
            val refreshed = getDevice(deviceId, authorization, options)
            verifyRemoteKey(masqueKeys.publicKeyBase64, refreshed)
            if (isZeroTrustResponse(refreshed)) {
                isZeroTrust = true
            }
            finalResp = refreshed
        }

        val peer = finalResp.config.peers.firstOrNull()
            ?: throw IOException("WARP MASQUE enrollment response missing peer configuration")
        val peerPublicKeySha256 = WarpCrypto.peerPublicKeySha256Base64(peer.publicKey)

        val h3V4 = peer.endpoint.v4.blankAsNull()?.let {
            WarpCrypto.parseEndpointAddress(it, wantIpv6 = false, defaultPort = WARP_MASQUE_DEFAULT_PORT)
        }
        val h3V6 = peer.endpoint.v6.blankAsNull()?.let {
            WarpCrypto.parseEndpointAddress(it, wantIpv6 = true, defaultPort = WARP_MASQUE_DEFAULT_PORT)
        }
        val addresses = WarpCrypto.parseInterfaceAddresses(
            v4 = finalResp.config.iface.addresses.v4,
            v6 = finalResp.config.iface.addresses.v6,
        )

        val h2V4: WarpEndpointAddress
        val h2V4Source: String
        if (h3V4?.addressBytes != null && h3V4.addressBytes[3] != 1.toByte()) {
            h2V4 = h3V4
            h2V4Source = "API"
        } else if (isZeroTrust) {
            h2V4 = WarpEndpointAddress(WARP_DEFAULT_ENDPOINT_ZT_H2_V4, WARP_MASQUE_DEFAULT_PORT)
            h2V4Source = "Zero Trust"
        } else {
            h2V4 = WarpEndpointAddress(WARP_DEFAULT_ENDPOINT_H2_V4, WARP_MASQUE_DEFAULT_PORT)
            h2V4Source = "Default"
        }

        val h2V6 = h3V6?.takeIf {
            it.addressBytes != null && it.addressBytes[15] != 1.toByte()
        }
        val selected = if (useIpv6) {
            h3V6 ?: throw IOException("WARP MASQUE response missing IPv6 endpoint")
        } else {
            h3V4 ?: throw IOException("WARP MASQUE response missing IPv4 endpoint")
        }

        val bean = MASQUEBean().apply {
            name = if (isZeroTrust) {
                "WARP MASQUE (Zero Trust)"
            } else {
                "WARP MASQUE"
            }
            serverAddress = selected.host
            serverPort = selected.port
            httpVersion = HttpVersion.HTTP_3
            enableTLS = true
            warp = true
            if (isZeroTrust) {
                serverName = WARP_ZERO_TRUST_SNI
            }
            localAddress = addresses.joinToString("\n")
            clientCert = masqueKeys.clientCertPem
            clientKey = masqueKeys.privateKeyPem
            certPublicKeySha256 = peerPublicKeySha256
            mtu = MASQUEBean.DEFAULT_MTU
            applyDefaultValues()
        }

        val alternates = buildList {
            h3V4?.let { add(WarpAlternateEndpoint("HTTP/3 IPv4", it.format())) }
            h3V6?.let { add(WarpAlternateEndpoint("HTTP/3 IPv6", it.format())) }
            add(WarpAlternateEndpoint("HTTP/2 IPv4", h2V4.format(), h2V4Source))
            h2V6?.let { add(WarpAlternateEndpoint("HTTP/2 IPv6", it.format())) }
        }
        val fallbackHost = if (isZeroTrust) {
            WARP_DEFAULT_ENDPOINT_ZT_H2_V4
        } else {
            WARP_DEFAULT_ENDPOINT_H2_V4
        }
        return WarpGeneratedConfig(
            protocol = WarpProtocol.MASQUE,
            bean = bean,
            deviceId = deviceId,
            accountType = resolveAccountType(isZeroTrust, finalResp),
            selectedEndpoint = selected.format(),
            alternateEndpoints = alternates,
            fallbackTipEndpoint = joinAddress(fallbackHost, WARP_MASQUE_DEFAULT_PORT),
        )
    }

    private suspend fun finalizeAndBuildWireGuard(
        deviceId: String,
        authorization: String,
        wireGuardKeys: WireGuardKeyPair,
        regResp: WarpAccountResponse,
        license: String,
        useIpv6: Boolean,
        initialZeroTrust: Boolean,
        options: HttpRequestOptions,
    ): WarpGeneratedConfig {
        var finalResp = regResp
        var isZeroTrust = initialZeroTrust
        if (license.isNotEmpty() || !hasCompleteWireGuardConfig(regResp, useIpv6)) {
            val refreshed = getDevice(deviceId, authorization, options)
            verifyRemoteKey(wireGuardKeys.publicKey, refreshed)
            if (isZeroTrustResponse(refreshed)) {
                isZeroTrust = true
            }
            finalResp = refreshed
        }

        val peer = finalResp.config.peers.firstOrNull()
            ?: throw IOException("WARP WireGuard response missing peer configuration")
        val peerPublicKey = WarpCrypto.validateWireGuardKey(peer.publicKey)
        val reserved = WarpCrypto.validateClientIdReserved(finalResp.config.clientId)

        val epV4 = peer.endpoint.v4.blankAsNull()?.let {
            WarpCrypto.parseEndpointAddress(it, wantIpv6 = false, defaultPort = WARP_WIREGUARD_DEFAULT_PORT)
        }
        val epV6 = peer.endpoint.v6.blankAsNull()?.let {
            WarpCrypto.parseEndpointAddress(it, wantIpv6 = true, defaultPort = WARP_WIREGUARD_DEFAULT_PORT)
        }
        val epHost = peer.endpoint.host.blankAsNull()?.let {
            WarpCrypto.parseEndpointHost(it, defaultPort = WARP_WIREGUARD_DEFAULT_PORT)
        }
        val addresses = WarpCrypto.parseInterfaceAddresses(
            v4 = finalResp.config.iface.addresses.v4,
            v6 = finalResp.config.iface.addresses.v6,
        )

        val selected = if (useIpv6) {
            epV6 ?: throw IOException("WARP WireGuard response missing IPv6 endpoint")
        } else {
            epV4 ?: throw IOException("WARP WireGuard response missing IPv4 endpoint")
        }

        val bean = WireGuardBean().apply {
            name = if (isZeroTrust) "WARP WireGuard (Zero Trust)" else "WARP WireGuard"
            serverAddress = selected.host
            serverPort = selected.port
            localAddress = addresses.joinToString("\n")
            privateKey = wireGuardKeys.privateKey
            publicKey = peerPublicKey
            this.reserved = reserved
            mtu = MASQUEBean.DEFAULT_MTU
            applyDefaultValues()
        }

        val alternates = buildList {
            epV4?.let { add(WarpAlternateEndpoint("IPv4", it.format())) }
            epV6?.let { add(WarpAlternateEndpoint("IPv6", it.format())) }
            epHost?.let { add(WarpAlternateEndpoint("Host", it.format())) }
        }
        return WarpGeneratedConfig(
            protocol = WarpProtocol.WireGuard,
            bean = bean,
            deviceId = deviceId,
            accountType = resolveAccountType(isZeroTrust, finalResp),
            selectedEndpoint = selected.format(),
            alternateEndpoints = alternates,
        )
    }

    private suspend fun getDevice(
        deviceId: String,
        authorization: String,
        options: HttpRequestOptions,
    ): WarpAccountResponse {
        val response = api.getDevice(
            url = "$normalizedApiBase/reg/$deviceId",
            authorization = authorization,
            options = options,
        ).requireOkBody()
        validateResponseDeviceId(deviceId, response)
        return response
    }

    private suspend fun cleanupDeviceBestEffort(
        deviceId: String,
        authorization: String,
        options: HttpRequestOptions,
    ) {
        withContext(NonCancellable) {
            withTimeoutOrNull(10.seconds) {
                val _ = runCatching {
                    val response = api.deleteDevice(
                        url = "$normalizedApiBase/reg/$deviceId",
                        authorization = authorization,
                        options = options,
                    )
                    if (response.code() != HttpStatus.OK && response.code() != HttpStatus.NO_CONTENT) {
                        throw response.statusError()
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    Logs.w("WARP best-effort cloud cleanup failed for device $deviceId", error)
                }
            }
        }
    }

    private fun validateDeviceId(raw: String): String {
        val trimmed = raw.trim()
        require(
            trimmed.isNotEmpty() &&
                trimmed.none { it == '/' || it == '\\' || it == '?' || it == '#' || it.isWhitespace() || it.code < 0x20 || it.code == 0x7F },
        ) {
            "WARP API response missing valid device id"
        }
        return trimmed
    }

    private fun validateBearerToken(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.none { it == '\r' || it == '\n' || it.code < 0x20 || it.code == 0x7F }) {
            "WARP API response missing valid bearer token"
        }
        return trimmed
    }

    private fun validateResponseDeviceId(expectedId: String, response: WarpAccountResponse) {
        val actualId = response.id.trim()
        if (actualId.isNotEmpty() && actualId != expectedId) {
            throw IOException("WARP API response device id mismatch")
        }
    }

    private fun verifyRemoteKey(expectedPublicKey: String, response: WarpAccountResponse) {
        val remoteKey = response.key.trim()
        if (remoteKey.isNotEmpty() && remoteKey != expectedPublicKey) {
            throw IOException("WARP API response key mismatch")
        }
    }

    private fun isZeroTrustResponse(response: WarpAccountResponse): Boolean {
        return response.account?.accountType?.trim()?.equals("team", ignoreCase = true) == true
    }

    private fun hasCompleteWireGuardConfig(response: WarpAccountResponse, wantIpv6: Boolean): Boolean {
        val peer = response.config.peers.firstOrNull() ?: return false
        val hasAddress = response.config.iface.addresses.v4.isNotBlank() ||
            response.config.iface.addresses.v6.isNotBlank()
        val hasEndpoint = if (wantIpv6) {
            peer.endpoint.v6.isNotBlank()
        } else {
            peer.endpoint.v4.isNotBlank()
        }
        return hasAddress && peer.publicKey.isNotBlank() && hasEndpoint
    }

    private fun resolveAccountType(isZeroTrust: Boolean, response: WarpAccountResponse): WarpAccountType {
        if (isZeroTrust) return WarpAccountType.ZeroTrust
        val account = response.account ?: return WarpAccountType.Free
        val accountType = account.accountType.trim().lowercase(Locale.ROOT)
        return when (accountType) {
            "team" -> WarpAccountType.ZeroTrust
            "unlimited", "limited" -> WarpAccountType.WarpPlus
            "free", "" -> if (account.warpPlus) WarpAccountType.WarpPlus else WarpAccountType.Free
            else -> if (account.warpPlus) WarpAccountType.WarpPlus else WarpAccountType.Unknown
        }
    }
}
