@file:Suppress("UNCHECKED_CAST")

package fr.husi.fmt.v2ray

import fr.husi.fmt.HttpVersion
import fr.husi.fmt.buildHeader
import fr.husi.fmt.buildSingBoxMux
import fr.husi.fmt.http.HttpBean
import fr.husi.fmt.http.buildRequestTarget
import fr.husi.fmt.listable
import fr.husi.fmt.parseBoxOutbound
import fr.husi.fmt.parseBoxTLS
import fr.husi.fmt.parseHeader
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxConstants.TRANSPORT_GRPC
import fr.husi.fmt.singbox.SingBoxConstants.TRANSPORT_HTTP
import fr.husi.fmt.singbox.SingBoxConstants.TRANSPORT_HTTPUPGRADE
import fr.husi.fmt.singbox.SingBoxConstants.TRANSPORT_QUIC
import fr.husi.fmt.singbox.SingBoxConstants.TRANSPORT_WS
import fr.husi.fmt.singbox.SingBoxOptions.Outbound
import fr.husi.fmt.singbox.SingBoxOptions.OutboundECHOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundRealityOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundTLSOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundUTLSOptions
import fr.husi.fmt.singbox.SingBoxOptions.Outbound_HTTPOptions
import fr.husi.fmt.singbox.SingBoxOptions.Outbound_TrojanOptions
import fr.husi.fmt.singbox.SingBoxOptions.Outbound_VLESSOptions
import fr.husi.fmt.singbox.SingBoxOptions.Outbound_VMessOptions
import fr.husi.fmt.singbox.SingBoxOptions.V2RayTransportOptions
import fr.husi.fmt.singbox.SingBoxOptions.V2RayTransportOptions_V2RayGRPCOptions
import fr.husi.fmt.singbox.SingBoxOptions.V2RayTransportOptions_V2RayHTTPOptions
import fr.husi.fmt.singbox.SingBoxOptions.V2RayTransportOptions_V2RayHTTPUpgradeOptions
import fr.husi.fmt.singbox.SingBoxOptions.V2RayTransportOptions_V2RayQUICOptions
import fr.husi.fmt.singbox.SingBoxOptions.V2RayTransportOptions_V2RayWebsocketOptions
import fr.husi.fmt.singbox.TLSFragment
import fr.husi.fmt.singbox.toListable
import fr.husi.fmt.singbox.toListableMap
import fr.husi.fmt.toECHOneLine
import fr.husi.fmt.toECHPem
import fr.husi.fmt.trojan.TrojanBean
import fr.husi.ktx.JSONMap
import fr.husi.ktx.Logs
import fr.husi.ktx.b64Decode
import fr.husi.ktx.b64DecodeToString
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.kxs
import fr.husi.ktx.listByLineOrComma
import fr.husi.ktx.queryParameterNotBlank
import fr.husi.ktx.readableMessage
import fr.husi.ktx.toJsonObjectKxs
import fr.husi.net.HttpMethod
import io.github.xchacha20_poly1305.kpuri.Url
import io.github.xchacha20_poly1305.kpuri.buildUrl
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

private const val DEFAULT_WS_MAX_EARLY_DATA = 2048
private const val DEFAULT_WS_EARLY_DATA_HEADER = "Sec-WebSocket-Protocol"

/**
 * A legacy but still be used widely and be updated continually format.
 * @see <a href="https://github.com/2dust/v2rayN/wiki/Description-of-VMess-share-link">Description of VMess share link</a>
 */
@Serializable
data class V2rayNVMessShare(
    var v: String = "",
    var ps: String = "",
    var add: String = "",
    var port: JsonPrimitive = JsonPrimitive(""),
    var id: String = "",
    var aid: JsonPrimitive = JsonPrimitive("0"),
    var scy: String = "",
    var net: String = "",
    var type: String = "",
    var host: String = "",
    var path: String = "",
    var tls: String = "",
    var sni: String = "",
    var alpn: String = "",
    var fp: String = "",
    var insecure: String = "",
)

fun StandardV2RayBean.setTLS(boolean: Boolean) {
    security = if (boolean) "tls" else ""
}

fun StandardV2RayBean.shouldMux(): Boolean = serverMux && when (v2rayTransport) {
    "http" -> isTLS
    "quic", "grpc" -> false
    else -> true
}

fun parseV2Ray(rawUrl: String): StandardV2RayBean {
    // Try parse stupid formats first

    if (!rawUrl.contains("?")) {
        try {
            return parseV2RayN(rawUrl)
        } catch (e: Exception) {
            Logs.i("try v2rayN: " + e.readableMessage)
        }
    }

    val url = Url.parse(rawUrl)
    val bean = if (url.scheme == "vmess") {
        VMessBean()
    } else {
        VLESSBean()
    }
    bean.parseDuckSoft(url)

    return bean
}

private fun StandardV2RayBean.parseDuckSoftTlsQueries(url: Url) {
    sni = url.queryParameterNotBlank("sni") ?: url.queryParameterNotBlank("host") ?: ""
    alpn = url.queryParameter("alpn").orEmpty()
    certificates = url.queryParameter("cert").orEmpty()
    realityPublicKey = url.queryParameter("pbk").orEmpty()
    realityShortID = url.queryParameter("sid").orEmpty()

    url.queryParameterNotBlank("ech")?.let {
        ech = true

        if (it.contains("://")) {
            echQueryServerName = it.substringBefore("://", "").substringBefore("+", "")
        } else {
            val _ = runCatching {
                if (it.b64Decode().isNotEmpty()) {
                    echConfig = it.toECHPem()
                }
            }
        }
    }
}

// https://github.com/XTLS/Xray-core/discussions/716
fun StandardV2RayBean.parseDuckSoft(url: Url) {
    serverAddress = url.host.orEmpty()
    serverPort = url.port?.toIntOrNull() ?: 443
    name = url.fragment.orEmpty()

    if (this is TrojanBean) {
        password = url.username.orEmpty()
    } else {
        uuid = url.username.orEmpty()
    }

    v2rayTransport = url.queryParameter("type").orEmpty()
    if (v2rayTransport == "h2" || url.queryParameter("headerType") == "http") {
        v2rayTransport = "http"
    }

    security = url.queryParameter("security").orEmpty()
    when (security) {
        "tls", "reality" -> {
            security = "tls"
            parseDuckSoftTlsQueries(url)
        }

        "" -> if (this is TrojanBean) {
            // The end users who use edge tunnel requires using VLESS without TLS.
            // Fortunately, they didn't pollute trojan's ecosystem.
            // And this standard force trojan's link to use TLS.
            // https://github.com/p4gefau1t/trojan-go/issues/132
            security = "tls"
            parseDuckSoftTlsQueries(url)
        }
    }

    when (v2rayTransport) {
        "", "tcp" -> {}

        "http" -> {
            host = url.queryParameter("host").orEmpty()
            path = url.queryParameter("path").orEmpty()
        }

        "ws" -> {
            host = url.queryParameter("host").orEmpty()
            path = url.queryParameter("path").orEmpty()
            url.queryParameterNotBlank("ed")?.let { ed ->
                wsMaxEarlyData = ed.toIntOrNull() ?: DEFAULT_WS_MAX_EARLY_DATA
                earlyDataHeaderName = url.queryParameterNotBlank("eh")
                    ?: DEFAULT_WS_EARLY_DATA_HEADER
            }
        }

        "grpc" -> {
            path = url.queryParameter("serviceName").orEmpty()
        }

        "httpupgrade" -> {
            host = url.queryParameter("host").orEmpty()
            path = url.queryParameter("path").orEmpty()
        }
    }

    when (this) {
        is VMessBean -> {
            encryption = url.queryParameter("encryption").orEmpty()
        }

        is VLESSBean -> {
            encryption = url.queryParameter("encryption").orEmpty()
            flow = url.queryParameterNotBlank("flow")?.removeSuffix("-udp443").orEmpty()
        }
    }

    utlsFingerprint = url.queryParameter("fp").orEmpty()
}

// SagerNet's
// Do not support some format and then throw exception
fun parseV2RayN(link: String): VMessBean {
    val result = link.substringAfter("vmess://").b64DecodeToString()
    if (result.contains("= vmess")) {
        return parseCsvVMess(result)
    }
    val bean = VMessBean()
    val vmessData = kxs.decodeFromString<V2rayNVMessShare>(result)

    // Although V2rayNVMessShare fields are non-null, decoding may still yield empty values
    @Suppress("UselessCallOnNotNull")
    if (vmessData.add.isNullOrEmpty()
        || vmessData.port.content.isBlank()
        || vmessData.id.isNullOrBlank()
        || vmessData.net.isNullOrBlank()
    ) {
        throw Exception("invalid VmessQRCode")
    }

    bean.name = vmessData.ps
    bean.serverAddress = vmessData.add
    bean.serverPort = vmessData.port.content.toIntOrNull() ?: 10086
    bean.encryption = vmessData.scy
    bean.uuid = vmessData.id
    bean.alterId = vmessData.aid.content.toIntOrNull() ?: 0
    bean.v2rayTransport = vmessData.net
    bean.host = vmessData.host
    bean.path = vmessData.path
    val headerType = vmessData.type

    when (bean.v2rayTransport) {
        "", "tcp" -> {
            if (headerType == "http") {
                bean.v2rayTransport = "http"
            }
        }
    }
    when (vmessData.tls) {
        "tls", "reality" -> {
            bean.security = "tls"
            bean.sni = vmessData.sni
            if (bean.sni.isBlank()) bean.sni = bean.host
            bean.alpn = vmessData.alpn
            bean.utlsFingerprint = vmessData.fp
            bean.allowInsecure = vmessData.insecure == "1"
        }
    }

    return bean
}

private fun parseCsvVMess(csv: String): VMessBean {

    val args = csv.split(",")

    val bean = VMessBean()

    bean.serverAddress = args[1]
    bean.serverPort = args[2].toInt()
    bean.encryption = args[3]
    bean.uuid = args[4].replace("\"", "")

    args.subList(5, args.size).forEach {

        when {
            it == "over-tls=true" -> bean.security = "tls"
            it.startsWith("tls-host=") -> bean.host = it.substringAfter("=")
            it.startsWith("obfs=") -> bean.v2rayTransport = it.substringAfter("=")
            it.startsWith("obfs-path=") || it.contains("Host:") -> {
                val _ = runCatching {
                    bean.path = it.substringAfter("obfs-path=\"").substringBefore("\"obfs")
                }
                val _ = runCatching {
                    bean.host = it.substringAfter("Host:").substringBefore("[")
                }
            }

        }

    }

    return bean

}

fun StandardV2RayBean.toUriVMessVLESSTrojan(): String {
    // The builder below has its own `host`, `path` and `fragment`, so bean fields are read through `bean`.
    val bean = this
    val protocol = when (bean) {
        is TrojanBean -> "trojan"
        is VMessBean -> "vmess"
        is VLESSBean -> "vless"
        else -> error("impossible")
    }

    // ducksoft fmt
    return buildUrl(protocol) {
        username = if (bean is TrojanBean) {
            bean.password
        } else {
            bean.uuid
        }
        host = bean.serverAddress
        port = bean.serverPort.toString()
        // In standard 4.2.1:
        // > 当前的取值必须为 tcp、kcp、ws、http、grpc、httpupgrade、xhttp 其中之一，
        val transport = bean.v2rayTransport.blankAsNull() ?: "tcp"
        addQueryParameter("type", transport)

        when (bean) {
            is VLESSBean -> {
                addQueryParameter("flow", bean.flow)
                addQueryParameter("encryption", bean.encryption)
            }

            is VMessBean -> {
                addQueryParameter("encryption", bean.encryption)
            }
        }

        when (bean.v2rayTransport) {
            "", "tcp" -> {}
            "ws", "http", "httpupgrade" -> {
                if (bean.host.isNotBlank()) {
                    addQueryParameter("host", bean.host)
                }
                if (bean.path.isNotBlank()) {
                    addQueryParameter("path", bean.path)
                }
                if (bean.v2rayTransport == "ws") {
                    if (bean.wsMaxEarlyData > 0) {
                        setQueryParameter("ed", "${bean.wsMaxEarlyData}")
                        if (bean.earlyDataHeaderName.isNotBlank()) {
                            setQueryParameter("eh", bean.earlyDataHeaderName)
                        }
                    }
                } else if (bean.v2rayTransport == "http" && !bean.isTLS) {
                    setQueryParameter("type", "tcp")
                    addQueryParameter("headerType", "http")
                }
            }

            "grpc" -> {
                if (bean.path.isNotBlank()) {
                    setQueryParameter("serviceName", bean.path)
                }
            }
        }

        if (bean.security.isNotBlank() && bean.security != "none") {
            addQueryParameter("security", bean.security)
            when (bean.security) {
                "tls" -> {
                    if (bean.sni.isNotBlank()) {
                        addQueryParameter("sni", bean.sni)
                    }
                    if (bean.alpn.isNotBlank()) {
                        addQueryParameter("alpn", bean.alpn.replace("\n", ","))
                    }
                    if (bean.certificates.isNotBlank()) {
                        addQueryParameter("cert", bean.certificates)
                    }
                    if (bean.allowInsecure) {
                        addQueryParameter("allowInsecure", "1")
                    }
                    if (bean.utlsFingerprint.isNotBlank()) {
                        addQueryParameter("fp", bean.utlsFingerprint)
                    }
                    if (bean.realityPublicKey.isNotBlank()) {
                        setQueryParameter("security", "reality")
                        addQueryParameter("pbk", bean.realityPublicKey)
                        addQueryParameter("sid", bean.realityShortID)
                    }
                    // Xray requires a DNS server in ECH field, which is coupling.
                    // We don't set a hard-coded DNS server here. 😅
                    if (bean.ech) bean.echConfig.blankAsNull()?.let {
                        setQueryParameter("ech", it.toECHOneLine())
                    }
                }
            }
        }

        if (bean.name.isNotBlank()) {
            fragment = bean.name
        }
    }.toString()
}

fun buildSingBoxOutboundStreamSettings(bean: StandardV2RayBean): V2RayTransportOptions? {
    when (bean.v2rayTransport) {
        "", "tcp" -> {
            return null
        }

        "ws" -> {
            return V2RayTransportOptions_V2RayWebsocketOptions().apply {
                type = TRANSPORT_WS
                headers = bean.headers.blankAsNull()?.let(::buildHeader)?.toListableMap()
                    ?: mutableMapOf()

                if (bean.host.isNotBlank()) {
                    headers!!["Host"] = bean.host.listByLineOrComma().toListable()
                }

                runCatching {
                    Url.parseReference(bean.path)
                }.onSuccess { pathURL ->
                    val pathBuilder = pathURL.newBuilder()
                    pathURL.queryParameterNotBlank("ed")?.toIntOrNull()?.let { maxEarlyData ->
                        max_early_data = maxEarlyData
                        pathBuilder.removeQueryParameter("ed")
                    }
                    pathURL.queryParameterNotBlank("eh")?.let { headerName ->
                        early_data_header_name = headerName
                        pathBuilder.removeQueryParameter("eh")
                    }
                    path = pathBuilder.build().toString()
                }.onFailure {
                    path = bean.path
                }

                if (bean.wsMaxEarlyData > 0) {
                    max_early_data = bean.wsMaxEarlyData
                }

                if (bean.earlyDataHeaderName.isNotBlank()) {
                    early_data_header_name = bean.earlyDataHeaderName
                }
            }
        }

        "http" -> {
            return V2RayTransportOptions_V2RayHTTPOptions().apply {
                type = TRANSPORT_HTTP
                method = bean.httpMethod.trim().uppercase().blankAsNull()
                if (method == null && !bean.isTLS) method = HttpMethod.GET // v2ray tcp header
                if (bean.host.isNotBlank()) {
                    host = bean.host.listByLineOrComma().toListable()
                }
                path = bean.path.takeIf { it.isNotBlank() } ?: "/"

                headers = bean.headers.blankAsNull()?.let(::buildHeader)?.toListableMap()
            }
        }

        "quic" -> {
            return V2RayTransportOptions().apply {
                type = TRANSPORT_QUIC
            }
        }

        "grpc" -> {
            return V2RayTransportOptions_V2RayGRPCOptions().apply {
                type = TRANSPORT_GRPC
                service_name = bean.path
            }
        }

        "httpupgrade" -> {
            return V2RayTransportOptions_V2RayHTTPUpgradeOptions().apply {
                type = TRANSPORT_HTTPUPGRADE
                host = bean.host.listByLineOrComma().firstOrNull()
                path = bean.path

                headers = bean.headers.blankAsNull()?.let(::buildHeader)?.toListableMap()
            }
        }
    }

    return null
}

fun buildSingBoxOutboundTLS(bean: StandardV2RayBean): OutboundTLSOptions? {
    if (bean.security != "tls") return null
    return OutboundTLSOptions().apply {
        enabled = true
        if (bean.allowInsecure) insecure = true
        if (bean.disableSNI) disable_sni = true
        if (bean.sni.isNotBlank()) server_name = bean.sni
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
        fragment = bean.fragment.blankAsNull()?.let(::TLSFragment)
        if (bean.fragment == SingBoxConstants.TLS_FRAGMENT_SEGMENT) {
            fragment_fallback_delay = bean.fragmentFallbackDelay.blankAsNull()
        }
        bean.tlsSpoof.blankAsNull()?.let {
            spoof = it
            spoof_method = bean.tlsSpoofMethod.blankAsNull()
        }
        var fingerprint = bean.utlsFingerprint
        if (bean.realityPublicKey.isNotBlank()) {
            reality = OutboundRealityOptions().apply {
                enabled = true
                public_key = bean.realityPublicKey
                short_id = bean.realityShortID
            }
            if (fingerprint.isBlank()) fingerprint = "chrome"
        }
        if (fingerprint.isNotBlank()) {
            utls = OutboundUTLSOptions().apply {
                enabled = true
                this.fingerprint = fingerprint
            }
        }
        if (bean.ech) {
            ech = OutboundECHOptions().apply {
                enabled = true
                config = bean.echConfig.blankAsNull()?.lines()?.toListable()
                query_server_name = bean.echQueryServerName.blankAsNull()
            }
        }
    }
}

suspend fun buildSingBoxOutboundStandardV2RayBean(bean: StandardV2RayBean): Outbound = when (bean) {
    is HttpBean -> Outbound_HTTPOptions().apply {
        type = SingBoxConstants.TYPE_HTTP
        server = bean.serverAddress
        server_port = bean.serverPort
        username = bean.username
        password = bean.password
        version = bean.httpVersion
        disable_version_fallback = bean.disableVersionFallback
        connection_rotation_interval = bean.connectionRotationInterval
            .takeIf { bean.httpVersion != HttpVersion.HTTP_1 }
            ?.blankAsNull()
        tls = buildSingBoxOutboundTLS(bean)

        val requestTarget = bean.buildRequestTarget()
        path = requestTarget.path
        headers = requestTarget.headers?.toListableMap()
    }

    is VMessBean -> Outbound_VMessOptions().apply {
        type = SingBoxConstants.TYPE_VMESS
        server = bean.serverAddress
        server_port = bean.serverPort
        uuid = bean.uuid
        alter_id = bean.alterId
        security = bean.encryption.takeIf { it.isNotBlank() } ?: "auto"
        packet_encoding = when (bean.packetEncoding) {
            StandardV2RayBean.PACKET_ENCODING_PACKETADDR -> "packetaddr"
            StandardV2RayBean.PACKET_ENCODING_XUDP -> "xudp"
            else -> null
        }
        tls = buildSingBoxOutboundTLS(bean)
        transport = buildSingBoxOutboundStreamSettings(bean)?.toJsonObjectKxs()
        if (bean.shouldMux()) multiplex = buildSingBoxMux(bean)

        global_padding = true
        authenticated_length = bean.authenticatedLength
    }

    is VLESSBean -> Outbound_VLESSOptions().apply {
        type = SingBoxConstants.TYPE_VLESS
        server = bean.serverAddress
        server_port = bean.serverPort
        uuid = bean.uuid
        flow = bean.flow.blankAsNull()
        encryption = bean.encryption.takeUnless { it.isBlank() || it == "none" }
        packet_encoding = when (bean.packetEncoding) {
            StandardV2RayBean.PACKET_ENCODING_PACKETADDR -> "packetaddr"
            StandardV2RayBean.PACKET_ENCODING_XUDP -> "xudp"
            else -> null
        }
        tls = buildSingBoxOutboundTLS(bean)
        transport = buildSingBoxOutboundStreamSettings(bean)?.toJsonObjectKxs()
        if (bean.shouldMux()) multiplex = buildSingBoxMux(bean)
    }

    is TrojanBean -> Outbound_TrojanOptions().apply {
        type = SingBoxConstants.TYPE_TROJAN
        server = bean.serverAddress
        server_port = bean.serverPort
        password = bean.password
        tls = buildSingBoxOutboundTLS(bean)
        transport = buildSingBoxOutboundStreamSettings(bean)?.toJsonObjectKxs()
        if (bean.shouldMux()) multiplex = buildSingBoxMux(bean)
    }

    else -> throw IllegalStateException()
}

fun parseStandardV2RayOutbound(json: JSONMap): StandardV2RayBean {
    var v2ray: StandardV2RayBean? = null
    var vmess: VMessBean? = null
    var vless: VLESSBean? = null
    var trojan: TrojanBean? = null
    val bean = when (json["type"]!!.toString()) {
        SingBoxConstants.TYPE_VMESS -> VMessBean().also {
            v2ray = it
            vmess = it
        }

        SingBoxConstants.TYPE_VLESS -> VLESSBean().also {
            v2ray = it
            vless = it
        }

        SingBoxConstants.TYPE_TROJAN -> TrojanBean().also {
            trojan = it
        }

        else -> throw IllegalStateException()
    }

    bean.parseBoxOutbound(json) { key, value ->
        when (key) {
            "alter_id" -> value.toString().toIntOrNull()?.let {
                vmess?.alterId = it
            }

            "authenticated_length" -> vmess?.authenticatedLength = value.toString().toBoolean()
            "uuid" -> v2ray?.uuid = value.toString()
            "flow" -> vless?.flow = value.toString().removeSuffix("-udp443")
            "password" -> trojan?.password = value.toString()
            "security" -> vmess?.security = value.toString()
            "packet_encoding" -> v2ray?.packetEncoding = when (value.toString()) {
                "packetaddr" -> StandardV2RayBean.PACKET_ENCODING_PACKETADDR
                "xudp" -> StandardV2RayBean.PACKET_ENCODING_XUDP
                else -> StandardV2RayBean.PACKET_ENCODING_NONE
            }

            "transport" -> {
                val transport = parseTransport(value as JSONMap) ?: return@parseBoxOutbound

                bean.v2rayTransport = transport.type.orEmpty()
                when (transport) {
                    is V2RayTransportOptions_V2RayWebsocketOptions -> {
                        bean.host = transport.headers?.get("host")?.joinToString("\n")?.also {
                            transport.headers!!.remove("host")
                        }.orEmpty()
                        transport.headers?.map { entry ->
                            entry.key + ":" + entry.value.joinToString(",")
                        }?.joinToString("\n")?.let {
                            bean.headers = it
                        }
                        bean.path = transport.path.orEmpty()
                        bean.wsMaxEarlyData = transport.max_early_data ?: 0
                        bean.earlyDataHeaderName = transport.early_data_header_name.orEmpty()
                    }

                    is V2RayTransportOptions_V2RayHTTPOptions -> {
                        bean.host = transport.host?.joinToString("\n").orEmpty()
                        bean.path = transport.path.orEmpty()
                        bean.httpMethod = transport.method.orEmpty()
                        bean.headers = transport.headers?.let {
                            parseHeader(it).map { entry ->
                                entry.key + ":" + entry.value.joinToString(",")
                            }.joinToString("\n")
                        }.orEmpty()
                    }

                    is V2RayTransportOptions_V2RayQUICOptions -> {}

                    is V2RayTransportOptions_V2RayGRPCOptions -> {
                        bean.path = transport.service_name.orEmpty()
                    }

                    is V2RayTransportOptions_V2RayHTTPUpgradeOptions -> {
                        bean.host = transport.host.orEmpty()
                        bean.path = transport.path.orEmpty()
                        bean.headers = transport.headers?.let {
                            parseHeader(it).map { entry ->
                                entry.key + ":" + entry.value.joinToString(",")
                            }.joinToString("\n")
                        }.orEmpty()
                    }
                }
            }

            "tls" -> {
                val tls = parseBoxTLS(value as JSONMap)

                bean.setTLS(tls.enabled == true)
                bean.sni = tls.server_name.orEmpty()
                bean.allowInsecure = tls.insecure == true
                bean.disableSNI = tls.disable_sni == true
                bean.alpn = tls.alpn?.joinToString(",").orEmpty()
                bean.certificates = tls.certificate?.joinToString("\n").orEmpty()
                bean.certificateSha256 = tls.certificate_sha256?.joinToString("\n").orEmpty()
                bean.certPublicKeySha256 =
                    tls.certificate_public_key_sha256?.joinToString("\n").orEmpty()
                bean.clientCert = tls.client_certificate?.joinToString("\n").orEmpty()
                bean.clientKey = tls.client_key?.joinToString("\n").orEmpty()
                bean.utlsFingerprint = tls.utls?.fingerprint.orEmpty()
                bean.fragment = tls.fragment?.method.orEmpty()
                bean.fragmentFallbackDelay = tls.fragment_fallback_delay.orEmpty()
                bean.tlsSpoof = tls.spoof.orEmpty()
                bean.tlsSpoofMethod = tls.spoof_method.orEmpty()
                tls.ech?.let {
                    bean.ech = it.enabled == true
                    bean.echConfig = it.config?.joinToString("\n").orEmpty()
                    bean.echQueryServerName = it.query_server_name.orEmpty()
                }
                tls.reality?.let {
                    bean.realityPublicKey = it.public_key.orEmpty()
                    bean.realityShortID = it.short_id.orEmpty()
                }
            }
        }
    }

    return bean
}

fun parseTransport(json: JSONMap): V2RayTransportOptions? = when (json["type"]?.toString()) {
    TRANSPORT_WS -> V2RayTransportOptions_V2RayWebsocketOptions().apply {
        type = TRANSPORT_WS
        headers = (json["headers"] as? JSONMap)?.let {
            parseHeader(it).toListableMap()
        } ?: mutableMapOf()
        path = json["path"]?.toString()
        max_early_data = json["max_early_data"]?.toString()?.toIntOrNull()
        early_data_header_name = json["early_data_header_name"]?.toString()
    }

    TRANSPORT_HTTP -> V2RayTransportOptions_V2RayHTTPOptions().apply {
        type = TRANSPORT_HTTP
        host = listable<String>(json["host"])?.toListable()
        path = json["path"]?.toString()
        method = json["method"]?.toString()
        headers = (json["headers"] as? JSONMap)?.let {
            parseHeader(it).toListableMap()
        } ?: mutableMapOf()
    }

    TRANSPORT_QUIC -> V2RayTransportOptions_V2RayQUICOptions().apply {
        type = TRANSPORT_QUIC
    }

    TRANSPORT_GRPC -> V2RayTransportOptions_V2RayGRPCOptions().apply {
        type = TRANSPORT_GRPC
        service_name = json["service_name"]?.toString()
    }

    TRANSPORT_HTTPUPGRADE -> V2RayTransportOptions_V2RayHTTPUpgradeOptions().apply {
        type = TRANSPORT_HTTPUPGRADE
        host = json["host"]?.toString()
        path = json["path"]?.toString()
        headers = (json["headers"] as? JSONMap)?.let {
            parseHeader(it).toListableMap()
        } ?: mutableMapOf()
    }

    else -> null
}
