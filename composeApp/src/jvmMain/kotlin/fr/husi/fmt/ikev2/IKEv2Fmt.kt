package fr.husi.fmt.ikev2

import fr.husi.fmt.listable
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.listableOf
import fr.husi.ktx.JSONMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.getIntOrNull
import fr.husi.ktx.getObject

fun buildSingBoxEndpointIKEv2Bean(bean: IKEv2Bean): SingBoxOptions.Endpoint_IKEv2ClientOptions {
    return SingBoxOptions.Endpoint_IKEv2ClientOptions().apply {
        type = SingBoxConstants.TYPE_IKEV2_CLIENT
        congestion_control = bean.congestionControl.blankAsNull()
        server = bean.serverAddress
        server_port = bean.serverPort.takeIf { it > 0 }
        local_id = bean.localId.blankAsNull()
        remote_id = bean.remoteId.blankAsNull()
        transport = bean.transport.blankAsNull()
        if (bean.transport != IKEv2Bean.TRANSPORT_TCP) {
            nat_traversal_port = bean.natTraversalPort.takeIf { it > 0 }
            if (bean.tcpFallback) {
                tcp_fallback = true
                tcp_fallback_port = bean.tcpFallbackPort.takeIf { it > 0 }
            }
        }
        mtu = bean.mtu.takeIf { it > 0 }
        post_quantum = bean.postQuantum.blankAsNull()

        when (bean.authType) {
            IKEv2Bean.AUTH_PSK -> {
                pre_shared_key = bean.preSharedKey.blankAsNull()
            }

            IKEv2Bean.AUTH_PASSWORD -> {
                username = bean.username.blankAsNull()
                password = bean.password.blankAsNull()
                certificate = bean.certificate.blankAsNull()?.let { listableOf(it) }
            }

            IKEv2Bean.AUTH_CERT -> {
                certificate = bean.certificate.blankAsNull()?.let { listableOf(it) }
                client_certificate = bean.clientCertificate.blankAsNull()?.let { listableOf(it) }
                client_key = bean.clientKey.blankAsNull()?.let { listableOf(it) }
            }

            IKEv2Bean.AUTH_EAP_TLS -> {
                certificate = bean.certificate.blankAsNull()?.let { listableOf(it) }
                eap_tls = SingBoxOptions.IKEv2ClientEAPTLSOptions().apply {
                    identity = bean.eapTlsIdentity.blankAsNull()
                    server_name = bean.eapTlsServerName.blankAsNull()
                    certificate = bean.eapTlsCertificate.blankAsNull()?.let { listableOf(it) }
                    client_certificate = bean.eapTlsClientCertificate
                        .blankAsNull()
                        ?.let { listableOf(it) }
                    client_key = bean.eapTlsClientKey.blankAsNull()?.let { listableOf(it) }
                }
            }
        }
    }
}

fun parseIKEv2Endpoint(json: JSONMap): IKEv2Bean = IKEv2Bean().apply {
    name = json["tag"]?.toString().orEmpty()
    congestionControl = json["congestion_control"]?.toString().orEmpty()
    serverAddress = json["server"]?.toString().orEmpty()
    serverPort = json.getIntOrNull("server_port") ?: IKEv2Bean.DEFAULT_PORT
    localId = json["local_id"]?.toString().orEmpty()
    remoteId = json["remote_id"]?.toString().orEmpty()
    transport = json["transport"]?.toString().orEmpty()
    natTraversalPort = json.getIntOrNull("nat_traversal_port") ?: 0
    tcpFallback = json["tcp_fallback"].toString().toBoolean()
    tcpFallbackPort = json.getIntOrNull("tcp_fallback_port") ?: 0
    mtu = json.getIntOrNull("mtu") ?: 0
    postQuantum = json["post_quantum"]?.toString().orEmpty()

    preSharedKey = json["pre_shared_key"]?.toString().orEmpty()
    username = json["username"]?.toString().orEmpty()
    password = json["password"]?.toString().orEmpty()
    certificate = listable<String>(json["certificate"])?.joinToString("\n").orEmpty()
    clientCertificate = listable<String>(json["client_certificate"])?.joinToString("\n").orEmpty()
    clientKey = listable<String>(json["client_key"])?.joinToString("\n").orEmpty()

    val eapTls = json.getObject("eap_tls")
    if (eapTls != null) {
        eapTlsIdentity = eapTls["identity"]?.toString().orEmpty()
        eapTlsServerName = eapTls["server_name"]?.toString().orEmpty()
        eapTlsCertificate = listable<String>(eapTls["certificate"])?.joinToString("\n").orEmpty()
        eapTlsClientCertificate =
            listable<String>(eapTls["client_certificate"])?.joinToString("\n").orEmpty()
        eapTlsClientKey = listable<String>(eapTls["client_key"])?.joinToString("\n").orEmpty()
    }

    authType = when {
        eapTls != null -> IKEv2Bean.AUTH_EAP_TLS
        clientCertificate.isNotEmpty() || clientKey.isNotEmpty() -> IKEv2Bean.AUTH_CERT
        username.isNotEmpty() || password.isNotEmpty() -> IKEv2Bean.AUTH_PASSWORD
        else -> IKEv2Bean.AUTH_PSK
    }
}
