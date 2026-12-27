package fr.husi.fmt.mieru

import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.isIpAddress
import fr.husi.ktx.queryParameterNotBlank
import fr.husi.ktx.kxs
import fr.husi.ktx.toJsonStringKxs
import fr.husi.logLevelString
import fr.husi.proto.mieru.ClientConfig
import fr.husi.proto.mieru.MultiplexingLevel
import fr.husi.proto.mieru.TransportProtocol
import io.github.xchacha20_poly1305.kpuri.Url
import io.github.xchacha20_poly1305.kpuri.buildUrl
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okio.ByteString.Companion.decodeBase64

private const val MIERU_STANDARD_SCHEME = "mieru://"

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

fun MieruBean.buildMieruConfig(logLevel: Int): String {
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
                        if (finalPort == 0) {
                            put("port", "{{final_port}}")
                        } else {
                            put("port", finalPort)
                        }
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
        put("socks5Port", "{{listen_port}}")
        logLevel.takeIf { it > 0 }?.let {
            put("loggingLevel", logLevelString(it).uppercase())
        }
        putJsonObject("advancedSettings") { put("noCheckUpdate", true) }
        putJsonArray("profiles") { add(profile) }
    }.toJsonStringKxs()
        .replace("\"{{listen_port}}\"", "{{listen_port}}")
        .replace("\"{{final_port}}\"", "{{final_port}}")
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

private data class MieruEndpointKey(
    val host: String,
    val port: Int,
    val protocol: String,
)

// https://github.com/enfein/mieru/blob/adc9a97a613353578f06784b2cd61f3816e4cc69/pkg/appctl/url.go#L106
fun parseMieruStandard(link: String): List<MieruBean> {
    require(link.startsWith(MIERU_STANDARD_SCHEME)) { "Unrecognized Mieru standard URL scheme" }
    val encoded = link.removePrefix(MIERU_STANDARD_SCHEME)
    require(encoded.isNotEmpty()) { "Mieru standard URL payload is empty" }
    val bytes = encoded.decodeBase64()
        ?: throw IllegalArgumentException("Mieru standard URL payload is not valid base64")
    val config = ClientConfig.ADAPTER.decode(bytes)
    require(config.profiles.isNotEmpty()) { "Mieru config has no profiles" }

    val beans = ArrayList<MieruBean>()
    for (profile in config.profiles) {
        val user = profile.user
        val profileUsername = user?.name.orEmpty()
        require(profileUsername.isNotEmpty()) { "Mieru user name is empty" }
        val profilePassword = user?.password.orEmpty()
        if (profilePassword.isEmpty()) {
            if (!user?.hashedPassword.isNullOrEmpty()) {
                throw IllegalArgumentException("Mieru hashedPassword without plaintext password is not supported")
            }
            throw IllegalArgumentException("Mieru user password is empty")
        }
        val profileMtu = profile.mtu ?: 0
        require(profileMtu >= 0) { "Invalid Mieru MTU: $profileMtu" }
        val profileMuxNumber = parseMieruMux(profile.multiplexing?.level)
        val profileTrafficPattern = profile.trafficPattern?.encodeByteString()?.base64().orEmpty()
        val profileName = profile.profileName.orEmpty()
        require(profile.servers.isNotEmpty()) { "Mieru profile has no servers" }

        val seenEndpoints = HashSet<MieruEndpointKey>()
        for (server in profile.servers) {
            // Per clientcfg.proto, domainName takes precedence over ipAddress when set.
            val host = server.domainName?.takeIf { it.isNotEmpty() }
                ?: server.ipAddress?.takeIf { it.isNotEmpty() }
                ?: throw IllegalArgumentException("Mieru server has no address")
            require(server.portBindings.isNotEmpty()) { "Mieru server has no port bindings" }
            for (binding in server.portBindings) {
                val bindingProtocol = when (binding.protocol) {
                    TransportProtocol.TCP -> MieruBean.PROTOCOL_TCP
                    TransportProtocol.UDP -> MieruBean.PROTOCOL_UDP
                    else -> throw IllegalArgumentException("Unknown Mieru transport protocol: ${binding.protocol}")
                }
                val singlePort = binding.port
                val portRange = binding.portRange?.takeIf { it.isNotEmpty() }
                require(singlePort == null || portRange == null) {
                    "Mieru port binding cannot set both port and portRange"
                }
                val bindingPort = when {
                    singlePort != null -> {
                        require(singlePort in 1..65535) {
                            "Expected a single Mieru port from 1 to 65535"
                        }
                        singlePort
                    }

                    portRange != null -> parseSinglePortRange(portRange)
                    else -> throw IllegalArgumentException("Mieru port binding has no port")
                }
                if (!seenEndpoints.add(MieruEndpointKey(host, bindingPort, bindingProtocol))) {
                    continue
                }
                beans.add(
                    MieruBean().apply {
                        name = profileName
                        serverAddress = host
                        serverPort = bindingPort
                        protocol = bindingProtocol
                        username = profileUsername
                        password = profilePassword
                        mtu = profileMtu
                        serverMuxNumber = profileMuxNumber
                        trafficPattern = profileTrafficPattern
                    },
                )
            }
        }
    }
    return beans
}

private fun parseSinglePortRange(value: String): Int {
    val parts = value.split('-')
    require(parts.size == 2) { "Invalid Mieru port range: $value" }
    val begin = parseMieruPort(parts[0])
    val end = parseMieruPort(parts[1])
    require(begin <= end) { "Invalid Mieru port range: $value" }
    require(begin == end) { "Mieru port range is not supported: $value" }
    return begin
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

private fun parseMieruMux(level: MultiplexingLevel?): Int = when (level) {
    MultiplexingLevel.MULTIPLEXING_LOW -> 1
    MultiplexingLevel.MULTIPLEXING_MIDDLE -> 2
    MultiplexingLevel.MULTIPLEXING_HIGH -> 3
    MultiplexingLevel.MULTIPLEXING_OFF -> 4
    else -> 0
}

private fun mieruMuxToString(level: Int): String? = when (level) {
    // 0 is "not set": the field is omitted and mieru uses its default.
    1 -> "MULTIPLEXING_LOW"
    2 -> "MULTIPLEXING_MIDDLE"
    3 -> "MULTIPLEXING_HIGH"
    4 -> "MULTIPLEXING_OFF"
    else -> null
}
