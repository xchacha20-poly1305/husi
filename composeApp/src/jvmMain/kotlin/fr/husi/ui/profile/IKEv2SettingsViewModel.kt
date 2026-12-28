package fr.husi.ui.profile

import androidx.compose.runtime.Immutable
import fr.husi.fmt.ikev2.IKEv2Bean
import fr.husi.ktx.applyDefaultValues
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

@Immutable
internal data class IKEv2UiState(
    override val customConfig: String = "",
    override val customOutbound: String = "",
    val name: String = "",
    val congestionControl: String = "",
    val address: String = "127.0.0.1",
    val port: Int = IKEv2Bean.DEFAULT_PORT,
    val localId: String = "",
    val remoteId: String = "",
    val authType: Int = IKEv2Bean.AUTH_PSK,
    val preSharedKey: String = "",
    val username: String = "",
    val password: String = "",
    val certificate: String = "",
    val clientCertificate: String = "",
    val clientKey: String = "",
    val eapTlsIdentity: String = "",
    val eapTlsServerName: String = "",
    val eapTlsCertificate: String = "",
    val eapTlsClientCertificate: String = "",
    val eapTlsClientKey: String = "",
    val transport: String = IKEv2Bean.TRANSPORT_AUTO,
    val natTraversalPort: Int = 0,
    val tcpFallback: Boolean = false,
    val tcpFallbackPort: Int = 0,
    val mtu: Int = 0,
    val postQuantum: String = IKEv2Bean.POST_QUANTUM_OFF,
) : ProfileEditorUiState

internal class IKEv2SettingsViewModel : ProfileEditorViewModel<IKEv2Bean>() {

    override fun createBean() = IKEv2Bean().applyDefaultValues()

    override val uiState: StateFlow<IKEv2UiState>
        field = MutableStateFlow(IKEv2UiState())

    override suspend fun IKEv2Bean.writeToUiState() {
        uiState.update {
            it.copy(
                customConfig = customConfigJson,
                customOutbound = customOutboundJson,
                name = name,
                congestionControl = congestionControl,
                address = serverAddress,
                port = serverPort,
                localId = localId,
                remoteId = remoteId,
                authType = authType,
                preSharedKey = preSharedKey,
                username = username,
                password = password,
                certificate = certificate,
                clientCertificate = clientCertificate,
                clientKey = clientKey,
                eapTlsIdentity = eapTlsIdentity,
                eapTlsServerName = eapTlsServerName,
                eapTlsCertificate = eapTlsCertificate,
                eapTlsClientCertificate = eapTlsClientCertificate,
                eapTlsClientKey = eapTlsClientKey,
                transport = transport,
                natTraversalPort = natTraversalPort,
                tcpFallback = tcpFallback,
                tcpFallbackPort = tcpFallbackPort,
                mtu = mtu,
                postQuantum = postQuantum,
            )
        }
    }

    override fun IKEv2Bean.loadFromUiState() = uiState.value.let {
        customConfigJson = it.customConfig
        customOutboundJson = it.customOutbound
        name = it.name
        congestionControl = it.congestionControl
        serverAddress = it.address
        serverPort = it.port
        localId = it.localId
        remoteId = it.remoteId
        authType = it.authType
        preSharedKey = it.preSharedKey
        username = it.username
        password = it.password
        certificate = it.certificate
        clientCertificate = it.clientCertificate
        clientKey = it.clientKey
        eapTlsIdentity = it.eapTlsIdentity
        eapTlsServerName = it.eapTlsServerName
        eapTlsCertificate = it.eapTlsCertificate
        eapTlsClientCertificate = it.eapTlsClientCertificate
        eapTlsClientKey = it.eapTlsClientKey
        transport = it.transport
        natTraversalPort = it.natTraversalPort
        tcpFallback = it.tcpFallback
        tcpFallbackPort = it.tcpFallbackPort
        mtu = it.mtu
        postQuantum = it.postQuantum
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

    fun setName(value: String) {
        uiState.update { it.copy(name = value) }
    }

    fun setAddress(value: String) {
        uiState.update { it.copy(address = value) }
    }

    fun setPort(value: Int) {
        uiState.update { it.copy(port = value) }
    }

    fun setLocalId(value: String) {
        uiState.update { it.copy(localId = value) }
    }

    fun setRemoteId(value: String) {
        uiState.update { it.copy(remoteId = value) }
    }

    fun setAuthType(value: Int) {
        uiState.update { it.copy(authType = value) }
    }

    fun setPreSharedKey(value: String) {
        uiState.update { it.copy(preSharedKey = value) }
    }

    fun setUsername(value: String) {
        uiState.update { it.copy(username = value) }
    }

    fun setPassword(value: String) {
        uiState.update { it.copy(password = value) }
    }

    fun setCertificate(value: String) {
        uiState.update { it.copy(certificate = value) }
    }

    fun setClientCertificate(value: String) {
        uiState.update { it.copy(clientCertificate = value) }
    }

    fun setClientKey(value: String) {
        uiState.update { it.copy(clientKey = value) }
    }

    fun setEapTlsIdentity(value: String) {
        uiState.update { it.copy(eapTlsIdentity = value) }
    }

    fun setEapTlsServerName(value: String) {
        uiState.update { it.copy(eapTlsServerName = value) }
    }

    fun setEapTlsCertificate(value: String) {
        uiState.update { it.copy(eapTlsCertificate = value) }
    }

    fun setEapTlsClientCertificate(value: String) {
        uiState.update { it.copy(eapTlsClientCertificate = value) }
    }

    fun setEapTlsClientKey(value: String) {
        uiState.update { it.copy(eapTlsClientKey = value) }
    }

    fun setTransport(value: String) {
        uiState.update { it.copy(transport = value) }
    }

    fun setNatTraversalPort(value: Int) {
        uiState.update { it.copy(natTraversalPort = value) }
    }

    fun setTcpFallback(value: Boolean) {
        uiState.update { it.copy(tcpFallback = value) }
    }

    fun setTcpFallbackPort(value: Int) {
        uiState.update { it.copy(tcpFallbackPort = value) }
    }

    fun setMtu(value: Int) {
        uiState.update { it.copy(mtu = value) }
    }

    fun setPostQuantum(value: String) {
        uiState.update { it.copy(postQuantum = value) }
    }
}
