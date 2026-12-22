package fr.husi.fmt.shadowsocks

import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.buildSingBoxMux
import fr.husi.fmt.parseBoxOutbound
import fr.husi.fmt.parseBoxUot
import fr.husi.ktx.JSONMap
import fr.husi.ktx.b64DecodeToString
import fr.husi.ktx.b64EncodeOneLine
import fr.husi.ktx.b64EncodeUrlSafe
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.getIntOrNull
import fr.husi.ktx.getStr
import fr.husi.ktx.substringBetween
import io.github.xchacha20_poly1305.kpuri.Url
import io.github.xchacha20_poly1305.kpuri.UrlBuilder
import io.github.xchacha20_poly1305.kpuri.buildUrl

const val SIMPLE_OBFS = "simple-obfs"
const val OBFS_LOCAL = "obfs-local"

fun ShadowsocksBean.pluginToLocal() {
    if (plugin.startsWith(SIMPLE_OBFS)) {
        plugin = plugin.replaceFirst(SIMPLE_OBFS, OBFS_LOCAL)
    }
}

fun pluginToStandard(plugin: String): String {
    if (plugin.startsWith(OBFS_LOCAL)) return plugin.replaceFirst(OBFS_LOCAL, SIMPLE_OBFS)
    return plugin
}

/**
 * https://shadowsocks.org/doc/sip002.html
 */
fun parseShadowsocks(rawUrl: String): ShadowsocksBean {
    val fixedURL = try {
        // https://shadowsocks.org/doc/configs.html#uri-and-qr-code
        // ss://BASE64-ENCODED-STRING-WITHOUT-PADDING#TAG
        // ss://YmYtY2ZiOnRlc3QvIUAjOkAxOTIuMTY4LjEwMC4xOjg4ODg#example-server
        // Legacy shadosocks-android format

        val content = rawUrl.substringBetween("ss://", "#")
        if (content.contains("@")) {
            // Break: this is not legacy format
            throw IllegalArgumentException()
        }
        val fragment = rawUrl.substringAfter("#", "").blankAsNull()
        val decoded = content.b64DecodeToString()
        // **last** @
        val lastAtIndex = decoded.lastIndexOf('@')
        if (lastAtIndex < 0) throw IllegalArgumentException()
        val userInfo = decoded.take(lastAtIndex)
        val rest = decoded.substring(lastAtIndex + 1)
        val encodedUserInfo = userInfo.b64EncodeOneLine() // Adapt strange char
        var noFragment = "ss://$encodedUserInfo@$rest"
        fragment?.let {
            noFragment += "#$it"
        }
        noFragment
    } catch (_: Exception) {
        rawUrl
    }

    var url = Url.parse(fixedURL)
    if (url.username.isNullOrBlank()) { // fix justmysocks' non-standard link
        url = Url.parse(fixedURL.substringBefore("#").b64DecodeToString()).newBuilder().also {
            it.encodedFragment = fixedURL.substringAfter("#", "")
        }.build()
    }

    val pass = url.password.orEmpty()
    return ShadowsocksBean().apply {
        if (pass.isEmpty()) {
            // ss://cmM0LW1kNTpwYXNzd2Q@192.168.100.1:8888/?plugin=obfs-local%3Bobfs%3Dhttp#Example2
            url.username.orEmpty().b64DecodeToString().let {
                method = it.substringBefore(":")
                password = it.substringAfter(":")
            }
        } else {
            // ss://2022-blake3-aes-256-gcm:YctPZ6U7xPPcU%2Bgp3u%2B0tx%2FtRizJN9K8y%2BuKlW2qjlI%3D@192.168.100.1:8888/?plugin=v2ray-plugin%3Bserver#Example3
            method = url.username.orEmpty()
            password = pass
        }
        serverAddress = url.host.orEmpty()
        serverPort = url.port?.toIntOrNull() ?: 8388
        plugin = url.queryParameter("plugin").orEmpty()
        name = url.fragment.orEmpty()
        pluginToLocal()
    }

}

// https://shadowsocks.org/doc/sip002.html
fun ShadowsocksBean.toUri(): String = buildUrl("ss") {
    encodeShadowsocksUserInfo(this@toUri.password, method)
    host = serverAddress
    port = serverPort.toString()

    if (plugin.isNotBlank()) {
        // The last `/` should be appended if plugin is present,
        // but is optional if only tag is present.
        encodedPath = "/"
        addQueryParameter("plugin", pluginToStandard(plugin))
    }
    if (name.isNotBlank()) fragment = name
}.toString()

fun JSONMap.parseShadowsocks(): ShadowsocksBean {
    return ShadowsocksBean().apply {
        serverAddress = getStr("server").orEmpty()
        serverPort = getIntOrNull("server_port") ?: defaultPort
        password = getStr("password").orEmpty()
        method = getStr("method").orEmpty()
        name = (this@parseShadowsocks["remarks"] as? String).orEmpty()

        val pId = getStr("plugin")
        if (!pId.isNullOrBlank()) {
            plugin = pId + ";" + (this@parseShadowsocks["plugin_opts"] as? String).orEmpty()
            pluginToLocal()
        }
    }
}

suspend fun buildSingBoxOutboundShadowsocksBean(bean: ShadowsocksBean): SingBoxOptions.Outbound_ShadowsocksOptions {
    return SingBoxOptions.Outbound_ShadowsocksOptions().apply {
        type = SingBoxConstants.TYPE_SHADOWSOCKS
        server = bean.serverAddress
        server_port = bean.serverPort
        password = bean.password
        method = bean.method
        if (bean.plugin.isNotBlank()) {
            plugin = bean.plugin.substringBefore(";")
            plugin_opts = bean.plugin.substringAfter(";")
        }
        if (!bean.udpOverTcp) {
            multiplex = buildSingBoxMux(bean)
        }
    }
}

/**
 * Note that encoding userinfo with Base64URL is recommended
 * but optional for Stream and AEAD (SIP004).
 * But for AEAD-2022 (SIP022), userinfo MUST NOT be encoded with Base64URL.
 * When userinfo is not encoded, method and password MUST be percent encoded.
 */
private fun UrlBuilder.encodeShadowsocksUserInfo(pass: String, method: String) {
    if (method.startsWith("2022-")) {
        username = method
        password = pass
        return
    }

    // use base64 to stay compatible
    username = "${method}:${pass}".b64EncodeUrlSafe()
}

fun parseShadowsocksOutbound(json: JSONMap): ShadowsocksBean = ShadowsocksBean().apply {
    var pluginName = ""
    var pluginOpts = ""

    parseBoxOutbound(json) { key, value ->
        when (key) {
            "password" -> password = value.toString()
            "method" -> method = value.toString()
            "plugin" -> pluginName = value.toString()
            "plugin_opts" -> pluginOpts = value.toString()
            "udp_over_tcp" -> udpOverTcp = parseBoxUot(value)
        }
    }

    if (pluginName.isNotBlank()) {
        plugin = "$pluginName;$pluginOpts"
    }
    pluginToLocal()
}
