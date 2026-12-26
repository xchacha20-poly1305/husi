package fr.husi.fmt

object FmtTestConstant {

    const val VMESS_DUCKSOFT_URL =
        "vmess://uuid@example.com:10086?type=ws&security=tls&sni=sni.example.com&host=host.example.com&path=/path&encryption=auto#test-vmess"
    const val VLESS_GRPC_URL =
        "vless://uuid@example.com:443?type=grpc&security=tls&sni=sni.example.com&serviceName=/grpc&flow=xtls-rprx-vision#test-vless"

    const val ANYTLS_URL = "anytls://secret@example.com?sni=edge.example.com&insecure=1"
    const val HTTP_AUTH_TLS_URL = "https://user:pass@example.com:443?sni=sni.example.com#test-node"
    const val HTTPS_DEFAULT_PORT_URL = "https://example.com"
    const val HTTP_DEFAULT_PORT_URL = "http://example.com"
    const val HTTP_CUSTOM_PORT_URL = "http://example.com:8080"

    const val HYSTERIA1_URL =
        "hysteria://example.com:9080?auth=secret&peer=sni.example.com&insecure=1&alpn=hysteria#test"
    const val HYSTERIA1_FAKETCP_URL = "hysteria://example.com:9080?auth=abc&protocol=faketcp"
    const val HYSTERIA2_URL =
        "hysteria2://secret@example.com:9443?sni=sni.example.com&insecure=1#test"
    const val HYSTERIA2_USER_PASS_URL = "hysteria2://user:pass@example.com:9443"

    const val JUICITY_URL =
        "juicity://uuid:password@example.com:8443?sni=sni.example.com&allow_insecure=1&pinned_certchain_sha256=sha256value"
    const val JUICITY_DEFAULT_PORT_URL = "juicity://uuid:password@example.com"

    const val MIERU_URL =
        "mierus://user:pass@example.com:8080?profile=myprofile&mtu=1400&multiplexing=MULTIPLEXING_HIGH"
    // Standard sharing link from upstream mieru docs/client-install.md.
    const val MIERU_STANDARD_URL =
        "mieru://CpsBCgdkZWZhdWx0ElgKBWJhb3ppEg1tYW5saWFucGVuZmVuGkA0MGFiYWM0MGY1OWRhNTVkYWQ2YTk5ODMxYTUxMTY1MjJmYmM4MGUzODViYjFhYjE0ZGM1MmRiMzY4ZjczOGE0Gi8SCWxvY2FsaG9zdBoFCIo0EAIaDRACGgk5OTk5LTk5OTkaBQjZMhABGgUIoCYQASD4CioCCAQSB2RlZmF1bHQYnUYguAgwBTgA"
    const val MIERU_TRAFFIC_PATTERN_BASE64 =
        "CCoQARoECAEQCiIYCAMQASoIMDAwMTAyMDMqCDA0MDUwNjA3"
    const val MIERU_TRAFFIC_PATTERN_URL =
        "mierus://user:pass@example.com?profile=default&traffic-pattern=$MIERU_TRAFFIC_PATTERN_BASE64"
    const val MIERU_TRAFFIC_PATTERN_CONFIG_URL =
        "mierus://user:secret@example.com:8080?traffic-pattern=$MIERU_TRAFFIC_PATTERN_BASE64"

    const val NAIVE_HTTPS_URL =
        "naive+https://user:pass@example.com:443?sni=sni.example.com#test-node"
    const val NAIVE_QUIC_URL = "naive+quic://user:pass@example.com:443?insecure-concurrency=3"

    const val SOCKS5_URL = "socks5://user:pass@example.com:1080#test-node"
    const val SOCKS4_URL = "socks4://example.com"
    const val SOCKS4A_URL = "socks4a://example.com:1234"

    const val SHADOWSOCKS_2022_URL = "ss://2022-blake3-aes-128-gcm:password@example.com:8388#test"
    const val SHADOWSOCKS_UNPADDED_BASE64_URL =
        "ss://YWVzLTI1Ni1nY206WEtGS2wyclVMaklwNzQ@127.0.0.1:8009#JP"

    const val TROJAN_URL =
        "trojan://password@example.com:443?security=tls&sni=sni.example.com&type=ws&path=/ws#test-node"
    const val TROJAN_DEFAULT_TLS_URL = "trojan://password@example.com:443"
    const val TROJAN_DEFAULT_TLS_WITH_QUERY_URL =
        "trojan://password@example.com:443?sni=sni.example.com&alpn=h2,http/1.1&allowInsecure=1"
    const val TROJAN_PEER_URL =
        "trojan://password@example.com:443?security=tls&peer=peer.example.com"

    const val TUIC_URL =
        "tuic://uuid:token@example.com:9443?sni=sni.example.com&congestion_control=bbr&udp_relay_mode=native&alpn=h3&allow_insecure=1&disable_sni=1#test-node"
    const val TUIC_DEFAULT_PORT_URL = "tuic://uuid:token@example.com"

    const val URLTEST_URL = "https://www.gstatic.com/generate_204"

}
