@file:Suppress("UNCHECKED_CAST")

package fr.husi.fmt.hysteria

import fr.husi.ProtocolProvider
import fr.husi.database.DataStore
import fr.husi.database.preference.getBlocking
import fr.husi.fmt.LOCALHOST4
import fr.husi.fmt.listable
import fr.husi.fmt.parseBoxTLS
import fr.husi.fmt.protectPath
import fr.husi.fmt.singbox.MemoryBytes
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.listableOf
import fr.husi.fmt.singbox.toLegacyListable
import fr.husi.fmt.singbox.toListable
import fr.husi.fmt.toECHOneLine
import fr.husi.fmt.toECHPem
import fr.husi.ktx.JSONMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.emptyAsNull
import fr.husi.ktx.getBool
import fr.husi.ktx.getIntOrNull
import fr.husi.ktx.getStr
import fr.husi.ktx.isIpAddress
import fr.husi.ktx.joinAddress
import fr.husi.ktx.listByLineOrComma
import fr.husi.ktx.parseBoolean
import fr.husi.ktx.parseGoDuration
import fr.husi.ktx.queryParameterNotBlank
import fr.husi.ktx.sha256Hex
import fr.husi.ktx.splitAddress
import fr.husi.ktx.toJsonStringKxs
import fr.husi.ktx.writeText
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.xchacha20_poly1305.kpuri.Url
import io.github.xchacha20_poly1305.kpuri.UrlOptions
import io.github.xchacha20_poly1305.kpuri.buildUrl
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Hysteria links may carry a port hopping list such as `443,5000-6000` in the port position. */
private val hysteriaUrlOptions = UrlOptions(validatePort = false)

// hysteria://host:port?auth=123456&peer=sni.domain&insecure=1|0&upmbps=100&downmbps=100&alpn=hysteria&obfs=xplus&obfsParam=123456#remarks
fun parseHysteria1(link: String): HysteriaBean {
    val url = Url.parse(link, hysteriaUrlOptions)
    return HysteriaBean().apply {
        protocolVersion = HysteriaBean.PROTOCOL_VERSION_1
        serverAddress = url.host.orEmpty()
        serverPorts = url.port.orEmpty()
        name = url.fragment.orEmpty()

        sni = url.queryParameter("peer").orEmpty()
        url.queryParameterNotBlank("auth")?.let {
            authPayloadType = HysteriaBean.TYPE_STRING
            authPayload = it
        }
        allowInsecure = url.parseBoolean("insecure")
        alpn = url.queryParameter("alpn").orEmpty()
        obfsPassword = url.queryParameter("obfsParam").orEmpty()
        protocol = when (url.queryParameterNotBlank("protocol")) {
            "faketcp" -> HysteriaBean.PROTOCOL_FAKETCP

            "wechat-video" -> HysteriaBean.PROTOCOL_WECHAT_VIDEO

            else -> HysteriaBean.PROTOCOL_UDP
        }
        url.queryParameterNotBlank("mport")?.let {
            serverPorts = it
        }
    }
}

// hysteria2://[auth@]hostname[:port]/?[key=value]&[key=value]...
fun parseHysteria2(link: String): HysteriaBean {
    val url = Url.parse(link, hysteriaUrlOptions)
    return HysteriaBean().apply {
        protocolVersion = HysteriaBean.PROTOCOL_VERSION_2
        serverAddress = url.host.orEmpty()
        serverPorts = url.port.orEmpty()

        val userInfoName = url.username.orEmpty()
        val userInfoPassword = url.password
        authPayload = if (userInfoPassword.isNullOrBlank()) {
            userInfoName
        } else {
            "$userInfoName:$userInfoPassword"
        }

        name = url.fragment.orEmpty()

        sni = url.queryParameter("sni").orEmpty()
        allowInsecure = url.parseBoolean("insecure")
        url.queryParameterNotBlank("ech")?.let {
            ech = true
            echConfig = it.toECHPem()
        }
        url.queryParameterNotBlank("obfs")?.let { obfsType = it }
        obfsPassword = url.queryParameter("obfs-password").orEmpty()
        /*url.queryParameterNotBlank("pinSHA256").also {
            // sing-box do not support it
        }*/
        // May invented by shadowrocket
        url.queryParameterNotBlank("mport")?.let {
            serverPorts = it
        }
    }
}

fun HysteriaBean.toUri(): String {
    val scheme = when (protocolVersion) {
        HysteriaBean.PROTOCOL_VERSION_2 -> "hysteria2"
        else -> "hysteria"
    }
    return buildUrl(scheme, hysteriaUrlOptions) {
        host = serverAddress
        port = when (val ports = HopPort.from(serverPorts)) {
            is HopPort.Single -> serverPorts
            // URL just support Hysteria style.
            is HopPort.Ports -> ports.hyStyle().joinToString(HopPort.SPLIT_FLAG)
        }
        username = authPayload

        if (name.isNotBlank()) {
            fragment = name
        }
        if (allowInsecure) {
            addQueryParameter("insecure", "1")
        }
        if (protocolVersion == HysteriaBean.PROTOCOL_VERSION_1) {
            if (sni.isNotBlank()) {
                addQueryParameter("peer", sni)
            }
            if (authPayload.isNotBlank()) {
                addQueryParameter("auth", authPayload)
            }
            if (alpn.isNotBlank()) {
                addQueryParameter("alpn", alpn)
            }
            if (obfsPassword.isNotBlank()) {
                addQueryParameter("obfs", "xplus")
                addQueryParameter("obfsParam", obfsPassword)
            }
            when (protocol) {
                HysteriaBean.PROTOCOL_FAKETCP -> {
                    addQueryParameter("protocol", "faketcp")
                }

                HysteriaBean.PROTOCOL_WECHAT_VIDEO -> {
                    addQueryParameter("protocol", "wechat-video")
                }
            }
        } else {
            if (sni.isNotBlank()) {
                addQueryParameter("sni", sni)
            }
            if (ech) {
                echConfig.blankAsNull()?.let {
                    addQueryParameter("ech", it.toECHOneLine())
                }
            }
            obfsType.blankAsNull()?.let {
                addQueryParameter("obfs", it)
                addQueryParameter("obfs-password", obfsPassword)
            }
            if (certificates.isNotBlank()) {
                addQueryParameter("pinSHA256", certificates.sha256Hex())
            }
        }
    }.toString()
}

fun JSONMap.parseHysteria1Json(): HysteriaBean {
    // TODO parse HY2 JSON
    return HysteriaBean().apply {
        protocolVersion = HysteriaBean.PROTOCOL_VERSION_1
        val server = (this@parseHysteria1Json["server"] as? String).orEmpty()
        splitAddress(server)?.let { (host, port) ->
            serverAddress = host
            serverPorts = port
        }
        getStr("hop_interval")?.also {
            hopInterval = it + "s"
        }
        obfsPassword = getStr("obfs").orEmpty()
        getStr("auth")?.also {
            authPayloadType = HysteriaBean.TYPE_BASE64
            authPayload = it
        }
        getStr("auth_str")?.also {
            authPayloadType = HysteriaBean.TYPE_STRING
            authPayload = it
        }
        getStr("protocol")?.also {
            when (it) {
                "faketcp" -> {
                    protocol = HysteriaBean.PROTOCOL_FAKETCP
                }

                "wechat-video" -> {
                    protocol = HysteriaBean.PROTOCOL_WECHAT_VIDEO
                }
            }
        }
        sni = getStr("server_name").orEmpty()
        alpn = getStr("alpn").orEmpty()
        allowInsecure = getBool("insecure") == true

        streamReceiveWindow = getIntOrNull("recv_window_conn") ?: 0
        connectionReceiveWindow = getIntOrNull("recv_window") ?: 0
        disableMtuDiscovery = getBool("disable_mtu_discovery") == true
    }
}

fun HysteriaBean.buildHysteriaConfig(
    port: Int,
    shouldProtect: Boolean,
    cacheFile: ((type: String) -> PlatformFile)?,
): String {
    val address = when (val hopPort = HopPort.from(serverPorts)) {
        is HopPort.Single -> joinAddress(serverAddress, hopPort.port)
        is HopPort.Ports -> joinAddress(serverAddress, hopPort.hyStyle().joinToString(","))
    }
    return when (protocolVersion) {
        HysteriaBean.PROTOCOL_VERSION_1 -> {
            if (sni.isBlank() && finalAddress == LOCALHOST4 && !serverAddress.isIpAddress()) {
                sni = serverAddress
            }
            val hopSeconds = try {
                parseGoDuration(hopInterval).inWholeSeconds.toInt()
            } catch (_: Exception) {
                hopInterval.toInt()
            }
            buildJsonObject {
                put("server", address)
                when (protocol) {
                    HysteriaBean.PROTOCOL_FAKETCP -> put("protocol", "faketcp")
                    HysteriaBean.PROTOCOL_WECHAT_VIDEO -> put("protocol", "wechat-video")
                }
                putJsonObject("socks5") {
                    put("listen", "$LOCALHOST4:$port")
                }
                put("retry", 5)
                put("fast_open", true)
                put("lazy_start", true)
                obfsPassword.blankAsNull()?.let { put("obfs", it) }
                if (authPayloadType == HysteriaBean.TYPE_BASE64) put("auth", authPayload)
                if (authPayloadType == HysteriaBean.TYPE_STRING) put("auth_str", authPayload)
                sni.blankAsNull()?.let { put("server_name", it) }
                alpn.blankAsNull()?.let { put("alpn", it) }
                if (cacheFile != null) {
                    certificates.blankAsNull()?.let {
                        val caFile = cacheFile("ca")
                        caFile.writeText(certificates)
                        put("ca", caFile.absolutePath())
                    }
                }
                if (allowInsecure) put("insecure", true)
                if (streamReceiveWindow > 0) put("recv_window_conn", streamReceiveWindow)
                if (connectionReceiveWindow > 0) put("recv_window", connectionReceiveWindow)
                if (disableMtuDiscovery) put("disable_mtu_discovery", true)
                val localDNSPort = DataStore.localDNSPort.getBlocking()
                localDNSPort.takeIf { it > 0 }?.let {
                    put("resolver", "udp://127.0.0.1:$it")
                }
                if (hopSeconds > 0) put("hop_interval", hopSeconds)
                put("up_mbps", generateHy1Speed(DataStore.uploadSpeed.getBlocking()))
                put("down_mbps", generateHy1Speed(DataStore.downloadSpeed.getBlocking()))
            }.toJsonStringKxs()
        }

        HysteriaBean.PROTOCOL_VERSION_2 -> {
            val uploadSpeed = DataStore.uploadSpeed.getBlocking()
            val downloadSpeed = DataStore.downloadSpeed.getBlocking()
            var caPath: String? = null
            var certPath: String? = null
            var keyPath: String? = null
            if (cacheFile != null) {
                certificates.blankAsNull()?.let {
                    val caFile = cacheFile("ca")
                    caFile.writeText(certificates)
                    caPath = caFile.absolutePath()
                }
                clientCert.blankAsNull()?.let {
                    if (clientKey.isBlank()) error("empty mtls key")
                    val certFile = cacheFile("mtls_cert")
                    certFile.writeText(it)
                    val keyFile = cacheFile("mtls_key")
                    keyFile.writeText(clientKey)
                    certPath = certFile.absolutePath()
                    keyPath = keyFile.absolutePath()
                }
            }
            buildJsonObject {
                put("server", address)
                put("auth", authPayload)
                put("fastOpen", true)
                put("lazy", true)
                if (obfsType.isNotBlank() && obfsPassword.isNotBlank()) {
                    putJsonObject("obfs") {
                        put("type", obfsType)
                        putJsonObject(obfsType) {
                            put("password", obfsPassword)
                            if (obfsType == HysteriaBean.OBFS_TYPE_GECKO) {
                                if (geckoMinPacketSize > 0) {
                                    put("minPacketSize", geckoMinPacketSize)
                                }
                                if (geckoMaxPacketSize > 0) {
                                    put("maxPacketSize", geckoMaxPacketSize)
                                }
                            }
                        }
                    }
                }
                val quicOptions = buildJsonObject {
                    if (streamReceiveWindow > 0) put("initStreamReceiveWindow", streamReceiveWindow)
                    if (connectionReceiveWindow > 0) put("initConnReceiveWindow", connectionReceiveWindow)
                    idleTimeout.blankAsNull()?.let { put("maxIdleTimeout", it) }
                    keepAlivePeriod.blankAsNull()?.let { put("keepAlivePeriod", it) }
                    if (disableMtuDiscovery) put("disablePathMTUDiscovery", true)
                    if (disableChromeParrot) put("disableChromeParrot", true)
                    if (shouldProtect) {
                        putJsonObject("sockopts") {
                            put("fdControlUnixSocket", protectPath)
                        }
                    }
                }
                if (quicOptions.isNotEmpty()) {
                    put("quic", quicOptions)
                }
                putJsonObject("socks5") {
                    put("listen", "$LOCALHOST4:$port")
                }
                putJsonObject("tls") {
                    put("sni", sni)
                    put("insecure", allowInsecure)
                    if (ech) {
                        echConfig.blankAsNull()?.let {
                            put("ech", it.toECHOneLine())
                        }
                    }
                    caPath?.let { put("ca", it) }
                    certPath?.let { put("clientCertificate", it) }
                    keyPath?.let { put("clientKey", it) }
                }
                putJsonObject("transport") {
                    put("type", "udp")
                    putJsonObject("udp") {
                        hopInterval.blankAsNull()?.let {
                            when (val splitResult = SplitResult.splitDash(it)) {
                                is SplitResult.Single -> {
                                    put("hopInterval", splitResult.value)
                                }

                                is SplitResult.Range -> {
                                    put("minHopInterval", splitResult.start)
                                    put("maxHopInterval", splitResult.end)
                                }
                            }
                        }
                    }
                }
                if (uploadSpeed > 0 || downloadSpeed > 0) {
                    putJsonObject("bandwidth") {
                        if (uploadSpeed > 0) {
                            put("up", "$uploadSpeed mbps")
                        }
                        if (downloadSpeed > 0) {
                            put("down", "$downloadSpeed mbps")
                        }
                    }
                }
                putJsonObject("congestion") {
                    put(
                        "type",
                        congestionControl.emptyAsNull() ?: HysteriaBean.CONGESTION_CONTROL_BBR,
                    )
                    when (congestionControl) {
                        "", HysteriaBean.CONGESTION_CONTROL_BBR -> {
                            put(
                                "bbrProfile",
                                when (bbrProfile) {
                                    HysteriaBean.BBR_PROFILE_CONSERVATIVE -> "conservative"
                                    HysteriaBean.BBR_PROFILE_STANDARD -> "standard"
                                    HysteriaBean.BBR_PROFILE_AGGRESSIVE -> "aggressive"
                                    else -> error("unreachable")
                                },
                            )
                        }

                        else -> {}
                    }
                }
            }.toJsonStringKxs()
        }

        else -> throw error("unknown protocol version $protocolVersion")
    }
}

suspend fun HysteriaBean.canUseSingBox(): Boolean {
    if (DataStore.providerHysteria2.get() != ProtocolProvider.CORE) return false // Force plugin
    if (protocolVersion == HysteriaBean.PROTOCOL_VERSION_1
        && protocol != HysteriaBean.PROTOCOL_UDP
    ) {
        return false // special mode
    }
    return true
}

suspend fun buildSingBoxOutboundHysteriaBean(bean: HysteriaBean): SingBoxOptions.Outbound {
    return when (bean.protocolVersion) {
        HysteriaBean.PROTOCOL_VERSION_1 -> SingBoxOptions.Outbound_HysteriaOptions().apply {
            type = SingBoxConstants.TYPE_HYSTERIA
            server = bean.serverAddress
            when (val hopPort = HopPort.from(bean.serverPorts)) {
                is HopPort.Single -> server_port = hopPort.port
                is HopPort.Ports -> server_ports = hopPort.singStyle().toLegacyListable()
            }
            up_mbps = generateHy1Speed(DataStore.uploadSpeed.get())
            down_mbps = generateHy1Speed(DataStore.downloadSpeed.get())
            obfs = bean.obfsPassword
            if (bean.disableMtuDiscovery) disable_path_mtu_discovery = true
            when (bean.authPayloadType) {
                HysteriaBean.TYPE_BASE64 -> auth = bean.authPayload
                HysteriaBean.TYPE_STRING -> auth_str = bean.authPayload
            }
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
                if (bean.disableSNI) disable_sni = true
                if (bean.ech) {
                    ech = SingBoxOptions.OutboundECHOptions().apply {
                        enabled = true
                        config = bean.echConfig.blankAsNull()?.lines()?.toListable()
                        query_server_name = bean.echQueryServerName.blankAsNull()
                    }
                }
                insecure = bean.allowInsecure
                enabled = true
            }
        }

        HysteriaBean.PROTOCOL_VERSION_2 -> SingBoxOptions.Outbound_Hysteria2Options().apply {
            type = SingBoxConstants.TYPE_HYSTERIA2
            server = bean.serverAddress
            when (val hopPort = HopPort.from(bean.serverPorts)) {
                is HopPort.Single -> server_port = hopPort.port
                is HopPort.Ports -> {
                    bean.hopInterval.blankAsNull()?.let {
                        when (val splitResult = SplitResult.splitDash(it)) {
                            is SplitResult.Single -> hop_interval = splitResult.value
                            is SplitResult.Range -> {
                                hop_interval = splitResult.start
                                hop_interval_max = splitResult.end
                            }
                        }
                    }
                    server_ports = hopPort.singStyle().toLegacyListable()
                }
            }
            up_mbps = DataStore.uploadSpeed.get()
            down_mbps = DataStore.downloadSpeed.get()
            bean.obfsType.blankAsNull()?.let { obfsType ->
                obfs = SingBoxOptions.Hysteria2Obfs().apply {
                    type = obfsType
                    password = bean.obfsPassword
                    if (obfsType == HysteriaBean.OBFS_TYPE_GECKO) {
                        if (bean.geckoMinPacketSize > 0) min_packet_size = bean.geckoMinPacketSize
                        if (bean.geckoMaxPacketSize > 0) max_packet_size = bean.geckoMaxPacketSize
                    }
                }
            }
            password = bean.authPayload
            if (bean.disableMtuDiscovery) disable_path_mtu_discovery = true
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
            if (bean.disableChromeParrot) {
                disable_chrome_parrot = true
            }
            tls = SingBoxOptions.OutboundTLSOptions().apply {
                enabled = true
                if (bean.sni.isNotBlank()) {
                    server_name = bean.sni
                }
                alpn = listableOf("h3")
                certificate = bean.certificates.blankAsNull()?.lines()?.toListable()
                certificate_sha256 = bean.certificateSha256
                    .blankAsNull()
                    ?.lines()
                    ?.toListable()
                certificate_public_key_sha256 = bean.certPublicKeySha256
                    .blankAsNull()
                    ?.lines()
                    ?.toListable()
                if (bean.ech) ech = SingBoxOptions.OutboundECHOptions().apply {
                    enabled = true
                    config = bean.echConfig.blankAsNull()?.lines()?.toListable()
                    query_server_name = bean.echQueryServerName.blankAsNull()
                }
                if (bean.allowInsecure) insecure = true
                if (bean.disableSNI) disable_sni = true

                client_certificate = bean.clientCert.blankAsNull()?.lines()?.toListable()
                client_key = bean.clientKey.blankAsNull()?.lines()?.toListable()
            }
        }

        else -> throw error("unknown protocol version ${bean.protocolVersion}")
    }
}

private sealed interface SplitResult {
    data class Single(val value: String) : SplitResult
    data class Range(val start: String, val end: String) : SplitResult

    companion object {
        fun splitDash(input: String): SplitResult {
            val dashIndex = input.indexOf("-")
            return if (dashIndex >= 0) {
                Range(input.substring(0, dashIndex), input.substring(dashIndex + 1))
            } else {
                Single(input)
            }
        }
    }
}

/**
 * Designed for adapting Hy1 and Hy2 at the same time.
 */
sealed class HopPort {
    companion object {
        const val SPLIT_FLAG = ","
        const val BOX_RANGE = ":"
        const val HYSTERIA_RANGE = "-"

        fun from(ports: String): HopPort {
            if (ports.isBlank()) return Single(443)
            val ranges = ports.split(SPLIT_FLAG)
            if (ranges.size == 1) {
                val first = ranges.first()
                if (!first.contains(BOX_RANGE) && !first.contains(HYSTERIA_RANGE)) {
                    return Single(first.toInt())
                }
            }
            return Ports(ranges)
        }
    }

    class Single(val port: Int) : HopPort()
    class Ports(val raw: List<String>) : HopPort() {
        fun singStyle(): List<String> = raw.map {
            val basic = it.replace(HYSTERIA_RANGE, BOX_RANGE)
            if (basic.contains(BOX_RANGE)) {
                basic
            } else {
                basic + BOX_RANGE + basic
            }
        }

        fun hyStyle(): List<String> = raw.map { it.replace(BOX_RANGE, HYSTERIA_RANGE) }
    }
}

const val DEFAULT_SPEED = 10

// Just use for Hy1

private fun generateHy1Speed(speed: Int): Int = if (speed <= 0) {
    DEFAULT_SPEED
} else {
    speed
}

fun parseHysteria1Outbound(json: JSONMap): HysteriaBean = HysteriaBean().apply {
    protocolVersion = HysteriaBean.PROTOCOL_VERSION_1

    val tmpPorts = mutableListOf<String>()
    for (entry in json) {
        val value = entry.value ?: continue

        when (entry.key) {
            "tag" -> name = value.toString()
            "server" -> serverAddress = value.toString()
            "server_port" -> tmpPorts.add(value.toString())
            "server_ports" -> listable<String>(value)?.let {
                tmpPorts.addAll(it)
            }

            "hop_interval" -> hopInterval = value.toString()
            "obfs" -> obfsPassword = value.toString()

            "auth" -> {
                authPayloadType = HysteriaBean.TYPE_BASE64
                authPayload = value.toString()
            }

            "auth_str" -> {
                authPayloadType = HysteriaBean.TYPE_STRING
                authPayload = value.toString()
            }

            "tls" -> {
                loadTLS(parseBoxTLS(value as JSONMap))
            }
        }
    }

    serverPorts = tmpPorts.joinToString(HopPort.SPLIT_FLAG)
}

fun parseHysteria2Outbound(json: JSONMap): HysteriaBean = HysteriaBean().apply {
    protocolVersion = HysteriaBean.PROTOCOL_VERSION_2

    val tmpPorts = mutableListOf<String>()
    for (entry in json) {
        val value = entry.value ?: continue

        when (entry.key) {
            "tag" -> name = value.toString()
            "server" -> serverAddress = value.toString()
            "server_port" -> tmpPorts.add(value.toString())
            "server_ports" -> listable<String>(value)?.let {
                tmpPorts.addAll(it)
            }

            "hop_interval" -> hopInterval = value.toString()
            "obfs" -> {
                val obfsField = value as? JSONMap ?: continue
                obfsField.getStr("type")?.let { obfsType = it }
                obfsField.getStr("password")?.let { obfsPassword = it }
                obfsField.getIntOrNull("min_packet_size")?.let { geckoMinPacketSize = it }
                obfsField.getIntOrNull("max_packet_size")?.let { geckoMaxPacketSize = it }
            }

            "password" -> authPayload = value.toString()

            "tls" -> {
                loadTLS(parseBoxTLS(value as JSONMap))
            }

        }
    }

    serverPorts = tmpPorts.joinToString(HopPort.SPLIT_FLAG)
}

private fun HysteriaBean.loadTLS(tls: SingBoxOptions.OutboundTLSOptions) {
    sni = tls.server_name.orEmpty()
    allowInsecure = tls.insecure == true
    certificates = tls.certificate?.joinToString("\n").orEmpty()
    certificateSha256 = tls.certificate_sha256?.joinToString("\n").orEmpty()
    certPublicKeySha256 = tls.certificate_public_key_sha256?.joinToString("\n").orEmpty()
    alpn = tls.alpn?.joinToString("\n").orEmpty()
    tls.ech?.let {
        ech = it.enabled == true
        echConfig = it.config?.joinToString("\n").orEmpty()
        echQueryServerName = it.query_server_name.orEmpty()
    }
}
