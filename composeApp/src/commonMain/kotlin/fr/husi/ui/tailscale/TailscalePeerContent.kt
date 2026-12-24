package fr.husi.ui.tailscale

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.Preference
import fr.husi.compose.PreferenceType
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.compose.setPlainText
import fr.husi.ktx.formatBytes
import fr.husi.resources.Res
import fr.husi.resources.action_copy
import fr.husi.resources.active
import fr.husi.resources.computer_cancel
import fr.husi.resources.content_copy
import fr.husi.resources.copy_success
import fr.husi.resources.details
import fr.husi.resources.dns
import fr.husi.resources.ipv4
import fr.husi.resources.ipv6
import fr.husi.resources.person
import fr.husi.resources.send
import fr.husi.resources.tailscale_exit_node
import fr.husi.resources.tailscale_expired
import fr.husi.resources.tailscale_hostname
import fr.husi.resources.tailscale_key_expiry
import fr.husi.resources.tailscale_last_seen
import fr.husi.resources.tailscale_logout
import fr.husi.resources.tailscale_magic_dns
import fr.husi.resources.tailscale_os
import fr.husi.resources.tailscale_reauthenticate
import fr.husi.resources.tailscale_received
import fr.husi.resources.tailscale_shared_in
import fr.husi.resources.tailscale_ssh
import fr.husi.resources.tailscale_ssh_summary
import fr.husi.resources.tailscale_transmitted
import fr.husi.resources.terminal
import fr.husi.resources.tools_network
import fr.husi.resources.vpn_key
import fr.husi.tailscale.TAILSCALE_STATE_RUNNING
import fr.husi.tailscale.TailscaleEndpointState
import fr.husi.tailscale.TailscalePeerState
import fr.husi.tailscale.TailscalePingState
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.ui.StringOrRes
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

internal fun LazyListScope.tailscalePeerContent(
    endpoint: TailscaleEndpointState,
    peer: TailscalePeerState,
    ping: TailscalePingState,
    supportsReauthenticate: Boolean,
    canSSH: Boolean,
    canSend: Boolean,
    dragging: Boolean,
    dropModifier: Modifier,
    onStartPing: () -> Unit,
    onStopPing: () -> Unit,
    onSsh: () -> Unit,
    onSendFiles: () -> Unit,
    onReauthenticate: () -> Unit,
    onLogout: () -> Unit,
    sendSessions: LazyListScope.() -> Unit = {},
) {
    val isSelf = endpoint.selfPeer?.id == peer.id
    preferenceGroup {
        if (isSelf && endpoint.networkName.isNotEmpty()) {
            item("network_name", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tools_network)) },
                    summary = { Text(endpoint.networkName) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.dns,
                            color = IconMaskColors.IconLightBlue,
                        )
                    },
                )
            }
        }
        if (peer.dnsName.isNotEmpty()) {
            item("dns_name", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_magic_dns)) },
                    summary = { Text(peer.dnsName) },
                    widgetContainer = { CopyButton(peer.dnsName) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.dns,
                            color = IconMaskColors.IconCyan,
                        )
                    },
                )
            }
        }
        if (peer.hostName.isNotEmpty()) {
            item("host_name", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_hostname)) },
                    summary = { Text(peer.hostName) },
                    widgetContainer = { CopyButton(peer.hostName) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.person,
                            color = IconMaskColors.IconWarmGray,
                        )
                    },
                )
            }
        }
    }
    if (peer.tailscaleIps.isNotEmpty()) {
        preferenceGroup {
            for (address in peer.tailscaleIps) {
                item("address:$address", PreferenceType.PREFERENCE) {
                    val label =
                        stringResource(
                            if (address.contains(':')) {
                                Res.string.ipv6
                            } else {
                                Res.string.ipv4
                            },
                        )
                    Preference(
                        title = { Text(label) },
                        summary = { Text(address) },
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.dns,
                                color = IconMaskColors.IconLightBlue,
                            )
                        },
                        widgetContainer = { CopyButton(address) },
                    )
                }
            }
        }
    }
    if (!isSelf) {
        item(key = "ping") {
            PingCard(
                ping = ping,
                enabled = peer.tailscaleIps.isNotEmpty(),
                onStart = onStartPing,
                onStop = onStopPing,
            )
        }
    }
    if (canSSH) {
        preferenceGroup {
            item("ssh", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_ssh)) },
                    summary = { Text(stringResource(Res.string.tailscale_ssh_summary)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.terminal,
                            color = IconMaskColors.IconLightGreen,
                        )
                    },
                    onClick = onSsh,
                )
            }
        }
    }
    if (canSend) {
        item(key = "send") {
            SendFilesCard(
                peerName = peer.displayName,
                dragging = dragging,
                onClick = onSendFiles,
                modifier = dropModifier,
            )
        }
        sendSessions()
    }
    preferenceGroup {
        if (peer.operatingSystem.isNotEmpty()) {
            item("os", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_os)) },
                    summary = { Text(peer.operatingSystem) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.person,
                            color = IconMaskColors.IconWarmGray,
                        )
                    },
                )
            }
        }
        item("key_expiry", PreferenceType.PREFERENCE) {
            Preference(
                title = { Text(stringResource(Res.string.tailscale_key_expiry)) },
                summary = {
                    Text(
                        text = tailscaleKeyExpiryText(peer),
                        color =
                            if (peer.expired) {
                                MaterialTheme.colorScheme.error
                            } else {
                                Color.Unspecified
                            },
                    )
                },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.computer_cancel,
                        color =
                            if (peer.expired) IconMaskColors.IconCoral
                            else IconMaskColors.IconLightOrange,
                    )
                },
            )
        }
        if (!peer.online && peer.lastSeen > 0L) {
            item("last_seen", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_last_seen)) },
                    summary = { Text(tailscaleSeenText(peer.lastSeen)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.person,
                            color = IconMaskColors.IconWarmGray,
                        )
                    },
                )
            }
        }
        if (!isSelf) {
            item("received", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_received)) },
                    summary = { Text(peer.receivedBytes.formatBytes()) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.send,
                            color = IconMaskColors.IconLightGreen,
                        )
                    },
                )
            }
            item("transmitted", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_transmitted)) },
                    summary = { Text(peer.transmittedBytes.formatBytes()) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.send,
                            color = IconMaskColors.IconLightBlue,
                        )
                    },
                )
            }
        }
        if (hasPeerBadges(peer)) {
            item("badges", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.details)) },
                    summary = { Text(peerBadgeSummary(peer)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.person,
                            color = IconMaskColors.IconLavender,
                        )
                    },
                )
            }
        }
        val interactiveAuth = isSelf
            && !endpoint.keyAuth
            && endpoint.backendState == TAILSCALE_STATE_RUNNING
        if (interactiveAuth && supportsReauthenticate) {
            item("reauthenticate", PreferenceType.PREFERENCE) {
                Preference(
                    title = { Text(stringResource(Res.string.tailscale_reauthenticate)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.vpn_key,
                            color = IconMaskColors.IconLavender,
                            shape = IconMaskShapes.credential(),
                        )
                    },
                    onClick = onReauthenticate,
                )
            }
        }
        if (interactiveAuth) {
            item("logout", PreferenceType.PREFERENCE) {
                Preference(
                    title = {
                        Text(
                            text = stringResource(Res.string.tailscale_logout),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.computer_cancel,
                            color = IconMaskColors.IconCoral,
                        )
                    },
                    onClick = onLogout,
                )
            }
        }
    }
}

private fun hasPeerBadges(peer: TailscalePeerState): Boolean =
    peer.exitNode || peer.active || peer.expired || peer.shareeNode

@Composable
private fun peerBadgeSummary(peer: TailscalePeerState): String {
    val parts = buildList {
        if (peer.exitNode) add(stringResource(Res.string.tailscale_exit_node))
        if (peer.active) add(stringResource(Res.string.active))
        if (peer.expired) add(stringResource(Res.string.tailscale_expired))
        if (peer.shareeNode) add(stringResource(Res.string.tailscale_shared_in))
    }
    return parts.joinToString(separator = " · ")
}

@Composable
private fun CopyButton(text: String) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val snackbar = LocalSnackbarEmitter.current
    SimpleIconButton(
        imageVector = vectorResource(Res.drawable.content_copy),
        contentDescription = stringResource(Res.string.action_copy),
        onClick = {
            scope.launch { clipboard.setPlainText(text) }
            snackbar.show(StringOrRes.Res(Res.string.copy_success))
        },
    )
}
