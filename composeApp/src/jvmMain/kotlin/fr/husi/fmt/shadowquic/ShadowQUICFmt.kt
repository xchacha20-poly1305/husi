@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.fmt.shadowquic

import fr.husi.database.DataStore
import fr.husi.database.preference.getBlocking
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.isIPv4
import fr.husi.ktx.isIPv6
import fr.husi.ktx.isIpAddress
import fr.husi.ktx.listByLineOrComma
import fr.husi.ktx.parseGoDuration
import fr.husi.ktx.queryParameterNotBlank
import fr.husi.ktx.splitAddress
import fr.husi.ktx.toJsonStringKxs
import fr.husi.ktx.toPortOrNull
import fr.husi.logLevelString
import io.github.xchacha20_poly1305.kpuri.Url
import io.github.xchacha20_poly1305.kpuri.buildUrl
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val BITS_PER_MEGABIT = 1_000_000L
private const val CONGESTION_CONTROL_NEW_RENO_HYPHEN = "new-reno"
private const val CONGESTION_CONTROL_NEW_RENO = "new_reno"
private const val DEFAULT_SHARE_MTU = 1280
private const val MAX_SOCKS_DOMAIN_BYTES = 255
private const val SUNNY_QUIC_PATH_BIND_SEPARATOR = "->"

internal data class SunnyQUICExtraPath(
    val bindAddr: String? = null,
    val addr: String,
)

/**
 * Parses one non-blank line of SunnyQUIC `extraPaths`.
 *
 * Accepted forms:
 * - `host:port`
 * - `bind-addr -> host:port` (`bind-addr` is an `ip:port` socket address or an interface name)
 */
internal fun parseSunnyQUICExtraPathLine(rawLine: String): SunnyQUICExtraPath? {
    val line = rawLine.trim()
    if (line.isEmpty()) return null
    val separatorIndex = line.indexOf(SUNNY_QUIC_PATH_BIND_SEPARATOR)
    val [bindAddr, addr] = if (separatorIndex >= 0) {
        if (separatorIndex != line.lastIndexOf(SUNNY_QUIC_PATH_BIND_SEPARATOR)) {
            return null
        }
        val bind = line.substring(0, separatorIndex).trim()
        val remote = line.substring(separatorIndex + SUNNY_QUIC_PATH_BIND_SEPARATOR.length).trim()
        if (!isValidSunnyQUICBindAddr(bind)) {
            return null
        }
        bind to remote
    } else {
        null to line
    }
    if (!isValidSunnyQUICRemoteAddr(addr)) {
        return null
    }
    return SunnyQUICExtraPath(bindAddr = bindAddr, addr = addr)
}

internal fun parseSunnyQUICExtraPaths(raw: String): List<SunnyQUICExtraPath> {
    return raw.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { line ->
            parseSunnyQUICExtraPathLine(line) ?: SunnyQUICExtraPath(
                bindAddr = null,
                addr = if (SUNNY_QUIC_PATH_BIND_SEPARATOR in line) {
                    line.substringAfter(SUNNY_QUIC_PATH_BIND_SEPARATOR).trim()
                } else {
                    line
                },
            )
        }
        .toList()
}

internal fun findInvalidSunnyQUICExtraPathLine(raw: String): Int? {
    raw.lineSequence().forEachIndexed { index, line ->
        if (line.isNotBlank() && parseSunnyQUICExtraPathLine(line) == null) {
            return index + 1
        }
    }
    return null
}

private fun isValidSunnyQUICBindAddr(bindAddr: String): Boolean {
    if (bindAddr.isEmpty()) return false
    val split = splitAddress(bindAddr)
    if (split != null) {
        (val host, val portText = port) = split
        if (!host.isIpAddress()) return true
        val port = portText.toIntOrNull() ?: return false
        return port in 0..65535
    }
    // A bare IP without a port would be misparsed by shadowquic as an interface name.
    return !bindAddr.isIpAddress()
}

private fun isValidSunnyQUICRemoteAddr(addr: String): Boolean {
    val (host, port) = splitAddress(addr) ?: return false
    if (host.isBlank() || host.any { it.isWhitespace() }) {
        return false
    }
    if (!host.isIpAddress() && host.encodeToByteArray().size > MAX_SOCKS_DOMAIN_BYTES) {
        return false
    }
    return port.toPortOrNull() != null
}

/**
Official ShadowQUIC share-link format: https://github.com/RealBikiniBottom/QuicProxy/discussions/2

But after decompiling the `QuicProxy` APK (by GPT-5.5), we found several deviations
from the official standard. The current code follows the official standard for
parsing and generating share links. However, if compatibility with the `QuicProxy` APK
is desired, be aware of these differences:

1. `sni` field:
- Official: REQUIRED field.
- APK: OPTIONAL. When missing or empty, defaults to `host` as SNI.
- We: REQUIRED, because the sni is fake.

2. `zero_rtt` semantics:
- Official: "any value means true" (presence-based).
- APK: parses as boolean string (true/false/1/0/yes/no). Invalid values error.
- We: Respect official.

3. `mtu` default value:
- Official: 1280 (used for both min-mtu and initial-mtu).
- APK: 1380 (written to both min_mtu and initial_mtu in core config).
- We: Respect official.

4. `udp_mode` validation:
- Official: enum must be "stream" or "datagram".
- APK: no enum check. Invalid values are saved as-is; core may fail later.

5. `udp_mod` vs `udp_mode`:
- Official: field name is `udp_mode`.
- APK: reads `udp_mode` first, falls back to non-standard `udp_mod`. Exports as `udp_mod`.
- We: Export to `udp_mode`. Import fallback to `udp_mod`.

6. `alpn` validation:
- Official: valid values are "h3", "h2", "http/1.1".
- APK: splits by comma, trims items, but does NOT validate enum. Unknown values accepted.
- We: Don't care.

7. fragment / tag:
- Official: examples show fragment, no strict requirement mentioned.
- APK: REQUIRED. Errors if missing. Also accepts `tag` query param as fallback.
- We: fragment -> `tag`
 */
fun parseShadowQUIC(link: String): ShadowQUICBean {
    val url = Url.parse(link)
    return ShadowQUICBean().apply {
        subProtocol = ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC
        name = url.fragment.blankAsNull() ?: url.queryParameter("tag").orEmpty()
        username = url.username.orEmpty()
        password = url.password.orEmpty()
        serverAddress = url.host.orEmpty()
        serverPort = url.port?.toIntOrNull() ?: 443
        sni = url.queryParameterNotBlank("sni") ?: error("shadowquic sni is empty")
        val udpMode = url.queryParameterNotBlank("udp_mode")
            ?: url.queryParameterNotBlank("udp_mod")
        udpOverStream = when (udpMode) {
            "stream" -> true
            "datagram" -> false
            else -> true // ?
        }
        url.queryParameterNotBlank("congestion")?.takeIf { it != "copa" }?.let {
            congestionControl = it
        }
        // "不填为 false（不开启），填任意内容就为 true（开启）"
        zeroRTT = url.queryParameterNotBlank("zero_rtt") != null
        val mtu = url.queryParameterNotBlank("mtu")?.toIntOrNull() ?: DEFAULT_SHARE_MTU
        initialMTU = mtu
        minimumMTU = mtu
        alpn = url.queryParameter("alpn").orEmpty()

        require(username.isNotBlank()) { "shadowquic username is empty" }
        require(password.isNotBlank()) { "shadowquic password is empty" }
        require(serverAddress.isNotBlank()) { "shadowquic server address is empty" }
    }
}

fun ShadowQUICBean.toUri(): String {
    if (subProtocol != ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC) {
        error("SunnyQUIC does not support standard share links")
    }
    // "推荐优先使用 sq"
    return buildUrl("sq") {
        username = this@toUri.username
        password = this@toUri.password
        host = serverAddress
        port = serverPort.toString()
        addQueryParameter("sni", sni)
        addQueryParameter(
            "udp_mode",
            if (udpOverStream) {
                "stream"
            } else {
                "datagram"
            },
        )
        if (zeroRTT) {
            addQueryParameter("zero_rtt", "true")
        }
        congestionControl.takeIf { it.isNotEmpty() && it != "brutal" }?.let {
            addQueryParameter("congestion", it)
        }
        if (initialMTU > 0 && initialMTU == minimumMTU) {
            addQueryParameter("mtu", initialMTU.toString())
        }
        alpn.blankAsNull()?.listByLineOrComma()?.let { alpns ->
            addQueryParameter("alpn", alpns.joinToString(",") { it.trim() })
        }
        fragment = name.blankAsNull()
    }.toString()
}

fun ShadowQUICBean.buildShadowQUICConfig(
    shouldProtect: Boolean,
    logLevel: Int,
    cacheFile: ((name: String, content: String) -> String)? = null,
): String {
    val paths = ifOrNull(subProtocol == ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC) {
        parseSunnyQUICExtraPaths(extraPaths).takeIf { it.isNotEmpty() }
    }
    val certPath = ifOrNull(subProtocol == ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC) {
        certificates.blankAsNull()?.let { cacheFile?.invoke("cert.pem", it) }
    }
    // v0.4.0 added tag, which not adapt with old versions. Keep no tag until breaking change.
    return buildJsonObject {
        putJsonObject("inbound") {
            put("type", "socks")
            put("bind-addr", "{{listen_addr}}")
        }
        putJsonObject("outbound") {
            put(
                "type",
                if (subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC) {
                    "shadowquic"
                } else {
                    "sunnyquic"
                },
            )
            put("addr", if (finalPort == 0) "{{final_addr}}" else pluginDialAddress())
            if (subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC && hopInterval.isNotBlank()) {
                putJsonObject("port-hopping") {
                    put("enable", true)
                    put("interval", parseGoDuration(hopInterval).inWholeMilliseconds)
                    hopIntervalJitter.blankAsNull()?.let {
                        put("interval-jitter", parseGoDuration(it).inWholeMilliseconds)
                    }
                }
            }
            if (subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC && (fecTx != null || fecRx != null)) {
                putJsonObject("fec") {
                    fecTx?.let { putFecDirection("tx", it) }
                    fecRx?.let { putFecDirection("rx", it) }
                }
            }
            put("username", username)
            put("password", password)
            put("server-name", pluginServerName(sni))
            alpn.blankAsNull()?.listByLineOrComma()?.let { alpns ->
                putJsonArray("alpn") {
                    for (item in alpns) add(item)
                }
            }
            initialMTU.takeIf { it > 0 }?.let { put("initial-mtu", it) }
            minimumMTU.takeIf { it > 0 }?.let { put("min-mtu", it) }
            buildCongestionControl()?.let { put("congestion-control", it) }
            keepAliveInterval.takeIf { it > 0 }?.let { put("keep-alive-interval", it) }
            paths?.let { extraPaths ->
                val configuredMaxExtra = maxPaths.coerceIn(0, extraPaths.size)
                val activePaths = if (configuredMaxExtra > 0) {
                    extraPaths.take(configuredMaxExtra)
                } else {
                    extraPaths
                }
                putJsonArray("extra-paths") {
                    for (path in activePaths) {
                        if (path.bindAddr == null) {
                            add(path.addr)
                        } else {
                            addJsonObject {
                                put("bind-addr", path.bindAddr)
                                put("addr", path.addr)
                            }
                        }
                    }
                }
                if (configuredMaxExtra > 0) {
                    // noq's max_concurrent_multipath_paths includes the primary path (PathId::ZERO).
                    put("max-path-num", configuredMaxExtra + 1)
                }
            }
            certPath?.let { put("cert-path", it) }
            if (zeroRTT) {
                put("zero-rtt", true)
            }
            if (udpOverStream) {
                put("over-stream", true)
            }
            if (mtuDiscovery) {
                put("mtu-discovery", true)
                if (subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC && blackholeDetection) {
                    put("blackhole-detection", true)
                }
            }
            put("gso", gso)
            if (shouldProtect) {
                put("protect-path", "{{protect_path}}")
            }
        }
        put(
            "log-level",
            when (logLevel) {
                0, 1 -> "error"
                else -> logLevelString(logLevel)
            },
        )
    }.toJsonStringKxs()
}

private fun ShadowQUICBean.buildCongestionControl(): JsonElement? {
    if (congestionControl != ShadowQUICBean.CONGESTION_CONTROL_BRUTAL) {
        return congestionControl.blankAsNull()?.let { JsonPrimitive(it) }
    }
    return buildJsonObject {
        putJsonObject(ShadowQUICBean.CONGESTION_CONTROL_BRUTAL) {
            unifyBrutalBandwidthBps(DataStore.uploadSpeed.getBlocking())?.let {
                put("bandwidth", it)
            }
        }
    }
}

private fun unifyBrutalBandwidthBps(speed: Int): Long? {
    // DataStore speed follows hysteria2's "mbps" convention, while shadowquic's "100m" shorthand is
    // parsed with a 1024^2 multiplier in Rust. Emit raw decimal bps here to keep the configured unit exact.
    return speed.takeIf { it > 0 }?.toLong()?.times(BITS_PER_MEGABIT)
}

private fun JsonObjectBuilder.putFecDirection(key: String, direction: ShadowQUICFecDirection) {
    val (initial, adaptive, mode, n, k, redundancy, flushTimeout) = direction
    putJsonObject(key) {
        put("enable", true)
        if (initial) {
            require(mode != ShadowQUICFecMode.DEFAULT) { "initial FEC requires explicit parameters" }
            put("initial", true)
        }
        if (adaptive) put("adaptive", true)
        when (mode) {
            ShadowQUICFecMode.DEFAULT -> Unit
            ShadowQUICFecMode.REDUNDANCY -> {
                require(redundancy.isFinite() && redundancy > 0.0 && redundancy < 1.0) {
                    "FEC redundancy must be between 0 and 1 (exclusive)"
                }
                put("redundancy", redundancy)
                if (initial || n != 0) {
                    require(n in 2..255) { "FEC n must be between 2 and 255" }
                    put("n", n)
                }
            }
            ShadowQUICFecMode.EXPLICIT -> {
                require(n in 2..255) { "FEC n must be between 2 and 255" }
                require(k in 1 until n) { "FEC k must be positive and less than n" }
                put("n", n)
                put("k", k)
            }
        }
        if (flushTimeout.isNotBlank()) {
            val ms = parseGoDuration(flushTimeout).inWholeMilliseconds
            require(ms in 0L..UInt.MAX_VALUE.toLong()) { "FEC flush timeout is out of range" }
            put("flush-timeout", ms)
        }
    }
}

fun buildSingBoxOutboundShadowQUICBean(bean: ShadowQUICBean): SingBoxOptions.Outbound {
    return if (bean.subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC) {
        SingBoxOptions.Outbound_ShadowQUICOptions().apply {
            type = SingBoxConstants.TYPE_SHADOWQUIC
            server = bean.serverAddress
            server_port = bean.serverPort
            tls = SingBoxOptions.ShadowQUICTLSOptions().apply {
                enabled = true
                server_name = bean.sni.blankAsNull()
                alpn = bean.alpn.blankAsNull()?.listByLineOrComma()?.toListable()
                jls = SingBoxOptions.User().apply {
                    username = bean.username
                    password = bean.password
                }
            }
            congestion_control = bean.normalizedCoreCongestionControl()
            brutal = bean.buildCoreBrutalOptions()
            if (bean.zeroRTT) {
                zero_rtt_handshake = true
            }
            if (bean.udpOverStream) {
                udp_over_stream = true
            }
            initial_packet_size = bean.initialMTU.takeIf { it > 0 }
            min_packet_size = bean.minimumMTU.takeIf { it > 0 }
            keep_alive_period = bean.keepAliveInterval.takeIf { it > 0 }?.let { "${it}ms" }
            disable_path_mtu_discovery = !bean.mtuDiscovery
            if (bean.mtuDiscovery && bean.blackholeDetection) {
                enable_mtu_black_hole_detection = true
            }
            bean.hopInterval.trim().blankAsNull()?.let { interval ->
                hop_interval = interval
                hop_interval_jitter = bean.hopIntervalJitter.trim().blankAsNull()
            }
            if (bean.fecTx != null || bean.fecRx != null) {
                fec = SingBoxOptions.ShadowQUICFECOptions().apply {
                    tx = bean.fecTx?.toSingBoxFecDirection()
                    rx = bean.fecRx?.toSingBoxFecDirection()
                }
            }
        }
    } else {
        SingBoxOptions.Outbound_SunnyQUICOptions().apply {
            type = SingBoxConstants.TYPE_SUNNYQUIC
            server = bean.serverAddress
            server_port = bean.serverPort
            tls = SingBoxOptions.OutboundTLSOptions().apply {
                enabled = true
                server_name = bean.sni.blankAsNull()
                alpn = bean.alpn.blankAsNull()?.listByLineOrComma()?.toListable()
                certificate = bean.certificates.blankAsNull()?.lines()?.toListable()
            }
            username = bean.username
            password = bean.password
            parseSunnyQUICExtraPaths(bean.extraPaths).takeIf { it.isNotEmpty() }?.let { parsedPaths ->
                val configuredMaxExtra = bean.maxPaths.coerceIn(0, parsedPaths.size)
                val activePaths = if (configuredMaxExtra > 0) {
                    parsedPaths.take(configuredMaxExtra)
                } else {
                    parsedPaths
                }
                extra_paths = activePaths.mapNotNull(::toSunnyQUICExtraPathOptions)
                    .takeIf { it.isNotEmpty() }
                    ?.toMutableList()
                if (configuredMaxExtra > 0) {
                    max_paths = configuredMaxExtra + 1
                }
            }
            congestion_control = bean.normalizedCoreCongestionControl()
            brutal = bean.buildCoreBrutalOptions()
            if (bean.zeroRTT) {
                zero_rtt_handshake = true
            }
            if (bean.udpOverStream) {
                udp_over_stream = true
            }
            initial_packet_size = bean.initialMTU.takeIf { it > 0 }
            min_packet_size = bean.minimumMTU.takeIf { it > 0 }
            keep_alive_period = bean.keepAliveInterval.takeIf { it > 0 }?.let { "${it}ms" }
            disable_path_mtu_discovery = !bean.mtuDiscovery
        }
    }
}

private fun ShadowQUICBean.normalizedCoreCongestionControl(): String? {
    val value = congestionControl.blankAsNull() ?: return null
    return if (value == CONGESTION_CONTROL_NEW_RENO_HYPHEN) {
        CONGESTION_CONTROL_NEW_RENO
    } else {
        value
    }
}

private fun ShadowQUICBean.buildCoreBrutalOptions(): SingBoxOptions.ShadowQUICBrutalOptions? {
    if (congestionControl != ShadowQUICBean.CONGESTION_CONTROL_BRUTAL) return null
    val bandwidthBps = unifyBrutalBandwidthBps(DataStore.uploadSpeed.getBlocking()) ?: return null
    return SingBoxOptions.ShadowQUICBrutalOptions().apply {
        bandwidth = bandwidthBps
    }
}

private fun toSunnyQUICExtraPathOptions(path: SunnyQUICExtraPath): SingBoxOptions.SunnyQUICExtraPathOptions? {
    (val host, val portText = port) = splitAddress(path.addr) ?: return null
    val port = portText.toPortOrNull() ?: return null
    return SingBoxOptions.SunnyQUICExtraPathOptions().apply {
        server = host
        server_port = port
        path.bindAddr?.let { bindAddr ->
            val bindHost = splitAddress(bindAddr)?.host
            when {
                bindHost != null && bindHost.isIPv4() -> inet4_bind_address = bindHost
                bindHost != null && bindHost.isIPv6() -> inet6_bind_address = bindHost
                else -> bind_interface = bindAddr
            }
        }
    }
}

private fun ShadowQUICFecDirection.toSingBoxFecDirection(): SingBoxOptions.ShadowQUICFECDirectionOptions {
    val (initial, adaptive, mode, n, k, redundancy, flushTimeout) = this
    return SingBoxOptions.ShadowQUICFECDirectionOptions().apply {
        enable = true
        if (initial) {
            require(mode != ShadowQUICFecMode.DEFAULT) { "initial FEC requires explicit parameters" }
            this.initial = true
        }
        if (adaptive) {
            this.adaptive = true
        }
        when (mode) {
            ShadowQUICFecMode.DEFAULT -> Unit
            ShadowQUICFecMode.REDUNDANCY -> {
                require(redundancy.isFinite() && redundancy > 0.0 && redundancy < 1.0) {
                    "FEC redundancy must be between 0 and 1 (exclusive)"
                }
                this.redundancy = redundancy
                if (initial || n != 0) {
                    require(n in 2..255) { "FEC n must be between 2 and 255" }
                    this.n = n
                }
            }
            ShadowQUICFecMode.EXPLICIT -> {
                require(n in 2..255) { "FEC n must be between 2 and 255" }
                require(k in 1 until n) { "FEC k must be positive and less than n" }
                this.n = n
                this.k = k
            }
        }
        if (flushTimeout.isNotBlank()) {
            val trimmed = flushTimeout.trim()
            val ms = parseGoDuration(trimmed).inWholeMilliseconds
            require(ms in 0L..UInt.MAX_VALUE.toLong()) { "FEC flush timeout is out of range" }
            flush_timeout = trimmed
        }
    }
}
