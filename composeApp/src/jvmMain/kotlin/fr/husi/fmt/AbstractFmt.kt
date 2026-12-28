@file:OptIn(ExperimentalStdlibApi::class)
@file:Suppress("UNCHECKED_CAST")

package fr.husi.fmt

import fr.husi.MuxStrategy
import fr.husi.MuxType
import fr.husi.database.DataStore
import fr.husi.fmt.anytls.AnyTLSBean
import fr.husi.fmt.anytls.buildSingBoxOutboundAnyTLSBean
import fr.husi.fmt.anytls.parseAnyTLSOutbound
import fr.husi.fmt.config.ConfigBean
import fr.husi.fmt.direct.DirectBean
import fr.husi.fmt.direct.buildSingBoxOutboundDirectBean
import fr.husi.fmt.http.HttpBean
import fr.husi.fmt.http.parseHttpOutbound
import fr.husi.fmt.hysteria.HysteriaBean
import fr.husi.fmt.hysteria.buildSingBoxOutboundHysteriaBean
import fr.husi.fmt.hysteria.parseHysteria1Outbound
import fr.husi.fmt.hysteria.parseHysteria2Outbound
import fr.husi.fmt.ikev2.IKEv2Bean
import fr.husi.fmt.ikev2.buildSingBoxEndpointIKEv2Bean
import fr.husi.fmt.ikev2.parseIKEv2Endpoint
import fr.husi.fmt.internal.ChainBean
import fr.husi.fmt.internal.ProxySetBean
import fr.husi.fmt.juicity.JuicityBean
import fr.husi.fmt.masque.MASQUEBean
import fr.husi.fmt.masque.buildSingBoxEndpointMASQUEBean
import fr.husi.fmt.masque.parseMASQUEEndpoint
import fr.husi.fmt.mieru.MieruBean
import fr.husi.fmt.naive.NaiveBean
import fr.husi.fmt.naive.buildSingBoxOutboundNaiveBean
import fr.husi.fmt.naive.parseNaiveOutbound
import fr.husi.fmt.openconnect.OpenConnectBean
import fr.husi.fmt.openconnect.buildSingBoxEndpointOpenConnectBean
import fr.husi.fmt.openconnect.parseOpenConnectEndpoint
import fr.husi.fmt.openvpn.OpenVPNBean
import fr.husi.fmt.openvpn.buildSingBoxEndpointOpenVPNBean
import fr.husi.fmt.openvpn.parseOpenVPNEndpoint
import fr.husi.fmt.plugin.CustomPluginBean
import fr.husi.fmt.shadowquic.ShadowQUICBean
import fr.husi.fmt.shadowsocks.ShadowsocksBean
import fr.husi.fmt.shadowsocks.buildSingBoxOutboundShadowsocksBean
import fr.husi.fmt.shadowsocks.parseShadowsocksOutbound
import fr.husi.fmt.shadowtls.ShadowTLSBean
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_ANYTLS
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_HTTP
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_HYSTERIA
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_HYSTERIA2
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_IKEV2_CLIENT
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_MASQUE_CLIENT
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_NAIVE
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_OPENCONNECT
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_OPENVPN_CLIENT
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_SHADOWSOCKS
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_SNELL
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_SOCKS
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_SSH
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_SSTP_CLIENT
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_TAILCAT
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_TROJAN
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_TUIC
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_TRUST_TUNNEL
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_VLESS
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_VMESS
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_WIREGUARD
import fr.husi.fmt.singbox.SingBoxOptions.BrutalOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundECHOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundMultiplexOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundRealityOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundTLSOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundUTLSOptions
import fr.husi.fmt.singbox.TLSFragment
import fr.husi.fmt.singbox.toListable
import fr.husi.fmt.snell.SnellBean
import fr.husi.fmt.snell.buildSingBoxOutboundSnellBean
import fr.husi.fmt.snell.parseSnellOutbound
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.fmt.socks.buildSingBoxOutboundSocksBean
import fr.husi.fmt.socks.parseSocksOutbound
import fr.husi.fmt.ssh.SSHBean
import fr.husi.fmt.ssh.buildSingBoxOutboundSSHBean
import fr.husi.fmt.ssh.parseSSHOutbound
import fr.husi.fmt.sstp.SSTPBean
import fr.husi.fmt.sstp.buildSingBoxEndpointSSTPBean
import fr.husi.fmt.sstp.parseSSTPEndpoint
import fr.husi.fmt.tailscale.TailcatBean
import fr.husi.fmt.netbird.NetBirdBean
import fr.husi.fmt.netbird.exportNetBirdEndpoint
import fr.husi.fmt.netbird.parseNetBirdEndpoint
import fr.husi.fmt.singbox.SingBoxConstants.TYPE_NETBIRD
import fr.husi.fmt.tailscale.TailscaleBean
import fr.husi.fmt.tailscale.buildSingBoxEndpointTailscaleBean
import fr.husi.fmt.tailscale.buildSingBoxOutboundTailcatBean
import fr.husi.fmt.tailscale.parseTailcatOutbound
import fr.husi.fmt.trojan.TrojanBean
import fr.husi.fmt.trusttunnel.TrustTunnelBean
import fr.husi.fmt.trusttunnel.buildSingBoxOutboundTrustTunnelBean
import fr.husi.fmt.trusttunnel.parseTrustTunnelOutbound
import fr.husi.fmt.tuic.TuicBean
import fr.husi.fmt.tuic.buildSingBoxOutboundTuicBean
import fr.husi.fmt.tuic.parseTuicOutbound
import fr.husi.fmt.v2ray.StandardV2RayBean
import fr.husi.fmt.v2ray.VLESSBean
import fr.husi.fmt.v2ray.VMessBean
import fr.husi.fmt.v2ray.buildSingBoxOutboundStandardV2RayBean
import fr.husi.fmt.v2ray.parseStandardV2RayOutbound
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.fmt.wireguard.buildSingBoxEndpointWireGuardBean
import fr.husi.fmt.wireguard.parseWireGuardEndpoint
import fr.husi.ktx.JSONMap
import fr.husi.ktx.b64Decode
import fr.husi.ktx.decodePemBlocks
import fr.husi.ktx.encodePemBlock
import fr.husi.ktx.getBool
import fr.husi.ktx.getIntOrNull
import fr.husi.ktx.getObject
import fr.husi.ktx.getStr
import fr.husi.ktx.kxs
import fr.husi.ktx.toJsonStringKxs
import okio.ByteString.Companion.toByteString

// https://github.com/SagerNet/sing-box/commit/24a429ad91db61dd0c1eb4a39d7d9f051f70ef17
fun migrateDeletedCongestionControl(congestionControl: String): String {
    return when (congestionControl) {
        "bbr_standard", "bbr_variant", "bbr_meta_v1", "bbr_quiche",
        "bbr2", "bbr2_aggressive",
            -> "bbr"

        else -> congestionControl
    }
}

fun migrateLegacyTlsFragment(fragment: Boolean, recordFragment: Boolean): String {
    return when {
        fragment -> SingBoxConstants.TLS_FRAGMENT_SEGMENT
        recordFragment -> SingBoxConstants.TLS_FRAGMENT_RECORD
        else -> ""
    }
}

private fun parseTlsFragmentOption(value: Any): String? {
    if (value is Boolean) {
        return ifOrNull(value) { SingBoxConstants.TLS_FRAGMENT_SEGMENT }
    }
    return when (val raw = value.toString()) {
        "true" -> SingBoxConstants.TLS_FRAGMENT_SEGMENT
        "false", "" -> null
        else -> raw
    }
}

private const val PEM_TYPE_ECH_CONFIGS = "ECH CONFIGS"

fun String.toECHOneLine(): String {
    val der = decodePemBlocks(this).firstOrNull() ?: b64Decode().toByteString()
    return der.base64()
}

fun String.toECHPem(): String {
    return encodePemBlock(PEM_TYPE_ECH_CONFIGS, b64Decode().toByteString()).trimEnd('\n')
}

fun AbstractBean.toJsonStringKxs(): String = when (this) {
    is AnyTLSBean -> kxs.encodeToString(this)
    is ConfigBean -> kxs.encodeToString(this)
    is CustomPluginBean -> kxs.encodeToString(this)
    is DirectBean -> kxs.encodeToString(this)
    is HttpBean -> kxs.encodeToString(this)
    is HysteriaBean -> kxs.encodeToString(this)
    is ChainBean -> kxs.encodeToString(this)
    is ProxySetBean -> kxs.encodeToString(this)
    is JuicityBean -> kxs.encodeToString(this)
    is MieruBean -> kxs.encodeToString(this)
    is MASQUEBean -> kxs.encodeToString(this)
    is NaiveBean -> kxs.encodeToString(this)
    is OpenConnectBean -> kxs.encodeToString(this)
    is OpenVPNBean -> kxs.encodeToString(this)
    is IKEv2Bean -> kxs.encodeToString(this)
    is SSTPBean -> kxs.encodeToString(this)
    is ShadowQUICBean -> kxs.encodeToString(this)
    is ShadowsocksBean -> kxs.encodeToString(this)
    is ShadowTLSBean -> kxs.encodeToString(this)
    is SnellBean -> kxs.encodeToString(this)
    is SOCKSBean -> kxs.encodeToString(this)
    is SSHBean -> kxs.encodeToString(this)
    is TailcatBean -> kxs.encodeToString(this)
    is NetBirdBean -> kxs.encodeToString(this)
    is TailscaleBean -> kxs.encodeToString(this)
    is TrojanBean -> kxs.encodeToString(this)
    is TrustTunnelBean -> kxs.encodeToString(this)
    is TuicBean -> kxs.encodeToString(this)
    is VLESSBean -> kxs.encodeToString(this)
    is VMessBean -> kxs.encodeToString(this)
    is WireGuardBean -> kxs.encodeToString(this)
    else -> error("impossible bean type: ${this.javaClass.simpleName}")
}

suspend fun buildSingBoxOutbound(bean: AbstractBean): String = when (bean) {
    is ConfigBean -> bean.config // What if full config?
    is DirectBean -> kxs.encodeToString(buildSingBoxOutboundDirectBean(bean).apply { tag = bean.name })
    is StandardV2RayBean ->
        buildSingBoxOutboundStandardV2RayBean(bean).apply { tag = bean.name }.toJsonStringKxs()

    is HysteriaBean ->
        buildSingBoxOutboundHysteriaBean(bean).apply { tag = bean.name }.toJsonStringKxs()

    is ShadowsocksBean ->
        kxs.encodeToString(buildSingBoxOutboundShadowsocksBean(bean).apply { tag = bean.name })

    is SnellBean ->
        kxs.encodeToString(buildSingBoxOutboundSnellBean(bean).apply { tag = bean.name })

    is SOCKSBean -> kxs.encodeToString(buildSingBoxOutboundSocksBean(bean).apply { tag = bean.name })
    is SSHBean -> kxs.encodeToString(buildSingBoxOutboundSSHBean(bean).apply { tag = bean.name })
    is TuicBean -> kxs.encodeToString(buildSingBoxOutboundTuicBean(bean).apply { tag = bean.name })
    is WireGuardBean ->
        kxs.encodeToString(buildSingBoxEndpointWireGuardBean(bean).apply { tag = bean.name })

    is OpenConnectBean ->
        kxs.encodeToString(buildSingBoxEndpointOpenConnectBean(bean).apply { tag = bean.name })

    is OpenVPNBean ->
        kxs.encodeToString(buildSingBoxEndpointOpenVPNBean(bean).apply { tag = bean.name })

    is IKEv2Bean ->
        kxs.encodeToString(buildSingBoxEndpointIKEv2Bean(bean).apply { tag = bean.name })

    is SSTPBean ->
        kxs.encodeToString(buildSingBoxEndpointSSTPBean(bean).apply { tag = bean.name })

    is MASQUEBean ->
        kxs.encodeToString(buildSingBoxEndpointMASQUEBean(bean).apply { tag = bean.name })

    is NetBirdBean -> exportNetBirdEndpoint(bean)

    is TailscaleBean ->
        kxs.encodeToString(buildSingBoxEndpointTailscaleBean(bean).apply { tag = bean.name })

    is TailcatBean ->
        kxs.encodeToString(buildSingBoxOutboundTailcatBean(bean).apply { tag = bean.name })

    is AnyTLSBean ->
        kxs.encodeToString(buildSingBoxOutboundAnyTLSBean(bean).apply { tag = bean.name })

    is NaiveBean ->
        kxs.encodeToString(buildSingBoxOutboundNaiveBean(bean).apply { tag = bean.name })

    is TrustTunnelBean ->
        kxs.encodeToString(buildSingBoxOutboundTrustTunnelBean(bean).apply { tag = bean.name })

    else -> error("invalid bean: ${bean.javaClass.simpleName}")
}

suspend fun buildSingBoxMux(bean: AbstractBean): OutboundMultiplexOptions? {
    if (!bean.serverMux) return null

    return OutboundMultiplexOptions().apply {
        enabled = true
        padding = bean.serverMuxPadding
        protocol = when (bean.serverMuxType) {
            MuxType.H2MUX -> "h2mux"
            MuxType.SMUX -> "smux"
            MuxType.YAMUX -> "yamux"
            else -> throw IllegalArgumentException("unknown mux type: ${bean.serverMuxType}")
        }

        if (bean.serverBrutal) {
            max_connections = 1
            brutal = BrutalOptions().apply {
                enabled = true
                up_mbps = -1 // need kernel module
                down_mbps = DataStore.downloadSpeed.get()
            }
        } else when (bean.serverMuxStrategy) {
            MuxStrategy.MAX_CONNECTIONS -> max_connections = bean.serverMuxNumber
            MuxStrategy.MIN_STREAMS -> min_streams = bean.serverMuxNumber
            MuxStrategy.MAX_STREAMS -> max_streams = bean.serverMuxNumber
            else -> throw IllegalStateException("unknown mux strategy: ${bean.serverMuxStrategy}")
        }
    }
}

fun buildHeader(raw: String): Map<String, MutableList<String>> {
    return raw.lines().mapNotNull { line ->
        val pair = line.split(":", limit = 2)
        ifOrNull(pair.size == 2) {
            pair[0].trim() to mutableListOf(pair[1].trim())
        }
    }.toMap()
}

fun parseOutbound(json: JSONMap): AbstractBean? = when (json["type"].toString()) {
    TYPE_SOCKS -> parseSocksOutbound(json)

    TYPE_HTTP -> parseHttpOutbound(json)

    TYPE_SHADOWSOCKS -> parseShadowsocksOutbound(json)

    TYPE_SNELL -> parseSnellOutbound(json)

    TYPE_VMESS, TYPE_VLESS, TYPE_TROJAN -> parseStandardV2RayOutbound(json)

    TYPE_WIREGUARD -> parseWireGuardEndpoint(json)

    TYPE_OPENCONNECT -> parseOpenConnectEndpoint(json)

    TYPE_OPENVPN_CLIENT -> parseOpenVPNEndpoint(json)

    TYPE_IKEV2_CLIENT -> parseIKEv2Endpoint(json)

    TYPE_SSTP_CLIENT -> parseSSTPEndpoint(json)

    TYPE_MASQUE_CLIENT -> parseMASQUEEndpoint(json)

    TYPE_NETBIRD -> parseNetBirdEndpoint(json)
    TYPE_TAILCAT -> parseTailcatOutbound(json)

    TYPE_HYSTERIA -> parseHysteria1Outbound(json)

    TYPE_HYSTERIA2 -> parseHysteria2Outbound(json)

    TYPE_TUIC -> parseTuicOutbound(json)

    TYPE_SSH -> parseSSHOutbound(json)

    TYPE_ANYTLS -> parseAnyTLSOutbound(json)

    TYPE_TRUST_TUNNEL -> parseTrustTunnelOutbound(json)

    TYPE_NAIVE -> parseNaiveOutbound(json)

    else -> null
}

/**
 * Parses a JSON map and updates the properties of the AbstractBean.
 *
 * This function iterates over the entries in the provided JSON map and updates the properties of the AbstractBean
 * based on the keys and values found. If a key does not match any known property, the unmatched callback is invoked.
 *
 * @param json The JSON map to parse.
 * @param unmatched A callback function to handle entries that do not match any known property.
 */
fun AbstractBean.parseBoxOutbound(json: JSONMap, unmatched: (key: String, value: Any) -> Unit) {
    // Note:
    // Use .toString().to*() instead of as.
    // because all integer will turn to Long.

    for (entry in json) {
        val value = entry.value ?: continue

        when (val key = entry.key) {
            "tag" -> name = value.toString()
            "server" -> serverAddress = value.toString()
            "server_port" -> serverPort = value.toString().toIntOrNull() ?: 443

            "multiplex" -> {
                val mux = (value as JSONMap)
                if (mux.getBool("enabled") != true) continue

                serverMux = true
                serverMuxPadding = mux.getBool("padding") == true
                serverMuxType = when (mux.getStr("protocol")) {
                    "smux" -> MuxType.SMUX
                    "yamux" -> MuxType.YAMUX
                    else -> MuxType.H2MUX
                }

                serverBrutal = mux.getObject("brutal")?.getBool("enabled") == true

                mux.getIntOrNull("max_connections")?.takeIf { it > 0 }?.let {
                    serverMuxStrategy = MuxStrategy.MAX_CONNECTIONS
                    serverMuxNumber = it
                    continue
                }
                mux.getIntOrNull("min_streams")?.takeIf { it > 0 }?.let {
                    serverMuxStrategy = MuxStrategy.MIN_STREAMS
                    serverMuxNumber = it
                    continue
                }
                mux.getIntOrNull("max_streams")?.takeIf { it > 0 }?.let {
                    serverMuxStrategy = MuxStrategy.MAX_STREAMS
                    serverMuxNumber = it
                }
            }

            else -> unmatched(key, value)
        }
    }
}

fun parseHeader(header: Map<*, *>): Map<String, MutableList<String>> {
    val builder = LinkedHashMap<String, MutableList<String>>(header.size)
    for (entry in header) {
        // http headers are case-insensitive, so we lowercase the key.
        val key = entry.key.toString().lowercase()
        val value = when (val entryValue = entry.value) {
            is List<*> -> {
                entryValue.map { it.toString() }.toMutableList()
            }

            else -> {
                mutableListOf(entryValue.toString())
            }
        }
        builder[key] = value
    }
    return builder
}

/**
 * Converts a given value to a mutable list of a specified type.
 *
 * This function takes an input value and attempts to convert it to a mutable list of the specified type [T].
 * If the value is null, it returns null. If the value is already a list, it maps the elements to the specified type [T]
 * and returns a mutable list. If the value is of type [T], it returns a mutable list containing that single value.
 * If the value is not of type [T] or a list, it attempts to cast the value to [T] and returns a mutable list containing it.
 *
 * @param T The type of elements in the resulting list.
 * @param value The value to be converted to a mutable list.
 * @return A mutable list of type [T] or null if the input value is null.
 */
inline fun <reified T : Any> listable(value: Any?): MutableList<T>? = when (value) {
    null -> null
    is List<*> -> value.filterIsInstance<T>().toMutableList()
    is T -> mutableListOf(value)
    else -> (value as? T)?.let { mutableListOf(it) }
}

fun parseBoxUot(field: Any?): Boolean {
    if (field as? Boolean == true) return true
    return (field as? JSONMap)?.getBool("enabled") == true
}

fun parseBoxTLS(field: JSONMap): OutboundTLSOptions = OutboundTLSOptions().apply {
    var legacyRecordFragment = false
    for (entry in field) {
        val value = entry.value ?: continue

        when (entry.key) {
            "enabled" -> enabled = value.toString().toBoolean()
            "server_name" -> server_name = value.toString()
            "insecure" -> insecure = value.toString().toBoolean()
            "disable_sni" -> disable_sni = value.toString().toBoolean()

            "alpn" -> alpn = listable<String>(value)?.toListable()

            "certificate" -> certificate = listable<String>(value)?.toListable()
            "certificate_sha256" -> certificate_sha256 = listable<String>(value)?.toListable()
            "certificate_public_key_sha256" -> {
                certificate_public_key_sha256 = listable<String>(value)?.toListable()
            }

            "client_certificate" -> client_certificate = listable<String>(value)?.toListable()
            "client_key" -> client_key = listable<String>(value)?.toListable()

            "fragment" -> fragment = parseTlsFragmentOption(value)?.let(::TLSFragment)
            "fragment_fallback_delay" -> fragment_fallback_delay = value.toString()
            "record_fragment" -> legacyRecordFragment = value.toString().toBoolean()

            "spoof" -> spoof = value.toString()
            "spoof_method" -> spoof_method = value.toString()
            "spoof_ttl" -> spoof_ttl = value.toString().toIntOrNull()

            "utls" -> {
                val utlsField = value as JSONMap
                utls = OutboundUTLSOptions().also {
                    it.enabled = utlsField.getBool("enabled")
                    it.fingerprint = utlsField.getStr("fingerprint")
                }
            }

            "ech" -> {
                val echField = value as JSONMap
                ech = OutboundECHOptions().also {
                    it.enabled = echField.getBool("enabled")
                    it.config = listable<String>(echField["config"])?.toListable()
                    it.query_server_name = echField.getStr("query_server_name")
                }
            }

            "reality" -> {
                val realityField = value as JSONMap
                reality = OutboundRealityOptions().also {
                    it.enabled = realityField.getBool("enabled")
                    it.public_key = realityField.getStr("public_key")
                    it.short_id = realityField.getStr("short_id")
                }
            }
        }
    }
    if (fragment?.method.isNullOrBlank() && legacyRecordFragment) {
        fragment = TLSFragment(SingBoxConstants.TLS_FRAGMENT_RECORD)
    }
}
