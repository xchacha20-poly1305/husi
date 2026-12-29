package fr.husi.ui.vpn

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.Preference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceType
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.proto.daemon.NetBirdEndpointStatus
import fr.husi.proto.daemon.NetBirdPeer
import fr.husi.resources.Res
import fr.husi.resources.disabled
import fr.husi.resources.error
import fr.husi.resources.fiber_smart_record
import fr.husi.resources.last_error
import fr.husi.resources.netbird_devices
import fr.husi.resources.netbird_networks
import fr.husi.resources.netbird_reload
import fr.husi.resources.netbird_status_ended
import fr.husi.resources.not_connected
import fr.husi.resources.outbound_default
import fr.husi.resources.person
import fr.husi.resources.public_icon
import fr.husi.resources.replay
import fr.husi.resources.route
import fr.husi.resources.router
import fr.husi.resources.state
import fr.husi.resources.tailscale_exit_node
import fr.husi.resources.tailscale_expired
import fr.husi.resources.tailscale_reauthenticate
import fr.husi.resources.tailscale_this_device
import fr.husi.resources.vpn_endpoint_unavailable
import fr.husi.resources.vpn_key
import fr.husi.ui.dashboard.vpnAuthStateColor
import fr.husi.ui.dashboard.vpnAuthStateText
import fr.husi.vpn.NETBIRD_EXIT_NODE_DEFAULT
import fr.husi.vpn.NETBIRD_EXIT_NODE_DISABLED
import fr.husi.vpn.NetBirdStatusState
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.VPN_ENDPOINT_STATE_ERROR
import fr.husi.vpn.VpnEndpointState
import fr.husi.vpn.displayName
import fr.husi.vpn.exitNodeSelectionName
import fr.husi.vpn.hasExitNodeOptions
import fr.husi.vpn.normalized
import fr.husi.vpn.peerName
import fr.husi.vpn.toState
import org.jetbrains.compose.resources.stringResource

internal fun LazyListScope.netBirdEndpointContent(
    initialEndpoint: VpnEndpointState,
    statusState: NetBirdStatusState,
    onReload: () -> Unit,
    onLogin: () -> Unit,
    onOpenPeer: (String) -> Unit,
    onOpenExitNode: () -> Unit,
    onOpenNetworks: () -> Unit,
    authCard: (@Composable () -> Unit)? = null,
) {
    val tag = initialEndpoint.tag
    val netBirdEndpoint = statusState.endpoint
    val currentStatus = netBirdEndpoint?.status?.toState() ?: initialEndpoint

    preferenceGroup {
        item("$tag:state", PreferenceType.PREFERENCE) {
            Preference(
                title = { Text(stringResource(Res.string.state)) },
                summary = {
                    Text(
                        text = vpnAuthStateText(currentStatus.state, currentStatus.stateText),
                        color = vpnAuthStateColor(currentStatus.state),
                    )
                },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.fiber_smart_record,
                        color = vpnStateIconColor(currentStatus.state),
                    )
                },
            )
        }
        if (currentStatus.error.isNotEmpty()) {
            item("$tag:error", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.last_error)) },
                    summary = {
                        Text(
                            text = currentStatus.error,
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.error,
                            color = IconMaskColors.IconCoral,
                        )
                    },
                )
            }
        } else if (currentStatus.lastError.isNotEmpty()) {
            item("$tag:last_error", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.last_error)) },
                    summary = {
                        Text(
                            text = currentStatus.lastError,
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.error,
                            color = IconMaskColors.IconCoral,
                        )
                    },
                )
            }
        }
        if (statusState.subscriptionEnded || statusState.subscriptionError != null) {
            item("$tag:subscription_error", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.netbird_reload)) },
                    summary = {
                        Text(
                            text = statusState.subscriptionError
                                ?: stringResource(Res.string.netbird_status_ended),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.replay,
                            color = IconMaskColors.IconCoral,
                        )
                    },
                    onClick = onReload,
                )
            }
        }
        if (netBirdEndpoint != null && !netBirdEndpoint.registered && currentStatus.state == VPN_ENDPOINT_STATE_ERROR) {
            item("$tag:reauthenticate", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_reauthenticate)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.vpn_key,
                            color = IconMaskColors.IconLavender,
                            shape = IconMaskShapes.credential(),
                        )
                    },
                    onClick = onLogin,
                )
            }
        }
        val selfPeer = netBirdEndpoint?.self
        if (selfPeer != null) {
            item("$tag:self", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_this_device)) },
                    summary = { Text(selfPeer.displayName) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.router,
                            color = IconMaskColors.IconLightBlue,
                        )
                    },
                    onClick = { onOpenPeer(selfPeer.publicKey) },
                )
            }
            if (netBirdEndpoint.hasExitNodeOptions) {
                item("$tag:exit_node", PreferenceType.PREFERENCE) {
                    Preference(
                        title = { Text(stringResource(Res.string.tailscale_exit_node)) },
                        summary = { Text(netBirdEndpoint.exitNodeSummaryText()) },
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.public_icon,
                                color = IconMaskColors.IconCyan,
                            )
                        },
                        enabled = !statusState.suspended,
                        onClick = onOpenExitNode,
                    )
                }
            }
            if (netBirdEndpoint.networks.isNotEmpty()) {
                val enabledCount = netBirdEndpoint.networks.count(statusState::isEnabled)
                item("$tag:networks", PreferenceType.PREFERENCE) {
                    Preference(
                        title = { Text(stringResource(Res.string.netbird_networks)) },
                        summary = { Text("$enabledCount/${netBirdEndpoint.networks.size}") },
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.route,
                                color = IconMaskColors.IconLightGreen,
                                shape = IconMaskShapes.route(),
                            )
                        },
                        enabled = !statusState.suspended,
                        onClick = onOpenNetworks,
                    )
                }
            }
        }
    }

    if (authCard != null) {
        item(key = "$tag:auth") {
            authCard()
        }
    }

    if (netBirdEndpoint != null && netBirdEndpoint.peers.isNotEmpty()) {
        item("$tag:devices_header", PreferenceType.CATEGORY) {
            PreferenceCategory {
                Text(stringResource(Res.string.netbird_devices))
            }
        }
        preferenceGroup {
            for (peer in netBirdEndpoint.peers) {
                item("$tag:peer:${peer.publicKey}", PreferenceType.PREFERENCE) {
                    Preference(
                        title = { Text(peer.displayName) },
                        summary = { Text(netBirdPeerRowSummary(peer)) },
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.person,
                                color = netBirdConnectionIconColor(peer.connection),
                            )
                        },
                        onClick = { onOpenPeer(peer.publicKey) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NetBirdEndpointStatus.exitNodeSummaryText(): String {
    val currentExitNode = exitNode
    val active = buildList {
        currentExitNode?.ipv4?.let { add(peerName(it.publicKey)) }
        currentExitNode?.ipv6?.let { add(peerName(it.publicKey)) }
    }
    val selection = currentExitNode?.selection.normalized()
    return when {
        active.isNotEmpty() -> active.distinct().joinToString(", ")
        selection.mode == NETBIRD_EXIT_NODE_DISABLED -> stringResource(Res.string.disabled)
        currentExitNode?.error.orEmpty().isNotEmpty() -> stringResource(Res.string.vpn_endpoint_unavailable)
        selection.mode == NETBIRD_EXIT_NODE_DEFAULT && currentExitNode?.defaultExitNode.orEmpty().isEmpty() ->
            stringResource(Res.string.outbound_default)
        status?.state != VPN_ENDPOINT_STATE_CONNECTED -> exitNodeSelectionName
        else -> stringResource(Res.string.not_connected)
    }
}

@Composable
private fun netBirdPeerRowSummary(peer: NetBirdPeer): String {
    val parts = buildList {
        peer.netBirdIPs.firstOrNull()?.let(::add)
        if (peer.exitNodeOption) add(stringResource(Res.string.tailscale_exit_node))
        if (peer.expired) add(stringResource(Res.string.tailscale_expired))
    }
    return parts.joinToString(separator = " · ")
}

private fun vpnStateIconColor(state: String) = when (state) {
    VPN_ENDPOINT_STATE_CONNECTED -> IconMaskColors.IconLightGreen
    VPN_ENDPOINT_STATE_AUTH_PENDING -> IconMaskColors.IconLightOrange
    VPN_ENDPOINT_STATE_ERROR -> IconMaskColors.IconCoral
    else -> IconMaskColors.IconWarmGray
}
