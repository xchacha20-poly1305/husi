package fr.husi.fmt.tuic

import fr.husi.fmt.parseBoxOutbound
import fr.husi.fmt.parseBoxTLS
import fr.husi.fmt.singbox.MemoryBytes
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundECHOptions
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.JSONMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.listByLineOrComma
import fr.husi.ktx.parseBoolean
import io.github.xchacha20_poly1305.kpuri.Url
import io.github.xchacha20_poly1305.kpuri.buildUrl

// https://github.com/daeuniverse/dae/discussions/182
fun parseTuic(link: String): TuicBean {
    val url = Url.parse(link)
    return TuicBean().apply {
        name = url.fragment.orEmpty()
        uuid = url.username.orEmpty()
        token = url.password.orEmpty()
        serverAddress = url.host.orEmpty()
        serverPort = url.port?.toIntOrNull() ?: 443

        sni = url.queryParameter("sni").orEmpty()
        congestionController = url.queryParameter("congestion_control").orEmpty()
        udpRelayMode = url.queryParameter("udp_relay_mode").orEmpty()
        alpn = url.queryParameter("alpn").orEmpty()
        allowInsecure = url.parseBoolean("allow_insecure")
        disableSNI = url.parseBoolean("disable_sni")
    }
}

fun TuicBean.toUri(): String = buildUrl("tuic") {
    username = uuid
    password = token
    host = serverAddress
    port = serverPort.toString()

    addQueryParameter("congestion_control", congestionController)
    var udpMode = udpRelayMode
    if (udpMode == "UDP over Stream") udpMode = "native"
    addQueryParameter("udp_relay_mode", udpMode)

    if (sni.isNotBlank()) addQueryParameter("sni", sni)
    if (alpn.isNotBlank()) addQueryParameter("alpn", alpn)
    if (allowInsecure) addQueryParameter("allow_insecure", "1")
    if (disableSNI) addQueryParameter("disable_sni", "1")
    if (name.isNotBlank()) fragment = name
}.toString()

fun buildSingBoxOutboundTuicBean(bean: TuicBean): SingBoxOptions.Outbound_TUICOptions {
    return SingBoxOptions.Outbound_TUICOptions().apply {
        type = SingBoxConstants.TYPE_TUIC
        server = bean.serverAddress
        server_port = bean.serverPort
        uuid = bean.uuid
        password = bean.token
        congestion_control = bean.congestionController
        if (bean.udpRelayMode == "UDP over Stream") {
            udp_over_stream = true
        } else {
            udp_relay_mode = bean.udpRelayMode
            udp_over_stream = false
        }
        zero_rtt_handshake = bean.zeroRTT
        if (bean.streamReceiveWindow > 0) {
            stream_receive_window = MemoryBytes(bean.streamReceiveWindow.toULong())
        }
        if (bean.connectionReceiveWindow > 0) {
            connection_receive_window = MemoryBytes(bean.connectionReceiveWindow.toULong())
        }
        bean.idleTimeout.blankAsNull()?.let { idle_timeout = it }
        bean.keepAlivePeriod.blankAsNull()?.let { keep_alive_period = it }
        if (bean.maxConcurrentStreams > 0) {
            max_concurrent_streams = bean.maxConcurrentStreams
        }
        if (bean.initialPacketSize > 0) {
            initial_packet_size = bean.initialPacketSize
        }
        if (bean.disablePathMtuDiscovery) disable_path_mtu_discovery = true
        tls = SingBoxOptions.OutboundTLSOptions().apply {
            if (bean.sni.isNotBlank()) {
                server_name = bean.sni
            }
            alpn = bean.alpn.blankAsNull()?.listByLineOrComma()?.toListable()
            certificate = bean.certificates.blankAsNull()?.lines()?.toListable()
            certificate_sha256 = bean.certificateSha256
                .blankAsNull()
                ?.lines()
                ?.toListable()
            certificate_public_key_sha256 = bean.certPublicKeySha256
                .blankAsNull()
                ?.lines()
                ?.toListable()
            client_certificate = bean.clientCert.blankAsNull()?.lines()?.toListable()
            client_key = bean.clientKey.blankAsNull()?.lines()?.toListable()
            if (bean.ech) {
                ech = OutboundECHOptions().apply {
                    enabled = true
                    config = bean.echConfig.blankAsNull()?.lines()?.toListable()
                    query_server_name = bean.echQueryServerName.blankAsNull()
                }
            }
            disable_sni = bean.disableSNI
            insecure = bean.allowInsecure
            enabled = true
        }
    }
}

@Suppress("UNCHECKED_CAST")
fun parseTuicOutbound(json: JSONMap): TuicBean = TuicBean().apply {
    parseBoxOutbound(json) { key, value ->
        when (key) {
            "uuid" -> uuid = value.toString()
            "password" -> token = value.toString()
            "congestion_control" -> congestionController = value.toString()
            "udp_relay_mode" -> udpRelayMode = value.toString()
            "zero_rtt_handshake" -> zeroRTT = value.toString().toBoolean()

            "udp_over_stream" -> if (value.toString().toBoolean()) {
                udpRelayMode = "UDP over Stream"
            }

            "tls" -> {
                val tlsField = value as? JSONMap ?: return@parseBoxOutbound
                val tls = parseBoxTLS(tlsField)

                sni = tls.server_name.orEmpty()
                allowInsecure = tls.insecure == true
                disableSNI = tls.disable_sni == true
                certificates = tls.certificate?.joinToString("\n").orEmpty()
                certificateSha256 = tls.certificate_sha256?.joinToString("\n").orEmpty()
                certPublicKeySha256 =
                    tls.certificate_public_key_sha256?.joinToString("\n").orEmpty()
                clientCert = tls.client_certificate?.joinToString("\n").orEmpty()
                clientKey = tls.client_key?.joinToString("\n").orEmpty()
                alpn = tls.alpn?.joinToString("\n").orEmpty()
                tls.ech?.let {
                    ech = it.enabled == true
                    echConfig = it.config?.joinToString("\n").orEmpty()
                    echQueryServerName = it.query_server_name.orEmpty()
                }
            }
        }
    }
}