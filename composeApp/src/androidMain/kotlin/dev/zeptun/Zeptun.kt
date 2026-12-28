package dev.zeptun

import android.net.VpnService
import fr.husi.fmt.ZeptunBridge

// The upstream JNI library registers all four methods by name in JNI_OnLoad.
internal object Zeptun {
    init {
        System.loadLibrary("zeptun-jni")
    }

    private external fun nativeStart(service: Any, fd: Int, config: String): Int
    external fun nativeStop()
    private external fun nativeVersion(): String
    private external fun nativeCounter(index: Int): Long

    fun start(service: VpnService, fd: Int, bridge: ZeptunBridge): Int {
        val config = """
            preset = "mobile"
            [tun]
            mtu = ${bridge.mtu}
            configure = false
            [stack]
            mode = "userspace"
            icmp = "drop"
            [handler]
            kind = "socks5"
            [handler.socks5]
            server = "127.0.0.1:${bridge.port}"
            username = "zeptun"
            password = "${bridge.password}"
            udp = true
            udp_mode = "udp"
            pipeline = false
            optimistic_data = false
            [route]
            auto_route = false
            [dns]
            hijack = false
            systemd_resolved = false
        """.trimIndent()
        return nativeStart(service, fd, config)
    }
}
