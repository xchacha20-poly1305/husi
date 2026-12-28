@file:Suppress("UNCHECKED_CAST")

package fr.husi.fmt.wireguard

import fr.husi.fmt.listable
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.JSONMap
import fr.husi.ktx.applyDefaultValues
import fr.husi.ktx.b64EncodeOneLine
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.listByLineOrComma
import fr.husi.ktx.splitAddress
import fr.husi.ktx.toPortOrNull
import java.io.StringReader
import org.ini4j.Ini

fun parseWireGuardConfig(conf: String): WireGuardBean {
    val ini = Ini().apply {
        config.apply {
            isMultiSection = true
        }
        load(StringReader(conf))
    }
    val iface = ini["Interface"] ?: error("Missing 'Interface' selection")
    val bean = WireGuardBean()
    val localAddresses = iface.getAll("Address")
    if (localAddresses.isNullOrEmpty()) error("Empty address in 'Interface' selection")
    bean.localAddress = localAddresses.flatMap {
        it.split(",").map { address ->
            address.trim()
        }
    }.joinToString("\n")
    bean.privateKey = iface["PrivateKey"].orEmpty()
    bean.mtu = iface["MTU"]?.toIntOrNull() ?: 1408
    bean.listenPort = iface["ListenPort"]?.toIntOrNull() ?: 0
    val peers = ini.getAll("Peer")
    if (peers.isNullOrEmpty()) error("Missing 'Peer' selections")
    loopPeer@ for (peerSection in peers) {
        val peer = WireGuardPeer()
        for ([keyName, keyValue] in peerSection) {
            when (keyName.lowercase()) {
                "endpoint" -> {
                    val (host, port) = splitAddress(keyValue) ?: continue@loopPeer
                    peer.address = host
                    peer.port = port.toPortOrNull() ?: continue@loopPeer
                }

                "publickey" -> peer.publicKey = keyValue ?: continue@loopPeer
                "presharedkey" -> peer.preSharedKey = keyValue
                "persistentkeepalive" -> {
                    peer.persistentKeepaliveInterval = keyValue.toIntOrNull() ?: 0
                }

                "reserved" -> peer.reserved = keyValue
                "tag" -> peer.tag = keyValue.orEmpty()
            }
        }
        bean.peers.add(peer)
    }
    if (bean.peers.isEmpty()) error("Empty available peer list")
    return bean.applyDefaultValues()
}

fun genReserved(anyStr: String): String {
    try {
        val list = anyStr.listByLineOrComma()
        val bytes = ByteArray(3)
        if (list.size == 3) {
            list.forEachIndexed { index, s ->
                val i = s
                    .replace("[", "")
                    .replace("]", "")
                    .replace(" ", "")
                    .toIntOrNull() ?: return anyStr
                bytes[index] = i.toByte()
            }
            return bytes.b64EncodeOneLine()
        } else {
            return anyStr
        }
    } catch (_: Exception) {
        return anyStr
    }
}

fun buildSingBoxEndpointWireGuardBean(bean: WireGuardBean): SingBoxOptions.Endpoint_WireGuardOptions {
    return SingBoxOptions.Endpoint_WireGuardOptions().apply {
        type = SingBoxConstants.TYPE_WIREGUARD
        congestion_control = bean.congestionControl.blankAsNull()
        peers = bean.peers.map { peer ->
            SingBoxOptions.WireGuardPeer().apply {
                tag = peer.tag.trim().blankAsNull()
                address = peer.address
                port = peer.port
                public_key = peer.publicKey
                pre_shared_key = peer.preSharedKey.blankAsNull()
                peer.persistentKeepaliveInterval.takeIf { it > 0 }?.let {
                    persistent_keepalive_interval = it
                }
                peer.reserved.blankAsNull()?.let { reserved = genReserved(it) }
            }
        }.toMutableList()
        listen_port = bean.listenPort.takeIf { it > 0 }
        address = bean.localAddress.listByLineOrComma().toListable()
        private_key = bean.privateKey
        mtu = bean.mtu
    }
}

fun parseWireGuardEndpoint(json: JSONMap): WireGuardBean? {
    val rawPeers = json["peers"] as? List<*> ?: return null
    val parsedPeers = mutableListOf<WireGuardPeer>()

    for (rawPeer in rawPeers) {
        val peerMap = rawPeer as? JSONMap ?: continue
        val peer = WireGuardPeer()
        for ((key, value) in peerMap) {
            if (value == null) continue
            when (key) {
                "tag" -> peer.tag = value.toString()
                "address" -> peer.address = value.toString()
                "port" -> peer.port = value.toString().toIntOrNull() ?: DEFAULT_WIREGUARD_PORT
                "public_key" -> peer.publicKey = value.toString()
                "pre_shared_key" -> peer.preSharedKey = value.toString()
                "persistent_keepalive_interval" -> value.toString().toIntOrNull()?.let {
                    peer.persistentKeepaliveInterval = it
                }

                "reserved" -> peer.reserved = when (value) {
                    is String -> value

                    is List<*> -> value.joinToString(",") {
                        it.toString().trim()
                    }

                    else -> ""
                }
            }
        }
        parsedPeers.add(peer)
    }
    if (parsedPeers.isEmpty()) return null

    val bean = WireGuardBean()
    bean.name = json["tag"].toString()
    bean.congestionControl = json["congestion_control"]?.toString().orEmpty()
    bean.mtu = json["mtu"]?.toString()?.toIntOrNull() ?: 0
    bean.localAddress = listable<String>(json["address"])?.joinToString("\n").orEmpty()
    bean.listenPort = json["listen_port"]?.toString()?.toIntOrNull() ?: 0
    bean.privateKey = json["private_key"]?.toString().orEmpty()
    bean.peers = parsedPeers

    return bean.applyDefaultValues()
}
