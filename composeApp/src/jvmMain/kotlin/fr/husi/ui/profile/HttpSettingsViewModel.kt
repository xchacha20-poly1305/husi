package fr.husi.ui.profile

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.util.fastCoerceAtMost
import fr.husi.MuxStrategy
import fr.husi.MuxType
import fr.husi.fmt.HttpVersion
import fr.husi.fmt.http.HttpBean
import fr.husi.ktx.applyDefaultValues
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

@Immutable
internal data class HttpUiState(
    override val name: String = "",
    override val address: String = "127.0.0.1",
    override val port: Int = 80,

    override val v2rayTransport: String = "",
    override val host: String = "",
    override val path: String = "",
    override val headers: String = "",
    override val httpMethod: String = "",
    override val wsMaxEarlyData: Int = 0,
    override val wsEarlyDataHeaderName: String = "",

    override val security: String = "",
    override val sni: String = "",
    override val alpn: String = "",
    override val certificate: String = "",
    override val certificateSha256: String = "",
    override val certPublicKeySha256: String = "",
    override val allowInsecure: Boolean = false,
    override val disableSNI: Boolean = false,
    override val tlsFragment: String = "",
    override val tlsFragmentFallbackDelay: String = "",
    override val tlsSpoof: String = "",
    override val tlsSpoofMethod: String = "",
    override val utlsFingerprint: String = "",
    override val realityPublicKey: String = "",
    override val realityShortID: String = "",
    override val ech: Boolean = false,
    override val echConfig: String = "",
    override val echQueryServerName: String = "",
    override val clientCert: String = "",
    override val clientKey: String = "",

    override val enableMux: Boolean = false,
    override val brutal: Boolean = false,
    override val muxType: Int = MuxType.H2MUX,
    override val muxStrategy: Int = MuxStrategy.MAX_CONNECTIONS,
    override val muxNumber: Int = 0,
    override val muxPadding: Boolean = false,

    override val customConfig: String = "",
    override val customOutbound: String = "",

    val username: String = "",
    val password: String = "",
    val httpVersion: Int = HttpVersion.HTTP_1,
    val disableVersionFallback: Boolean = false,
    val connectionRotationInterval: String = "",
) : StandardV2RayUiState {

    val isTLS get() = security == "tls"

    fun withTLSConstraints(): HttpUiState = if (isTLS) {
        this
    } else {
        copy(
            httpVersion = httpVersion.fastCoerceAtMost(HttpVersion.HTTP_2),
            disableVersionFallback = false,
        )
    }
}

@Stable
internal class HttpSettingsViewModel : StandardV2RaySettingsViewModel<HttpBean>() {
    override fun createBean() = HttpBean().applyDefaultValues()

    override val uiState: StateFlow<HttpUiState>
        field = MutableStateFlow(HttpUiState())

    override suspend fun HttpBean.writeToUiState() {
        uiState.update {
            it.copy(
                name = name,
                address = serverAddress,
                port = serverPort,

                v2rayTransport = v2rayTransport,
                host = host,
                path = path,
                headers = headers,
                httpMethod = httpMethod,
                wsMaxEarlyData = wsMaxEarlyData,
                wsEarlyDataHeaderName = earlyDataHeaderName,

                security = security,
                sni = sni,
                alpn = alpn,
                certificate = certificates,
                certificateSha256 = certificateSha256,
                certPublicKeySha256 = certPublicKeySha256,
                allowInsecure = allowInsecure,
                disableSNI = disableSNI,
                tlsFragment = fragment,
                tlsFragmentFallbackDelay = fragmentFallbackDelay,
                tlsSpoof = tlsSpoof,
                tlsSpoofMethod = tlsSpoofMethod,
                utlsFingerprint = utlsFingerprint,
                realityPublicKey = realityPublicKey,
                realityShortID = realityShortID,
                ech = ech,
                echConfig = echConfig,
                echQueryServerName = echQueryServerName,
                clientCert = clientCert,
                clientKey = clientKey,

                enableMux = serverMux,
                brutal = serverBrutal,
                muxType = serverMuxType,
                muxStrategy = serverMuxStrategy,
                muxNumber = serverMuxNumber,
                muxPadding = serverMuxPadding,

                customConfig = customConfigJson,
                customOutbound = customOutboundJson,

                username = username,
                password = password,
                httpVersion = httpVersion,
                disableVersionFallback = disableVersionFallback,
                connectionRotationInterval = connectionRotationInterval,
            ).withTLSConstraints()
        }
    }

    override fun HttpBean.loadFromUiState() {
        val state = uiState.value

        name = state.name
        serverAddress = state.address
        serverPort = state.port

        v2rayTransport = state.v2rayTransport
        host = state.host
        path = state.path
        headers = state.headers
        httpMethod = state.httpMethod
        wsMaxEarlyData = state.wsMaxEarlyData
        earlyDataHeaderName = state.wsEarlyDataHeaderName

        security = state.security
        sni = state.sni
        alpn = state.alpn
        certificates = state.certificate
        certificateSha256 = state.certificateSha256
        certPublicKeySha256 = state.certPublicKeySha256
        allowInsecure = state.allowInsecure
        disableSNI = state.disableSNI
        fragment = state.tlsFragment
        fragmentFallbackDelay = state.tlsFragmentFallbackDelay
        tlsSpoof = state.tlsSpoof
        tlsSpoofMethod = state.tlsSpoofMethod
        utlsFingerprint = state.utlsFingerprint
        realityPublicKey = state.realityPublicKey
        realityShortID = state.realityShortID
        ech = state.ech
        echConfig = state.echConfig
        echQueryServerName = state.echQueryServerName
        clientCert = state.clientCert
        clientKey = state.clientKey

        serverMux = state.enableMux
        serverBrutal = state.brutal
        serverMuxType = state.muxType
        serverMuxStrategy = state.muxStrategy
        serverMuxNumber = state.muxNumber
        serverMuxPadding = state.muxPadding

        customConfigJson = state.customConfig
        customOutboundJson = state.customOutbound

        username = state.username
        password = state.password
        httpVersion = state.httpVersion
        disableVersionFallback = state.disableVersionFallback
        connectionRotationInterval = state.connectionRotationInterval
    }

    override fun setCustomConfig(config: String) {
        uiState.update { it.copy(customConfig = config) }
    }

    override fun setCustomOutbound(outbound: String) {
        uiState.update { it.copy(customOutbound = outbound) }
    }

    override fun setName(name: String) {
        uiState.update { it.copy(name = name) }
    }

    override fun setAddress(address: String) {
        uiState.update { it.copy(address = address) }
    }

    override fun setPort(port: Int) {
        uiState.update { it.copy(port = port) }
    }

    override fun setTransport(transport: String) {
        uiState.update { it.copy(v2rayTransport = transport) }
    }

    override fun setHost(host: String) {
        uiState.update { it.copy(host = host) }
    }

    override fun setPath(path: String) {
        uiState.update { it.copy(path = path) }
    }

    override fun setHeaders(headers: String) {
        uiState.update { it.copy(headers = headers) }
    }

    override fun setHttpMethod(method: String) {
        uiState.update { it.copy(httpMethod = method.trim().uppercase()) }
    }

    override fun setWsMaxEarlyData(maxEarlyData: Int) {
        uiState.update { it.copy(wsMaxEarlyData = maxEarlyData) }
    }

    override fun setWsEarlyDataHeaderName(headerName: String) {
        uiState.update { it.copy(wsEarlyDataHeaderName = headerName) }
    }

    override fun setSecurity(security: String) {
        uiState.update { it.copy(security = security).withTLSConstraints() }
    }

    override fun setSni(sni: String) {
        uiState.update { it.copy(sni = sni) }
    }

    override fun setAlpn(alpn: String) {
        uiState.update { it.copy(alpn = alpn) }
    }

    override fun setCertificate(certificate: String) {
        uiState.update { it.copy(certificate = certificate) }
    }

    override fun setCertificateSha256(sha256: String) {
        uiState.update { it.copy(certificateSha256 = sha256) }
    }

    override fun setCertPublicKeySha256(sha256: String) {
        uiState.update { it.copy(certPublicKeySha256 = sha256) }
    }

    override fun setAllowInsecure(allow: Boolean) {
        uiState.update { it.copy(allowInsecure = allow) }
    }

    override fun setDisableSNI(disable: Boolean) {
        uiState.update { it.copy(disableSNI = disable) }
    }

    override fun setTlsFragment(method: String) {
        uiState.update { it.copy(tlsFragment = method) }
    }

    override fun setTlsFragmentFallbackDelay(delay: String) {
        uiState.update { it.copy(tlsFragmentFallbackDelay = delay) }
    }

    override fun setTlsSpoof(value: String) {
        uiState.update { it.copy(tlsSpoof = value) }
    }

    override fun setTlsSpoofMethod(value: String) {
        uiState.update { it.copy(tlsSpoofMethod = value) }
    }

    override fun setUtlsFingerprint(fingerprint: String) {
        uiState.update { it.copy(utlsFingerprint = fingerprint) }
    }

    override fun setRealityPublicKey(publicKey: String) {
        uiState.update { it.copy(realityPublicKey = publicKey) }
    }

    override fun setRealityShortID(shortID: String) {
        uiState.update { it.copy(realityShortID = shortID) }
    }

    override fun setEch(enable: Boolean) {
        uiState.update { it.copy(ech = enable) }
    }

    override fun setEchConfig(config: String) {
        uiState.update { it.copy(echConfig = config) }
    }

    override fun setEchQueryServerName(queryServerName: String) {
        uiState.update { it.copy(echQueryServerName = queryServerName) }
    }

    override fun setClientCert(cert: String) {
        uiState.update { it.copy(clientCert = cert) }
    }

    override fun setClientKey(key: String) {
        uiState.update { it.copy(clientKey = key) }
    }

    override fun setEnableMux(enable: Boolean) {
        uiState.update { it.copy(enableMux = enable) }
    }

    override fun setBrutal(enable: Boolean) {
        uiState.update { it.copy(brutal = enable) }
    }

    override fun setMuxType(type: Int) {
        uiState.update { it.copy(muxType = type) }
    }

    override fun setMuxStrategy(strategy: Int) {
        uiState.update { it.copy(muxStrategy = strategy) }
    }

    override fun setMuxNumber(number: Int) {
        uiState.update { it.copy(muxNumber = number) }
    }

    override fun setMuxPadding(enable: Boolean) {
        uiState.update { it.copy(muxPadding = enable) }
    }

    fun setUsername(username: String) {
        uiState.update { it.copy(username = username) }
    }

    fun setPassword(password: String) {
        uiState.update { it.copy(password = password) }
    }

    fun setHttpVersion(version: Int) {
        uiState.update { it.copy(httpVersion = version).withTLSConstraints() }
    }

    fun setDisableVersionFallback(disable: Boolean) {
        uiState.update { it.copy(disableVersionFallback = disable).withTLSConstraints() }
    }

    fun setConnectionRotationInterval(interval: String) {
        uiState.update { it.copy(connectionRotationInterval = interval) }
    }
}
