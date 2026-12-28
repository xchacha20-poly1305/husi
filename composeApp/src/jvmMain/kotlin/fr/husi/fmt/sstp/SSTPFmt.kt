package fr.husi.fmt.sstp

import fr.husi.fmt.listable
import fr.husi.fmt.parseBoxOutbound
import fr.husi.fmt.parseBoxTLS
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.TLSFragment
import fr.husi.fmt.singbox.listableOf
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.JSONMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.getBool
import fr.husi.ktx.listByLineOrComma

fun buildSingBoxEndpointSSTPBean(bean: SSTPBean): SingBoxOptions.Endpoint_SSTPClientOptions {
    val methods = bean.parsedAuthMethods()
    return SingBoxOptions.Endpoint_SSTPClientOptions().apply {
        type = SingBoxConstants.TYPE_SSTP_CLIENT
        congestion_control = bean.congestionControl.blankAsNull()
        server = bean.serverAddress
        server_port = bean.serverPort.takeIf { it > 0 }
        host = bean.host.blankAsNull()
        mtu = bean.mtu.takeIf { it > 0 }
        auth_methods = methods.takeIf { it.isNotEmpty() }?.toListable()
        if (bean.mppe) mppe = true
        if (SSTPBean.needsCredentials(methods)) {
            username = bean.username.blankAsNull()
            password = bean.password.blankAsNull()
        }
        if (SSTPBean.needsEapIdentity(methods)) {
            identity = bean.identity.blankAsNull()
        }

        tls = SingBoxOptions.OutboundTLSOptions().apply {
            enabled = true
            server_name = bean.serverName.blankAsNull()
            if (bean.allowInsecure) insecure = true
            if (bean.disableSNI) disable_sni = true
            alpn = bean.alpn.blankAsNull()?.listByLineOrComma()?.toListable()
            certificate = bean.certificates.blankAsNull()?.lines()?.toListable()
            client_certificate = bean.clientCert.blankAsNull()?.lines()?.toListable()
            client_key = bean.clientKey.blankAsNull()?.lines()?.toListable()
            certificate_sha256 =
                bean.certificateSha256.blankAsNull()?.lines()?.toListable()
            certificate_public_key_sha256 =
                bean.certPublicKeySha256.blankAsNull()?.lines()?.toListable()
            bean.utlsFingerprint.blankAsNull()?.let {
                utls = SingBoxOptions.OutboundUTLSOptions().apply {
                    enabled = true
                    fingerprint = it
                }
            }
            fragment = bean.tlsFragment.blankAsNull()?.let(::TLSFragment)
            if (bean.tlsFragment == SingBoxConstants.TLS_FRAGMENT_SEGMENT) {
                fragment_fallback_delay = bean.tlsFragmentFallbackDelay.blankAsNull()
            }
            bean.tlsSpoof.blankAsNull()?.let {
                spoof = it
                spoof_method = bean.tlsSpoofMethod.blankAsNull()
            }
            if (bean.ech) {
                ech = SingBoxOptions.OutboundECHOptions().apply {
                    enabled = true
                    config = bean.echConfig.blankAsNull()?.lines()?.toListable()
                    query_server_name = bean.echQueryServerName.blankAsNull()
                }
            }
        }

        if (bean.shouldShowEapTls() && bean.hasEapTlsFields()) {
            eap_tls = SingBoxOptions.SSTPClientEAPTLSOptions().apply {
                server_name = bean.eapTlsServerName.blankAsNull()
                if (bean.eapTlsInsecure) insecure = true
                certificate = bean.eapTlsCertificate.blankAsNull()?.let { listableOf(it) }
                client_certificate = bean.eapTlsClientCertificate
                    .blankAsNull()
                    ?.let { listableOf(it) }
                client_key = bean.eapTlsClientKey.blankAsNull()?.let { listableOf(it) }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
fun parseSSTPEndpoint(json: JSONMap): SSTPBean = SSTPBean().apply {
    parseBoxOutbound(json) { key, value ->
        when (key) {
            "congestion_control" -> congestionControl = value.toString()
            "host" -> host = value.toString()
            "mtu" -> value.toString().toIntOrNull()?.let { mtu = it }
            "auth_methods" -> authMethods = listable<String>(value)?.joinToString(",").orEmpty()
            "mppe" -> mppe = value.toString().toBoolean()
            "username" -> username = value.toString()
            "password" -> password = value.toString()
            "identity" -> identity = value.toString()
            "eap_tls" -> {
                val eapTls = value as? JSONMap ?: return@parseBoxOutbound
                eapTlsServerName = eapTls["server_name"]?.toString().orEmpty()
                eapTlsInsecure = eapTls.getBool("insecure") == true
                eapTlsCertificate =
                    listable<String>(eapTls["certificate"])?.joinToString("\n").orEmpty()
                eapTlsClientCertificate =
                    listable<String>(eapTls["client_certificate"])?.joinToString("\n").orEmpty()
                eapTlsClientKey =
                    listable<String>(eapTls["client_key"])?.joinToString("\n").orEmpty()
            }

            "tls" -> {
                val tlsField = value as? JSONMap ?: return@parseBoxOutbound
                val tls = parseBoxTLS(tlsField)
                serverName = tls.server_name.orEmpty()
                allowInsecure = tls.insecure == true
                disableSNI = tls.disable_sni == true
                alpn = tls.alpn?.joinToString(",").orEmpty()
                certificates = tls.certificate?.joinToString("\n").orEmpty()
                clientCert = tls.client_certificate?.joinToString("\n").orEmpty()
                clientKey = tls.client_key?.joinToString("\n").orEmpty()
                certificateSha256 = tls.certificate_sha256?.joinToString("\n").orEmpty()
                certPublicKeySha256 =
                    tls.certificate_public_key_sha256?.joinToString("\n").orEmpty()
                utlsFingerprint = tls.utls?.fingerprint.orEmpty()
                tlsFragment = tls.fragment?.method.orEmpty()
                tlsFragmentFallbackDelay = tls.fragment_fallback_delay.orEmpty()
                tlsSpoof = tls.spoof.orEmpty()
                tlsSpoofMethod = tls.spoof_method.orEmpty()
                tls.ech?.let {
                    ech = it.enabled == true
                    it.config?.joinToString("\n")?.let { config ->
                        echConfig = config
                    }
                    echQueryServerName = it.query_server_name.orEmpty()
                }
            }
        }
    }
}
