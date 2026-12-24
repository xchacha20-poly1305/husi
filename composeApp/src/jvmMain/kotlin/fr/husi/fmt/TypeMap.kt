package fr.husi.fmt

import fr.husi.database.ProxyEntity
import fr.husi.ktx.reverse

object TypeMap : HashMap<String, Int>() {
    init {
        this["socks"] = ProxyEntity.TYPE_SOCKS
        this["http"] = ProxyEntity.TYPE_HTTP
        this["ss"] = ProxyEntity.TYPE_SS
        this["snell"] = ProxyEntity.TYPE_SNELL
        this["vmess"] = ProxyEntity.TYPE_VMESS
        this["vless"] = ProxyEntity.TYPE_VLESS
        this["trojan"] = ProxyEntity.TYPE_TROJAN
        this["mieru"] = ProxyEntity.TYPE_MIERU
        this["naive"] = ProxyEntity.TYPE_NAIVE
        this["hysteria"] = ProxyEntity.TYPE_HYSTERIA
        this["ssh"] = ProxyEntity.TYPE_SSH
        this["wg"] = ProxyEntity.TYPE_WG
        this["tuic"] = ProxyEntity.TYPE_TUIC
        this["juicity"] = ProxyEntity.TYPE_JUICITY
        this["direct"] = ProxyEntity.TYPE_DIRECT
        this["anytls"] = ProxyEntity.TYPE_ANYTLS
        this["shadowquic"] = ProxyEntity.TYPE_SHADOWQUIC
        this["shadowtls"] = ProxyEntity.TYPE_SHADOWTLS
        this["trusttunnel"] = ProxyEntity.TYPE_TRUST_TUNNEL
        this["config"] = ProxyEntity.TYPE_CONFIG
        this["masque"] = ProxyEntity.TYPE_MASQUE
        this["netbird"] = ProxyEntity.TYPE_NETBIRD
        this["tailscale"] = ProxyEntity.TYPE_TAILSCALE
        this["tailcat"] = ProxyEntity.TYPE_TAILCAT
        this["ikev2"] = ProxyEntity.TYPE_IKEV2
        this["sstp"] = ProxyEntity.TYPE_SSTP
    }

    val reversed = reverse()

}
