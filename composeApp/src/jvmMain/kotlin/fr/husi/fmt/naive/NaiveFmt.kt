@file:Suppress("UNCHECKED_CAST")

package fr.husi.fmt.naive

import fr.husi.database.DataStore
import fr.husi.database.preference.getBlocking
import fr.husi.fmt.LOCALHOST4
import fr.husi.fmt.buildHeader
import fr.husi.fmt.parseBoxOutbound
import fr.husi.fmt.parseBoxTLS
import fr.husi.fmt.parseBoxUot
import fr.husi.fmt.parseHeader
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.toListable
import fr.husi.fmt.singbox.toListableMap
import fr.husi.ktx.JSONMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.isIpAddress
import fr.husi.ktx.queryParameterNotBlank
import fr.husi.ktx.toJsonStringKxs
import fr.husi.ktx.unUrlSafe
import fr.husi.ktx.wrapIPV6Host
import io.github.xchacha20_poly1305.kpuri.Url
import io.github.xchacha20_poly1305.kpuri.buildUrl
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

fun parseNaive(link: String): NaiveBean {
    val url = Url.parse(link)
    return NaiveBean().also {
        it.proto = url.scheme.orEmpty().substringAfter("+").substringBefore(":")
    }.apply {
        serverAddress = url.host.orEmpty()
        serverPort = url.port?.toIntOrNull() ?: 443
        username = url.username.orEmpty()
        password = url.password.orEmpty()
        sni = url.queryParameter("sni").orEmpty()
        extraHeaders = url.queryParameterNotBlank("extra-headers")
            ?.unUrlSafe()
            ?.replace("\r\n", "\n")
            .orEmpty()
        insecureConcurrency = url.queryParameterNotBlank("insecure-concurrency")?.toIntOrNull() ?: 0
        name = url.fragment.orEmpty()
        initializeDefaultValues()
    }
}

fun NaiveBean.toUri(): String = buildUrl("naive+$proto") {
    host = serverAddress
    port = serverPort.toString()
    this@toUri.username.blankAsNull()?.let { username = it }
    this@toUri.password.blankAsNull()?.let { password = it }
    if (sni.isNotBlank()) {
        addQueryParameter("sni", sni)
    }
    if (extraHeaders.isNotBlank()) {
        addQueryParameter("extra-headers", extraHeaders)
    }
    if (name.isNotBlank()) {
        fragment = name
    }
    if (insecureConcurrency > 0) {
        addQueryParameter("insecure-concurrency", "$insecureConcurrency")
    }
}.toString()

private fun NaiveBean.proxyUri(proxyHost: String): String = buildUrl(proto) {
    host = proxyHost
    port = finalPort.toString()
    this@proxyUri.username.blankAsNull()?.let { username = it }
    this@proxyUri.password.blankAsNull()?.let { password = it }
}.toString()

fun NaiveBean.buildNaiveConfig(): String {
    // Chromium verifies TLS against the proxy host, so keep the server name there
    // and resolve it to the address ConfigBuilder assigned, usually a mapping inbound.
    val serverName = sni.blankAsNull() ?: serverAddress.takeUnless { it.isIpAddress() }
    val hostResolverRules = serverName?.let { "MAP $it ${finalAddress.wrapIPV6Host()}" }

    return buildJsonObject {
        hostResolverRules?.let { put("host-resolver-rules", it) }
        put("listen", "socks://{{listen_addr}}")
        val proxy = proxyUri(serverName ?: finalAddress).replace(",", "%2C")
        put("proxy", if (finalPort == 0) proxy.substringBeforeLast(':') + ":{{final_port}}" else proxy)
        extraHeaders.blankAsNull()?.let { put("extra-headers", it.split("\n").joinToString("\r\n")) }
        if (DataStore.logLevel.getBlocking() > 0) put("log", "")
        insecureConcurrency.takeIf { it > 0 }?.let { put("insecure-concurrency", it) }
        tunnelTimeout.takeIf { it > 0 }?.let { put("tunnel-timeout", it) }
        idleTimeout.takeIf { it > 0 }?.let { put("idle-timeout", it) }
        put("no-post-quantum", noPostQuantum)
    }.toJsonStringKxs()
}

fun buildSingBoxOutboundNaiveBean(bean: NaiveBean): SingBoxOptions.Outbound_NaiveOptions {
    return SingBoxOptions.Outbound_NaiveOptions().apply {
        type = SingBoxConstants.TYPE_NAIVE
        server = bean.serverAddress
        server_port = bean.serverPort
        username = bean.username
        password = bean.password
        if (bean.proto == "quic") {
            quic = true
            quic_congestion_control = bean.quicCongestionControl.blankAsNull()
        }
        extra_headers = bean.extraHeaders.blankAsNull()?.let(::buildHeader)?.toListableMap()
        bean.insecureConcurrency.takeIf { it > 0 }?.let {
            insecure_concurrency = it
        }
        tls = SingBoxOptions.OutboundTLSOptions().apply {
            enabled = true
            server_name = bean.sni

            if (bean.enableEch) SingBoxOptions.OutboundECHOptions().apply {
                enabled = true
                config = bean.echConfig.blankAsNull()?.lines()?.toListable()
                query_server_name = bean.echQueryServerName.blankAsNull()
            }
        }
    }
}

fun parseNaiveOutbound(json: JSONMap): NaiveBean = NaiveBean().apply {
    parseBoxOutbound(json) { key, value ->
        when (key) {
            "username" -> username = value.toString()
            "password" -> password = value.toString()
            "insecure_concurrency" -> value.toString().toIntOrNull()?.let {
                insecureConcurrency = it
            }

            "udp_over_tcp" -> udpOverTcp = parseBoxUot(value)
            "quic" -> if (value.toString().toBoolean()) proto = "quic"
            "quic_congestion_control" -> quicCongestionControl = value.toString()

            "extra_headers" -> (value as? JSONMap)?.let(::parseHeader)?.let {
                extraHeaders = it.mapNotNull { entry ->
                    entry.value.firstOrNull()?.let { value ->
                        entry.key + ":" + value
                    }
                }.joinToString("\n")
            }

            "tls" -> (value as? JSONMap)?.let(::parseBoxTLS)?.let { tlsField ->
                sni = tlsField.server_name.orEmpty()
                tlsField.ech?.let { echField ->
                    enableEch = echField.enabled == true
                    echConfig = echField.config?.joinToString("\n").orEmpty()
                    echQueryServerName = echField.query_server_name.orEmpty()
                }
            }
        }
    }
}
