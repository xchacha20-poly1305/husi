package fr.husi.fmt.anytls

import fr.husi.fmt.parseBoxOutbound
import fr.husi.fmt.parseBoxTLS
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.TLSFragment
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.JSONMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.listByLineOrComma
import io.github.xchacha20_poly1305.kpuri.Url
import io.github.xchacha20_poly1305.kpuri.buildUrl

/** https://github.com/anytls/anytls-go/blob/main/docs/uri_scheme.md */
fun parseAnyTLS(link: String): AnyTLSBean = AnyTLSBean().apply {
    val url = Url.parse(link)

    name = url.fragment.orEmpty()
    serverAddress = url.host.orEmpty()
    serverPort = url.port?.toIntOrNull() ?: 443
    password = url.username.orEmpty()
    serverName = url.queryParameter("sni").orEmpty()
    allowInsecure = url.queryParameter("insecure") == "1"
}

fun AnyTLSBean.toUri(): String = buildUrl("anytls") {
    host = serverAddress
    if (serverPort in 1..65535) {
        port = serverPort.toString()
    }

    this@toUri.password.blankAsNull()?.let { username = it }
    serverName.blankAsNull()?.let { addQueryParameter("sni", it) }
    if (allowInsecure) {
        addQueryParameter("insecure", "1")
    }

    name.blankAsNull()?.let { fragment = it }
}.toString()

fun buildSingBoxOutboundAnyTLSBean(bean: AnyTLSBean): SingBoxOptions.Outbound_AnyTLSOptions {
    return SingBoxOptions.Outbound_AnyTLSOptions().apply {
        type = SingBoxConstants.TYPE_ANYTLS
        server = bean.serverAddress
        server_port = bean.serverPort
        password = bean.password
        idle_session_check_interval = bean.idleSessionCheckInterval.blankAsNull()
        idle_session_timeout = bean.idleSessionTimeout.blankAsNull()
        min_idle_session = bean.minIdleSession.takeIf { it > 0 }
        /*if (bean.disableReuse) {
            disable_reuse = true
        }*/
        client_metadata = bean.clientMetadata.blankAsNull()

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
    }
}

@Suppress("UNCHECKED_CAST")
fun parseAnyTLSOutbound(json: JSONMap): AnyTLSBean = AnyTLSBean().apply {
    parseBoxOutbound(json) { key, value ->
        when (key) {
            "password" -> password = value.toString()
            "idle_session_check_interval" -> idleSessionCheckInterval = value.toString()
            "idle_session_timeout" -> idleSessionTimeout = value.toString()
            "min_idle_session" -> value.toString().toIntOrNull()?.let {
                minIdleSession = it
            }

            "disable_reuse" -> {
                val _ = value.toString().toBoolean() // XXX
            }
            "client_metadata" -> clientMetadata = value.toString()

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
                    it.config?.joinToString("\n")?.let {
                        echConfig = it
                    }
                    echQueryServerName = it.query_server_name.orEmpty()
                }
            }
        }
    }
}