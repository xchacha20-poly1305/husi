package fr.husi.vpn

import fr.husi.proto.daemon.IKEv2EndpointStatus
import fr.husi.proto.daemon.IKEv2TunnelInfo

fun IKEv2EndpointStatus.toState() = IKEv2EndpointState(
    tag = endpointTag,
    state = state,
    stateText = stateText,
    error = error,
    lastError = lastError,
    tunnelInfo = tunnelInfo?.toState(),
)

fun IKEv2TunnelInfo.toState() = IKEv2TunnelInfoState(
    server = server,
    transport = transport,
    localAddress = localAddress,
    remoteAddress = remoteAddress,
    ipv4 = ipv4,
    ipv6 = ipv6,
    dns = dns,
    mtu = mtu,
    connectedSince = connectedSince,
)
