@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.vpn

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.Preference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceType
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.proto.daemon.NetBirdExitNodeSelection
import fr.husi.proto.daemon.NetBirdExitNodeStatus
import fr.husi.proto.daemon.NetBirdPeer
import fr.husi.resources.Res
import fr.husi.resources.active
import fr.husi.resources.block
import fr.husi.resources.check
import fr.husi.resources.disabled
import fr.husi.resources.ipv4
import fr.husi.resources.ipv6
import fr.husi.resources.netbird_devices
import fr.husi.resources.netbird_networks
import fr.husi.resources.outbound_default
import fr.husi.resources.person
import fr.husi.resources.public_icon
import fr.husi.resources.route
import fr.husi.resources.search
import fr.husi.resources.tailscale_exit_node
import fr.husi.vpn.NETBIRD_EXIT_NODE_DEFAULT
import fr.husi.vpn.NETBIRD_EXIT_NODE_DISABLED
import fr.husi.vpn.NETBIRD_EXIT_NODE_NETWORK
import fr.husi.vpn.NETBIRD_EXIT_NODE_PEER
import fr.husi.vpn.displayName
import fr.husi.vpn.exitNodeSelectionName
import fr.husi.vpn.hasMissingSelection
import fr.husi.vpn.matchesActiveNode
import fr.husi.vpn.normalized
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
fun NetBirdExitNodeContent(
    endpointTag: String,
    control: NetBirdControl?,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (control == null) {
        LaunchedEffect(Unit) {
            onBackPress()
        }
        return
    }
    val holder = rememberNetBirdStatusHolder(endpointTag, control)
    val state = holder.state
    val endpoint = state.endpoint
    if (endpoint?.self == null || state.suspended) {
        if (endpoint != null || state.subscriptionEnded || state.subscriptionError != null) {
            LaunchedEffect(endpoint, state.suspended, state.subscriptionEnded, state.subscriptionError) {
                onBackPress()
            }
        }
        return
    }

    var query by remember { mutableStateOf("") }
    val exitNode = endpoint.exitNode
    val currentSelection = exitNode?.selection.normalized()
    val exitNodePeers = endpoint.peers.filter { it.exitNodeOption }
    val missingSelection = exitNode.hasMissingSelection(endpoint.exitNodes, exitNodePeers)
    val needle = query.trim()

    fun select(selection: NetBirdExitNodeSelection) {
        holder.setExitNode(selection, onSuccess = onBackPress)
    }

    NetBirdScreenScaffold(
        title = stringResource(Res.string.tailscale_exit_node),
        onBackPress = onBackPress,
        modifier = modifier,
    ) {
        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = vectorResource(Res.drawable.search),
                        contentDescription = null,
                    )
                },
                placeholder = { Text(stringResource(Res.string.search)) },
            )
        }
        preferenceGroup {
            item("default", PreferenceType.PREFERENCE) {
                NetBirdExitNodeRow(
                    title = stringResource(Res.string.outbound_default),
                    selection = NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_DEFAULT),
                    currentSelection = currentSelection,
                    status = exitNode,
                    subtitle = exitNode?.defaultExitNode.orEmpty(),
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.public_icon,
                            color = IconMaskColors.IconCyan,
                        )
                    },
                    onSelect = ::select,
                )
            }
            item("disabled", PreferenceType.PREFERENCE) {
                NetBirdExitNodeRow(
                    title = stringResource(Res.string.disabled),
                    selection = NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NODE_DISABLED),
                    currentSelection = currentSelection,
                    status = exitNode,
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.block,
                            color = IconMaskColors.IconWarmGray,
                        )
                    },
                    onSelect = ::select,
                )
            }
            if (missingSelection) {
                item("missing", PreferenceType.PREFERENCE) {
                    NetBirdExitNodeRow(
                        title = endpoint.exitNodeSelectionName,
                        selection = currentSelection,
                        currentSelection = currentSelection,
                        status = exitNode,
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.public_icon,
                                color = IconMaskColors.IconWarmGray,
                            )
                        },
                        onSelect = ::select,
                    )
                }
            }
        }

        val matchingNetworks = endpoint.exitNodes.filter { network ->
            needle.isEmpty() || network.id.contains(needle, ignoreCase = true)
        }
        if (matchingNetworks.isNotEmpty()) {
            item("networks_header", PreferenceType.CATEGORY) {
                PreferenceCategory {
                    Text(stringResource(Res.string.netbird_networks))
                }
            }
            preferenceGroup {
                for (network in matchingNetworks) {
                    item("network:${network.id}", PreferenceType.PREFERENCE) {
                        NetBirdExitNodeRow(
                            title = network.id,
                            selection = NetBirdExitNodeSelection(
                                mode = NETBIRD_EXIT_NODE_NETWORK,
                                networkID = network.id,
                            ),
                            currentSelection = currentSelection,
                            status = exitNode,
                            icon = {
                                MaskedIcon(
                                    resource = Res.drawable.route,
                                    color = IconMaskColors.IconLightGreen,
                                    shape = IconMaskShapes.route(),
                                )
                            },
                            onSelect = ::select,
                        )
                    }
                }
            }
        }

        val matchingPeers = exitNodePeers.filter { peer ->
            peer.matchesExitNodeQuery(needle)
        }
        if (matchingPeers.isNotEmpty()) {
            item("devices_header", PreferenceType.CATEGORY) {
                PreferenceCategory {
                    Text(stringResource(Res.string.netbird_devices))
                }
            }
            preferenceGroup {
                for (peer in matchingPeers) {
                    item("peer:${peer.publicKey}", PreferenceType.PREFERENCE) {
                        NetBirdExitNodeRow(
                            title = peer.displayName,
                            selection = NetBirdExitNodeSelection(
                                mode = NETBIRD_EXIT_NODE_PEER,
                                publicKey = peer.publicKey,
                            ),
                            currentSelection = currentSelection,
                            status = exitNode,
                            subtitle = peer.netBirdIPs.firstOrNull().orEmpty(),
                            icon = {
                                MaskedIcon(
                                    resource = Res.drawable.person,
                                    color = netBirdConnectionIconColor(peer.connection),
                                )
                            },
                            onSelect = ::select,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NetBirdExitNodeRow(
    title: String,
    selection: NetBirdExitNodeSelection,
    currentSelection: NetBirdExitNodeSelection,
    status: NetBirdExitNodeStatus?,
    icon: @Composable () -> Unit,
    onSelect: (NetBirdExitNodeSelection) -> Unit,
    subtitle: String = "",
) {
    val selected = selection == currentSelection
    val activeProtocols = buildList {
        status?.ipv4?.takeIf(selection::matchesActiveNode)?.let { add(stringResource(Res.string.ipv4)) }
        status?.ipv6?.takeIf(selection::matchesActiveNode)?.let { add(stringResource(Res.string.ipv6)) }
    }
    val errorText = if (selected) {
        status?.error.orEmpty()
    } else {
        ""
    }
    val hasSummary = subtitle.isNotEmpty() || activeProtocols.isNotEmpty() || errorText.isNotEmpty()

    Preference(
        title = { Text(title) },
        summary = ifOrNull(hasSummary) {
            {
                Column {
                    if (subtitle.isNotEmpty()) {
                        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (activeProtocols.isNotEmpty()) {
                        Text(
                            text = "${stringResource(Res.string.active)} (${activeProtocols.joinToString(", ")})",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (errorText.isNotEmpty()) {
                        Text(errorText, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        icon = icon,
        widgetContainer = ifOrNull(selected) {
            {
                Icon(
                    imageVector = vectorResource(Res.drawable.check),
                    contentDescription = null,
                )
            }
        },
        onClick = { onSelect(selection) },
    )
}

private fun NetBirdPeer.matchesExitNodeQuery(needle: String): Boolean {
    if (needle.isEmpty()) return true
    if (displayName.contains(needle, ignoreCase = true)) return true
    if (hostName.contains(needle, ignoreCase = true)) return true
    if (fqdn.contains(needle, ignoreCase = true)) return true
    return netBirdIPs.any { ip -> ip.contains(needle, ignoreCase = true) }
}
