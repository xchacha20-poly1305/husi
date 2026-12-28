@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.fmt.masque

import fr.husi.fmt.HttpVersion
import fr.husi.fmt.buildHeader
import fr.husi.fmt.listable
import fr.husi.fmt.parseBoxOutbound
import fr.husi.fmt.parseBoxTLS
import fr.husi.fmt.parseHeader
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.TLSFragment
import fr.husi.fmt.singbox.toListable
import fr.husi.fmt.singbox.toListableMap
import fr.husi.ktx.JSONMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.listByLineOrComma

internal const val MASQUE_WARP_PROTOCOL = "cf-connect-ip"
internal const val MASQUE_WARP_PATH = "/"
internal const val MASQUE_WARP_CONNECT_HOST = "cloudflareaccess.com"
internal const val MASQUE_WARP_SNI = "consumer-masque.cloudflareclient.com"
internal const val MASQUE_HTTP2_CONNECT_MODE_PLAIN = "plain"

private const val HEADER_HOST = "Host"
private const val HEADER_CF_CONNECT_PROTO = "cf-connect-proto"
private const val HEADER_PQ_ENABLED = "pq-enabled"
private const val HEADER_PQ_ENABLED_FALSE = "false"

fun buildSingBoxEndpointMASQUEBean(bean: MASQUEBean): SingBoxOptions.Endpoint_MASQUEClientOptions {
    return SingBoxOptions.Endpoint_MASQUEClientOptions().apply {
        type = SingBoxConstants.TYPE_MASQUE_CLIENT
        congestion_control = bean.congestionControl.blankAsNull()
        server = bean.serverAddress
        server_port = bean.serverPort
        username = bean.username.blankAsNull()
        password = bean.password.blankAsNull()
        val builtHeaders = bean.headers.blankAsNull()?.let { buildHeader(it).toMutableMap() }
            ?: LinkedHashMap()
        if (bean.warp) {
            protocol = MASQUE_WARP_PROTOCOL
            path = bean.path.blankAsNull() ?: MASQUE_WARP_PATH
            http2_connect_mode = MASQUE_HTTP2_CONNECT_MODE_PLAIN
            disable_capsule_context_id = true
            putHeaderIfAbsent(builtHeaders, HEADER_HOST, MASQUE_WARP_CONNECT_HOST)
            putHeaderIfAbsent(builtHeaders, HEADER_CF_CONNECT_PROTO, MASQUE_WARP_PROTOCOL)
            putHeaderIfAbsent(builtHeaders, HEADER_PQ_ENABLED, HEADER_PQ_ENABLED_FALSE)
        } else {
            path = bean.path.blankAsNull()
        }
        headers = builtHeaders.takeIf { it.isNotEmpty() }?.toListableMap()
        version = bean.httpVersion
        disable_version_fallback = bean.disableVersionFallback
        connection_rotation_interval = bean.connectionRotationInterval
            .takeIf { bean.httpVersion != HttpVersion.HTTP_1 }
            ?.blankAsNull()
        address = bean.localAddress.blankAsNull()?.listByLineOrComma()?.toListable()
        mtu = bean.mtu
        if (bean.enableTLS) {
            tls = SingBoxOptions.OutboundTLSOptions().apply {
                enabled = true
                server_name = bean.serverName.blankAsNull()
                    ?: ifOrNull(bean.warp) { MASQUE_WARP_SNI }
                if (bean.allowInsecure) insecure = true
                if (bean.disableSNI) disable_sni = true
                alpn = bean.alpn.blankAsNull()?.listByLineOrComma()?.toListable()
                certificate = bean.certificates.blankAsNull()?.lines()?.toListable()
                client_certificate = bean.clientCert.blankAsNull()?.lines()?.toListable()
                client_key = bean.clientKey.blankAsNull()?.lines()?.toListable()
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
}

@Suppress("UNCHECKED_CAST")
fun parseMASQUEEndpoint(json: JSONMap): MASQUEBean = MASQUEBean().apply {
    enableTLS = false
    var parsedHeaders: MutableMap<String, MutableList<String>>? = null
    parseBoxOutbound(json) { key, value ->
        when (key) {
            "congestion_control" -> congestionControl = value.toString()
            "username" -> username = value.toString()
            "password" -> password = value.toString()
            "protocol" -> if (value.toString() == MASQUE_WARP_PROTOCOL) {
                warp = true
            }
            "path" -> path = value.toString()
            "headers" -> (value as? Map<*, *>)?.let {
                parsedHeaders = parseHeader(it).toMutableMap()
            }

            "version" -> httpVersion = masqueHttpVersion(value)
            "disable_version_fallback" -> disableVersionFallback = value.toString().toBoolean()
            "connection_rotation_interval" -> connectionRotationInterval = value.toString()
            "http2_connect_mode" -> if (value.toString() == MASQUE_HTTP2_CONNECT_MODE_PLAIN) {
                warp = true
            }

            "disable_capsule_context_id" -> if (value.toString().toBoolean()) {
                warp = true
            }

            "address" -> localAddress = listable<String>(value)?.joinToString("\n").orEmpty()
            "mtu" -> value.toString().toIntOrNull()?.let { mtu = it }

            "tls" -> {
                val tlsField = value as? JSONMap ?: return@parseBoxOutbound
                val tls = parseBoxTLS(tlsField)
                if (tls.enabled != true) return@parseBoxOutbound

                enableTLS = true
                serverName = tls.server_name.orEmpty()
                allowInsecure = tls.insecure == true
                disableSNI = tls.disable_sni == true
                alpn = tls.alpn?.joinToString(",").orEmpty()
                certificates = tls.certificate?.joinToString("\n").orEmpty()
                clientCert = tls.client_certificate?.joinToString("\n").orEmpty()
                clientKey = tls.client_key?.joinToString("\n").orEmpty()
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
    if (warp) {
        if (path == MASQUE_WARP_PATH) {
            path = ""
        }
        if (serverName == MASQUE_WARP_SNI) {
            serverName = ""
        }
        parsedHeaders?.let { headerMap ->
            removeDefaultHeader(headerMap, HEADER_HOST.lowercase(), MASQUE_WARP_CONNECT_HOST)
            removeDefaultHeader(headerMap, HEADER_CF_CONNECT_PROTO, MASQUE_WARP_PROTOCOL)
            removeDefaultHeader(headerMap, HEADER_PQ_ENABLED, HEADER_PQ_ENABLED_FALSE)
        }
    }
    parsedHeaders?.takeIf { it.isNotEmpty() }?.let { headerMap ->
        headers = headerMap.map { (key, value) ->
            key + ":" + value.joinToString(",")
        }.joinToString("\n")
    }
}

private fun putHeaderIfAbsent(
    headers: MutableMap<String, MutableList<String>>,
    name: String,
    value: String,
) {
    if (headers.keys.none { it.equals(name, ignoreCase = true) }) {
        headers[name] = mutableListOf(value)
    }
}

private fun removeDefaultHeader(
    headers: MutableMap<String, MutableList<String>>,
    key: String,
    defaultValue: String,
) {
    if (headers[key] == listOf(defaultValue)) {
        headers.remove(key)
    }
}

private fun masqueHttpVersion(value: Any): Int {
    val parsed = value.toString().toIntOrNull() ?: 0
    return if (HttpVersion.isValid(parsed)) parsed else HttpVersion.HTTP_3
}
