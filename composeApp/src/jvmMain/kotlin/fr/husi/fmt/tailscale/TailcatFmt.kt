package fr.husi.fmt.tailscale

import fr.husi.fmt.listable
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.SingBoxOptions.DERPServerOptions
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.JSONMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.isIpAddress
import fr.husi.ktx.kxs
import fr.husi.ktx.listByLineOrComma
import fr.husi.ktx.toJSONMap
import fr.husi.ktx.toJsonElementKxs
import okio.ByteString.Companion.decodeHex

fun buildSingBoxOutboundTailcatBean(bean: TailcatBean): SingBoxOptions.Outbound_TailcatOptions {
    return SingBoxOptions.Outbound_TailcatOptions().apply {
        type = SingBoxConstants.TYPE_TAILCAT
        private_key = bean.privateKey.blankAsNull()
        server_public_key = bean.serverPublicKey
        server_disco_key = bean.serverDiscoKey
        pre_shared_key = bean.preSharedKey.blankAsNull()
        val servers = bean.derpServers.lines().flatMap { line ->
            if (line.trimStart().startsWith("{")) {
                listOf(kxs.decodeFromString<DERPServerOptions>(line))
            } else {
                line.listByLineOrComma().map { DERPServerOptions().apply { server = it } }
            }
        }
        if (servers.isEmpty()) {
            derp_map_url = bean.derpMapURL.blankAsNull()
            derp_region = bean.derpRegion.takeIf { it > 0 }
        } else {
            derp_servers = servers.toListable()
        }
    }
}

fun parseTailcatOutbound(json: JSONMap): TailcatBean = TailcatBean().apply {
    for ((key, value) in json) {
        if (value == null) continue
        when (key) {
            "tag" -> name = value.toString()
            "private_key" -> privateKey = value.toString()
            "server_public_key" -> serverPublicKey = value.toString()
            "server_disco_key" -> serverDiscoKey = value.toString()
            "pre_shared_key" -> preSharedKey = value.toString()
            "derp_map_url" -> derpMapURL = value.toString()
            "derp_region" -> derpRegion = value.toString().toIntOrNull() ?: 0
            "derp_servers" -> derpServers = listable<Any>(value).orEmpty()
                .flatMap(::derpServerLines)
                .joinToString("\n")
        }
    }
}

private fun derpServerLines(value: Any): List<String> {
    if (value is String) return listOf(value)
    if (value !is Map<*, *>) return emptyList()
    val server = value["server"] as? String
    if (server != null) {
        return listOf(if (value.size == 1) server else toJSONMap(value).toJsonElementKxs().toString())
    }

    // Legacy DERP entries can pin both IP families under one TLS hostname.
    val host = value["host"] as? String ?: return emptyList()
    val addresses = listOfNotNull(value["ipv4"] as? String, value["ipv6"] as? String)
        .filter { it.isIpAddress() }
        .ifEmpty { listOf(host) }
    val certName = (value["cert_name"] as? String)?.blankAsNull()
    val tls = mutableMapOf<String, Any>()
    if (certName != null && certName.startsWith("sha256-raw:")) {
        tls["certificate_sha256"] = certName.removePrefix("sha256-raw:").decodeHex().base64()
    } else if (certName != null) {
        tls["server_name"] = certName
    }
    if (addresses.any { it != host }) tls.putIfAbsent("server_name", host)
    return addresses.map { address ->
        val options = mutableMapOf<String, Any>("server" to address)
        value["derp_port"]?.let { options["server_port"] = it }
        value["stun_port"]?.let { options["stun_port"] = it }
        if (tls.isNotEmpty()) options["tls"] = tls
        if (options.size == 1) address else options.toJsonElementKxs().toString()
    }
}
