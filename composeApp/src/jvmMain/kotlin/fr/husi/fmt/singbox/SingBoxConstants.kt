@file:Suppress("unused", "ConstPropertyName", "SpellCheckingInspection")

package fr.husi.fmt.singbox

import fr.husi.platform.PlatformInfo

object SingBoxConstants {

    const val RULE_SET_TAG_PLACEHOLDER = "{tag}"
    const val RULE_SET_FILE_SUFFIX = ".srs"

    const val NetworkTCP = "tcp"
    const val NetworkUDP = "udp"
    const val NetworkICMP = "icmp"

    const val RULE_SET_FORMAT_BINARY = "binary"
    const val RULE_SET_TYPE_REMOTE = "remote"
    const val RULE_SET_TYPE_LOCAL = "local"

    const val TYPE_TUN = "tun"
    const val TYPE_SELECTOR = "selector"
    const val TYPE_URLTEST = "urltest"
    const val TYPE_MIXED = "mixed"
    const val TYPE_DIRECT = "direct"
    const val TYPE_BLOCK = "block"
    const val TYPE_HTTP = "http"
    const val TYPE_HYSTERIA = "hysteria"
    const val TYPE_HYSTERIA2 = "hysteria2"
    const val TYPE_SHADOWSOCKS = "shadowsocks"
    const val TYPE_SNELL = "snell"
    const val TYPE_PLUGIN = "plugin"
    const val TYPE_SOCKS = "socks"
    const val TYPE_SSH = "ssh"
    const val TYPE_TROJAN = "trojan"
    const val TYPE_TUIC = "tuic"
    const val TYPE_JUICITY = "juicity"
    const val TYPE_MIERU = "mieru"
    const val TYPE_VMESS = "vmess"
    const val TYPE_VLESS = "vless"
    const val TYPE_WIREGUARD = "wireguard"
    const val TYPE_OPENCONNECT = "openconnect"
    const val TYPE_OPENVPN_CLIENT = "openvpn-client"
    const val TYPE_IKEV2_CLIENT = "ikev2-client"
    const val TYPE_SSTP_CLIENT = "sstp-client"
    const val TYPE_SHADOWTLS = "shadowtls"
    const val TYPE_ANYTLS = "anytls"
    const val TYPE_NAIVE = "naive"
    const val TYPE_TRUST_TUNNEL = "trusttunnel"
    const val TYPE_BRIDGE = "bridge"
    const val TYPE_BALANCER = "balancer"
    const val TYPE_MASQUE_CLIENT = "masque-client"
    const val TYPE_NETBIRD = "netbird"
    const val TYPE_TAILSCALE = "tailscale"
    const val TYPE_TAILCAT = "tailcat"

    const val TYPE_API = "api"

    const val TYPE_PROTECT = "protect"
    const val TYPE_ANCHOR = "anchor"

    const val TRANSPORT_WS = "ws"
    const val TRANSPORT_HTTPUPGRADE = "httpupgrade"
    const val TRANSPORT_HTTP = "http"
    const val TRANSPORT_QUIC = "quic"
    const val TRANSPORT_GRPC = "grpc"

    const val TYPE_LOGICAL = "logical"

    const val ACTION_ROUTE = "route"
    const val ACTION_EVALUATE = "evaluate"
    const val ACTION_RESPOND = "respond"
    const val ACTION_BYPASS = "bypass"
    const val ACTION_ROUTE_OPTIONS = "route-options"
    const val ACTION_REJECT = "reject"
    const val ACTION_HIJACK_DNS = "hijack-dns"
    const val ACTION_SNIFF = "sniff"
    const val ACTION_RESOLVE = "resolve"
    const val ACTION_PREDEFINED = "predefined"

    const val RCODE_NOERROR = "NOERROR"

    const val LOGICAL_OR = "or"
    const val LOGICAL_AND = "and"

    const val SNIFF_HTTP = "http"
    const val SNIFF_TLS = "tls"
    const val SNIFF_QUIC = "quic"
    const val SNIFF_STUN = "stun"
    const val SNIFF_DNS = "dns"
    const val SNIFF_WIREGUARD = "wireguard"
    const val SNIFF_TAILSCALE_DISCO = "tailscale-disco"
    const val SNIFF_BITTORRENT = "bittorrent"
    const val SNIFF_DTLS = "dtls"
    const val SNIFF_SSH = "ssh"
    const val SNIFF_RDP = "rdp"
    const val SNIFF_NTP = "ntp"

    const val CLIENT_CHROMIUM = "chromium"
    const val CLIENT_SAFARI = "safari"
    const val CLIENT_FIREFOX = "firefox"
    const val CLIENT_QUIC_GO = "quic-go"
    const val CLIENT_TAILSCALE = "tailscale"
    const val CLIENT_UNKNOWN = "unknown"

    const val STRATEGY_PREFER_IPV6 = "prefer_ipv6"
    const val STRATEGY_PREFER_IPV4 = "prefer_ipv4"
    const val STRATEGY_IPV4_ONLY = "ipv4_only"
    const val STRATEGY_IPV6_ONLY = "ipv6_only"

    const val STRATEGY_DEFAULT = "default"
    const val STRATEGY_HYBRID = "hybrid"
    const val STRATEGY_FALLBACK = "fallback"

    // Custom for URL, not belongs to box.
    const val DNS_TYPE_LOCAL = "local"
    const val DNS_TYPE_OPENCONNECT = "openconnect"
    const val DNS_TYPE_OPENVPN = "openvpn"
    const val DNS_TYPE_IKEV2 = "ikev2"
    const val DNS_TYPE_SSTP = "sstp"
    const val DNS_TYPE_NETBIRD = TYPE_NETBIRD
    const val DNS_TYPE_TAILSCALE = "tailscale"
    const val DNS_TYPE_UDP = "udp"
    const val DNS_TYPE_TCP = "tcp"
    const val DNS_TYPE_TLS = "tls"
    const val DNS_TYPE_HTTPS = "https"
    const val DNS_TYPE_QUIC = "quic"
    const val DNS_TYPE_H3 = "h3"
    const val DNS_TYPE_PREDEFINED = "predefined"
    const val DNS_TYPE_RCODE = "rcode"
    const val DNS_TYPE_FAKEIP = "fakeip"
    const val DNS_TYPE_HOSTS = "hosts"
    const val DNS_TYPE_MDNS = "mdns"

    const val TUN_DNS_MODE_DISABLED = "disabled"
    const val TUN_DNS_MODE_NATIVE = "native"
    const val TUN_DNS_MODE_HIJACK = "hijack"

    const val NETWORK_TYPE_WIFI = "wifi"
    const val NETWORK_TYPE_CELLULAR = "cellular"
    const val NETWORK_TYPE_ETHERNET = "ethernet"
    const val NETWORK_TYPE_OTHER = "other"

    const val FINGERPRINT_CHROME = "chrome"
    const val FINGERPRINT_FIREFOX = "firefox"
    const val FINGERPRINT_EDGE = "edge"
    const val FINGERPRINT_SAFARI = "safari"
    const val FINGERPRINT_360 = "360"
    const val FINGERPRINT_QQ = "qq"
    const val FINGERPRINT_IOS = "ios"
    const val FINGERPRINT_ANDROID = "android"
    const val FINGERPRINT_RANDOM = "random"
    const val FINGERPRINT_RANDOMIZED = "randomized"

    const val TLS_FRAGMENT_SEGMENT = "segment"
    const val TLS_FRAGMENT_DISORDER = "disorder"
    const val TLS_FRAGMENT_RECORD = "record"

    const val TLS_SPOOF_WRONG_SEQUENCE = "wrong-sequence"
    const val TLS_SPOOF_WRONG_CHECKSUM = "wrong-checksum"
    const val TLS_SPOOF_WRONG_ACK = "wrong-ack"
    const val TLS_SPOOF_WRONG_MD5 = "wrong-md5"
    const val TLS_SPOOF_WRONG_TIMESTAMP = "wrong-timestamp"
    const val TLS_SPOOF_WRONG_TTL = "wrong-ttl"

    const val CERTIFICATE_STORE_CHROME = "chrome"
    const val CERTIFICATE_STORE_MOZILLA = "mozilla"

}

fun isTlsSpoofWrongTTLEffective(
    spoofMethod: String,
    isAndroid: Boolean = PlatformInfo.isAndroid,
): Boolean {
    return spoofMethod == SingBoxConstants.TLS_SPOOF_WRONG_TTL ||
        (isAndroid && spoofMethod.isBlank())
}
