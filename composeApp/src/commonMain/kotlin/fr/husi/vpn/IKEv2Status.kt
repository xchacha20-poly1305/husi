package fr.husi.vpn

data class IKEv2TunnelInfoState(
    val server: String,
    val transport: String,
    val localAddress: String,
    val remoteAddress: String,
    val ipv4: List<String>,
    val ipv6: List<String>,
    val dns: List<String>,
    val mtu: Int,
    /** Unix seconds, zero when unset. */
    val connectedSince: Long,
)

data class IKEv2EndpointState(
    val tag: String,
    val state: String,
    val stateText: String,
    val error: String,
    val lastError: String,
    val tunnelInfo: IKEv2TunnelInfoState?,
)
