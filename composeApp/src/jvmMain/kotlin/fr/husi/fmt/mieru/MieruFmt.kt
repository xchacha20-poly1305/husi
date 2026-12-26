package fr.husi.fmt.mieru

import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.isIpAddress
import fr.husi.ktx.queryParameterNotBlank
import fr.husi.ktx.kxs
import fr.husi.ktx.toJsonStringKxs
import fr.husi.logLevelString
import io.github.xchacha20_poly1305.kpuri.Url
import io.github.xchacha20_poly1305.kpuri.buildUrl
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

fun buildSingBoxOutboundMieruBean(bean: MieruBean): SingBoxOptions.Outbound_MieruOptions {
    return SingBoxOptions.Outbound_MieruOptions().apply {
        type = SingBoxConstants.TYPE_MIERU
        server = bean.serverAddress
        server_port = bean.serverPort
        username = bean.username
        password = bean.password
        multiplexing = mieruMuxToString(bean.serverMuxNumber)?.removePrefix("MULTIPLEXING_")?.lowercase()
        traffic_pattern = bean.encodedTrafficPattern()
    }
}

private fun MieruBean.encodedTrafficPattern(): String? = trafficPattern.blankAsNull()?.let { pattern ->
    if (pattern.trimStart().startsWith("{")) {
        encodeMieruTrafficPattern(pattern)
    } else {
        pattern
    }
}

fun MieruBean.buildMieruConfig(port: Int, logLevel: Int): String {
    if (password.isEmpty()) error("mieru password is empty")
    val profile = buildJsonObject {
        put("profileName", "default")
        putJsonObject("user") {
            put("name", username)
            put("password", password)
        }
        putJsonArray("servers") {
            addJsonObject {
                putJsonArray("portBindings") {
                    addJsonObject {
                        put("port", finalPort)
                        put("protocol", protocol.uppercase())
                    }
                }
                // mieru refuses to parse a domain name in the ipAddress field.
                if (finalAddress.isIpAddress()) {
                    put("ipAddress", finalAddress)
                } else {
                    put("domainName", finalAddress)
                }
            }
        }
        put("mtu", mtu)
        mieruMuxToString(serverMuxNumber)?.let { level ->
            putJsonObject("multiplexing") { put("level", level) }
        }
        // Keep the plugin on the standard handshake for compatibility with SOCKS clients.
        // https://codeberg.org/xchacha20-poly1305/husi/issues/114
        put("handshakeMode", "HANDSHAKE_STANDARD")
        trafficPattern.blankAsNull()?.let { pattern ->
            put(
                "trafficPattern",
                runCatching {
                    pattern.parseMieruTrafficPattern()
                }.getOrElse { _ ->
                    decodeMieruTrafficPattern(pattern)
                },
            )
        }
    }
    return buildJsonObject {
        put("activeProfile", "default")
        put("socks5Port", port)
        logLevel.takeIf { it > 0 }?.let {
            put("loggingLevel", logLevelString(it).uppercase())
        }
        putJsonObject("advancedSettings") { put("noCheckUpdate", true) }
        putJsonArray("profiles") { add(profile) }
    }.toJsonStringKxs()
}

private fun String.parseMieruTrafficPattern(): JsonElement {
    val root = kxs.parseToJsonElement(this) as? JsonObject
        ?: error("mieru traffic pattern is not a JSON object")
    return root["trafficPattern"] ?: root
}

// https://github.com/enfein/mieru/blob/b1cd50fabb2f893c7878388767d97370dbb7a660/pkg/appctl/url.go#L51
fun parseMieru(link: String): MieruBean = MieruBean().apply {
    val url = Url.parse(link)
    username = url.username.orEmpty()
    password = url.password.orEmpty()
    serverAddress = url.host.orEmpty()
    val ports = url.queryParameterValues("port")
    val protocols = url.queryParameterValues("protocol")
    require(ports.size <= 1 && protocols.size <= 1) { "Mieru supports only one port binding" }
    val legacyPort = url.port?.let(::parseMieruPort)
    val queryPort = ports.singleOrNull()?.let(::parseMieruPort)
    require(legacyPort == null || queryPort == null || legacyPort == queryPort) {
        "Conflicting Mieru ports"
    }
    serverPort = queryPort ?: legacyPort ?: defaultPort
    protocol = protocols.singleOrNull()?.uppercase() ?: MieruBean.PROTOCOL_TCP
    require(protocol == MieruBean.PROTOCOL_TCP || protocol == MieruBean.PROTOCOL_UDP) {
        "Unknown Mieru transport protocol: $protocol"
    }

    name = url.queryParameter("profile").orEmpty()
    mtu = url.queryParameterNotBlank("mtu")?.toIntOrNull() ?: 0
    serverMuxNumber = url.queryParameter("multiplexing")?.let {
        parseMieruMux(it)
    } ?: 0
    trafficPattern = url.queryParameter("traffic-pattern").orEmpty()
}

private fun parseMieruPort(value: String): Int {
    val port = value.toIntOrNull()
    require(port != null && port in 1..65535) { "Expected a single Mieru port from 1 to 65535" }
    return port
}

fun MieruBean.toUri(): String = buildUrl("mierus") {
    username = this@toUri.username
    password = this@toUri.password
    host = serverAddress
    addQueryParameter("port", serverPort.toString())
    addQueryParameter("protocol", protocol.uppercase())

    name.takeIf { it.isNotBlank() }?.let {
        addQueryParameter("profile", it)
    }
    mtu.takeIf { it > 0 }?.let {
        addQueryParameter("mtu", it.toString())
    }
    serverMuxNumber.takeIf { it > 0 }?.let {
        addQueryParameter("multiplexing", mieruMuxToString(it))
    }
    encodedTrafficPattern()?.let { addQueryParameter("traffic-pattern", it) }
}.toString()

private fun parseMieruMux(link: String): Int? = when (link) {
    "MULTIPLEXING_DEFAULT" -> 0
    "MULTIPLEXING_OFF" -> 4
    "MULTIPLEXING_LOW" -> 1
    "MULTIPLEXING_MIDDLE" -> 2
    "MULTIPLEXING_HIGH" -> 3
    else -> null
}

private fun mieruMuxToString(level: Int): String? = when (level) {
    // 0 is "not set": the field is omitted and mieru uses its default.
    1 -> "MULTIPLEXING_LOW"
    2 -> "MULTIPLEXING_MIDDLE"
    3 -> "MULTIPLEXING_HIGH"
    4 -> "MULTIPLEXING_OFF"
    else -> null
}
