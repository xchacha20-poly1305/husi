package fr.husi.ui.profile

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import fr.husi.fmt.sstp.SSTPBean
import fr.husi.ktx.applyDefaultValues
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

@Immutable
internal data class SSTPUiState(
    override val customConfig: String = "",
    override val customOutbound: String = "",
    val name: String = "",
    val congestionControl: String = "",
    val address: String = "127.0.0.1",
    val port: Int = SSTPBean.DEFAULT_PORT,
    val host: String = "",
    val mtu: Int = 0,
    val authMethods: Set<String> = emptySet(),
    val username: String = "",
    val password: String = "",
    val identity: String = "",
    val mppe: Boolean = false,
    val eapTlsServerName: String = "",
    val eapTlsInsecure: Boolean = false,
    val eapTlsCertificate: String = "",
    val eapTlsClientCertificate: String = "",
    val eapTlsClientKey: String = "",
    val sni: String = "",
    val alpn: String = "",
    val certificates: String = "",
    val certificateSha256: String = "",
    val certPublicKeySha256: String = "",
    val utlsFingerprint: String = "",
    val allowInsecure: Boolean = false,
    val disableSNI: Boolean = false,
    val tlsFragment: String = "",
    val tlsFragmentFallbackDelay: String = "500ms",
    val tlsSpoof: String = "",
    val tlsSpoofMethod: String = "",
    val ech: Boolean = false,
    val echConfig: String = "",
    val echQueryServerName: String = "",
    val clientCert: String = "",
    val clientKey: String = "",
) : ProfileEditorUiState {
    fun hasEapTlsFields(): Boolean = SSTPBean.hasEapTlsFields(
        serverName = eapTlsServerName,
        insecure = eapTlsInsecure,
        certificate = eapTlsCertificate,
        clientCertificate = eapTlsClientCertificate,
        clientKey = eapTlsClientKey,
    )
}

@Stable
internal class SSTPSettingsViewModel : ProfileEditorViewModel<SSTPBean>() {

    override fun createBean() = SSTPBean().applyDefaultValues()

    override val uiState: StateFlow<SSTPUiState>
        field = MutableStateFlow(SSTPUiState())

    override suspend fun SSTPBean.writeToUiState() {
        val methods = orderedAuthMethods(parsedAuthMethods())
        uiState.update {
            it.copy(
                customConfig = customConfigJson,
                customOutbound = customOutboundJson,
                name = name,
                congestionControl = congestionControl,
                address = serverAddress,
                port = serverPort,
                host = host,
                mtu = mtu,
                authMethods = methods,
                username = username,
                password = password,
                identity = identity,
                mppe = mppe,
                eapTlsServerName = eapTlsServerName,
                eapTlsInsecure = eapTlsInsecure,
                eapTlsCertificate = eapTlsCertificate,
                eapTlsClientCertificate = eapTlsClientCertificate,
                eapTlsClientKey = eapTlsClientKey,
                sni = serverName,
                alpn = alpn,
                certificates = certificates,
                certificateSha256 = certificateSha256,
                certPublicKeySha256 = certPublicKeySha256,
                utlsFingerprint = utlsFingerprint,
                allowInsecure = allowInsecure,
                disableSNI = disableSNI,
                tlsFragment = tlsFragment,
                tlsFragmentFallbackDelay = tlsFragmentFallbackDelay,
                tlsSpoof = tlsSpoof,
                tlsSpoofMethod = tlsSpoofMethod,
                ech = ech,
                echConfig = echConfig,
                echQueryServerName = echQueryServerName,
                clientCert = clientCert,
                clientKey = clientKey,
            )
        }
    }

    override fun SSTPBean.loadFromUiState() = uiState.value.let {
        customConfigJson = it.customConfig
        customOutboundJson = it.customOutbound
        name = it.name
        congestionControl = it.congestionControl
        serverAddress = it.address
        serverPort = it.port
        host = it.host
        mtu = it.mtu
        authMethods = orderedAuthMethods(it.authMethods).joinToString(",")
        username = it.username
        password = it.password
        identity = it.identity
        mppe = it.mppe
        eapTlsServerName = it.eapTlsServerName
        eapTlsInsecure = it.eapTlsInsecure
        eapTlsCertificate = it.eapTlsCertificate
        eapTlsClientCertificate = it.eapTlsClientCertificate
        eapTlsClientKey = it.eapTlsClientKey
        serverName = it.sni
        alpn = it.alpn
        certificates = it.certificates
        certificateSha256 = it.certificateSha256
        certPublicKeySha256 = it.certPublicKeySha256
        utlsFingerprint = it.utlsFingerprint
        allowInsecure = it.allowInsecure
        disableSNI = it.disableSNI
        tlsFragment = it.tlsFragment
        tlsFragmentFallbackDelay = it.tlsFragmentFallbackDelay
        tlsSpoof = it.tlsSpoof
        tlsSpoofMethod = it.tlsSpoofMethod
        ech = it.ech
        echConfig = it.echConfig
        echQueryServerName = it.echQueryServerName
        clientCert = it.clientCert
        clientKey = it.clientKey
    }

    private fun orderedAuthMethods(methods: Collection<String>): Set<String> = buildSet {
        for (method in SSTPBean.AUTH_METHODS) {
            if (method in methods) add(method)
        }
        for (method in methods) {
            if (method !in SSTPBean.AUTH_METHODS) add(method)
        }
    }

    override fun setCustomConfig(config: String) {
        uiState.update { it.copy(customConfig = config) }
    }

    override fun setCustomOutbound(outbound: String) {
        uiState.update { it.copy(customOutbound = outbound) }
    }

    fun setCongestionControl(value: String) {
        uiState.update { it.copy(congestionControl = value) }
    }

    fun setName(name: String) {
        uiState.update { it.copy(name = name) }
    }

    fun setAddress(address: String) {
        uiState.update { it.copy(address = address) }
    }

    fun setPort(port: Int) {
        uiState.update { it.copy(port = port) }
    }

    fun setHost(host: String) {
        uiState.update { it.copy(host = host) }
    }

    fun setMtu(mtu: Int) {
        uiState.update { it.copy(mtu = mtu) }
    }

    fun setAuthMethods(methods: Set<String>) {
        uiState.update { it.copy(authMethods = orderedAuthMethods(methods)) }
    }

    fun setUsername(username: String) {
        uiState.update { it.copy(username = username) }
    }

    fun setPassword(password: String) {
        uiState.update { it.copy(password = password) }
    }

    fun setIdentity(identity: String) {
        uiState.update { it.copy(identity = identity) }
    }

    fun setMppe(mppe: Boolean) {
        uiState.update { it.copy(mppe = mppe) }
    }

    fun setEapTlsServerName(serverName: String) {
        uiState.update { it.copy(eapTlsServerName = serverName) }
    }

    fun setEapTlsInsecure(insecure: Boolean) {
        uiState.update { it.copy(eapTlsInsecure = insecure) }
    }

    fun setEapTlsCertificate(certificate: String) {
        uiState.update { it.copy(eapTlsCertificate = certificate) }
    }

    fun setEapTlsClientCertificate(certificate: String) {
        uiState.update { it.copy(eapTlsClientCertificate = certificate) }
    }

    fun setEapTlsClientKey(key: String) {
        uiState.update { it.copy(eapTlsClientKey = key) }
    }

    fun setSni(sni: String) {
        uiState.update { it.copy(sni = sni) }
    }

    fun setAlpn(alpn: String) {
        uiState.update { it.copy(alpn = alpn) }
    }

    fun setCertificates(certificates: String) {
        uiState.update { it.copy(certificates = certificates) }
    }

    fun setCertificateSha256(sha256: String) {
        uiState.update { it.copy(certificateSha256 = sha256) }
    }

    fun setCertPublicKeySha256(sha256: String) {
        uiState.update { it.copy(certPublicKeySha256 = sha256) }
    }

    fun setUtlsFingerprint(fingerprint: String) {
        uiState.update { it.copy(utlsFingerprint = fingerprint) }
    }

    fun setAllowInsecure(allow: Boolean) {
        uiState.update { it.copy(allowInsecure = allow) }
    }

    fun setDisableSNI(disable: Boolean) {
        uiState.update { it.copy(disableSNI = disable) }
    }

    fun setTlsFragment(method: String) {
        uiState.update { it.copy(tlsFragment = method) }
    }

    fun setTlsFragmentFallbackDelay(delay: String) {
        uiState.update { it.copy(tlsFragmentFallbackDelay = delay) }
    }

    fun setTlsSpoof(value: String) {
        uiState.update { it.copy(tlsSpoof = value) }
    }

    fun setTlsSpoofMethod(value: String) {
        uiState.update { it.copy(tlsSpoofMethod = value) }
    }

    fun setEch(enabled: Boolean) {
        uiState.update { it.copy(ech = enabled) }
    }

    fun setEchConfig(config: String) {
        uiState.update { it.copy(echConfig = config) }
    }

    fun setEchQueryServerName(name: String) {
        uiState.update { it.copy(echQueryServerName = name) }
    }

    fun setClientCert(cert: String) {
        uiState.update { it.copy(clientCert = cert) }
    }

    fun setClientKey(key: String) {
        uiState.update { it.copy(clientKey = key) }
    }
}
