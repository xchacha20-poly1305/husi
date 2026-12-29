package fr.husi.ui.vpn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.husi.compose.IconMaskColors
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.compose.MaskedIcon
import fr.husi.compose.Preference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceGroupDefaults
import fr.husi.compose.PreferenceType
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.TooltipIconButton
import fr.husi.compose.material3.Card
import fr.husi.compose.material3.Surface
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.compose.setPlainText
import fr.husi.proto.daemon.NetBirdPeer
import fr.husi.resources.Res
import fr.husi.resources.action_copy
import fr.husi.resources.active
import fr.husi.resources.available
import fr.husi.resources.computer_cancel
import fr.husi.resources.connecting
import fr.husi.resources.content_copy
import fr.husi.resources.copy_success
import fr.husi.resources.details
import fr.husi.resources.dns
import fr.husi.resources.fiber_smart_record
import fr.husi.resources.ipv4
import fr.husi.resources.ipv6
import fr.husi.resources.netbird_addresses
import fr.husi.resources.netbird_available
import fr.husi.resources.netbird_fqdn
import fr.husi.resources.netbird_relay_server
import fr.husi.resources.netbird_relayed
import fr.husi.resources.play_arrow
import fr.husi.resources.public_icon
import fr.husi.resources.start
import fr.husi.resources.state
import fr.husi.resources.stop
import fr.husi.resources.tailscale_exit_node
import fr.husi.resources.tailscale_expired
import fr.husi.resources.tailscale_key_expiry
import fr.husi.resources.tailscale_logout
import fr.husi.resources.tailscale_ping
import fr.husi.resources.tailscale_ping_direct
import fr.husi.resources.tailscale_ping_endpoint
import fr.husi.resources.tailscale_ping_no_data
import fr.husi.ui.StringOrRes
import fr.husi.vpn.NETBIRD_CONNECTION_CONNECTED
import fr.husi.vpn.NetBirdPingState
import fr.husi.vpn.displayName
import fr.husi.vpn.formatNetBirdFqdn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import kotlin.math.roundToInt

private const val MIN_SPARKLINE_SAMPLES = 2

@Composable
fun NetBirdPeerContent(
    endpointTag: String,
    publicKey: String,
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
    val isSelf = endpoint?.self?.publicKey == publicKey
    val peer = if (isSelf) {
        endpoint.self
    } else {
        endpoint?.peers?.firstOrNull {
            it.publicKey == publicKey
        }
    }
    if (endpoint == null || peer == null) {
        if (endpoint != null || state.subscriptionEnded || state.subscriptionError != null) {
            LaunchedEffect(endpoint, state.subscriptionEnded, state.subscriptionError) {
                onBackPress()
            }
        }
        return
    }

    val scope = rememberCoroutineScope()
    var pingState by remember(endpointTag, publicKey) { mutableStateOf(NetBirdPingState()) }
    var pingJob by remember(endpointTag, publicKey) { mutableStateOf<Job?>(null) }

    fun stopPing() {
        pingJob?.cancel()
        pingJob = null
        pingState = pingState.copy(running = false)
    }

    fun startPing() {
        pingJob?.cancel()
        pingState = NetBirdPingState(running = true)
        pingJob = scope.launch {
            try {
                control.ping(endpointTag, publicKey).collect { result ->
                    pingState = pingState.applyResult(result)
                }
                pingState = pingState.copy(running = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pingState = pingState.copy(
                    running = false,
                    error = e.message ?: e.toString(),
                )
            }
        }
    }

    DisposableEffect(endpointTag, publicKey) {
        onDispose {
            stopPing()
        }
    }

    val stateText = endpoint.status?.stateText.orEmpty()

    NetBirdScreenScaffold(
        title = peer.displayName,
        onBackPress = onBackPress,
        modifier = modifier,
    ) {
        if (!isSelf) {
            preferenceGroup {
                item("connection", PreferenceType.PREFERENCE) {
                    Preference(
                        title = { Text(stringResource(Res.string.state)) },
                        summary = {
                            Text(netBirdConnectionLabel(peer.connection, stateText))
                        },
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.fiber_smart_record,
                                color = netBirdConnectionIconColor(peer.connection),
                            )
                        },
                    )
                }
            }
        }

        if (isSelf && !state.suspended) {
            preferenceGroup {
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
                        onClick = holder::logout,
                    )
                }
            }
        }

        if (peer.fqdn.isNotEmpty() || peer.netBirdIPs.isNotEmpty()) {
            item("addresses_header", PreferenceType.CATEGORY) {
                PreferenceCategory {
                    Text(stringResource(Res.string.netbird_addresses))
                }
            }
            preferenceGroup {
                if (peer.fqdn.isNotEmpty()) {
                    val formattedFqdn = formatNetBirdFqdn(peer.fqdn)
                    item("fqdn", PreferenceType.PREFERENCE) {
                        Preference(
                            title = { Text(stringResource(Res.string.netbird_fqdn)) },
                            summary = { Text(formattedFqdn) },
                            icon = {
                                MaskedIcon(
                                    resource = Res.drawable.dns,
                                    color = IconMaskColors.IconCyan,
                                )
                            },
                            widgetContainer = { CopyAddressButton(formattedFqdn) },
                        )
                    }
                }
                for (address in peer.netBirdIPs) {
                    item("address:$address", PreferenceType.PREFERENCE) {
                        val label = stringResource(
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
                            widgetContainer = { CopyAddressButton(address) },
                        )
                    }
                }
            }
        }

        if (!state.suspended && !isSelf && !peer.expired) {
            item(key = "ping") {
                NetBirdPingCard(
                    peer = peer,
                    ping = pingState,
                    onToggle = {
                        if (pingState.running) {
                            stopPing()
                        } else {
                            startPing()
                        }
                    },
                )
            }
        }

        if (!isSelf && (peer.expired || peer.exitNodeOption)) {
            item("details_header", PreferenceType.CATEGORY) {
                PreferenceCategory {
                    Text(stringResource(Res.string.details))
                }
            }
            preferenceGroup {
                if (peer.expired) {
                    item("key_expiry", PreferenceType.PREFERENCE) {
                        Preference(
                            title = { Text(stringResource(Res.string.tailscale_key_expiry)) },
                            summary = {
                                Text(
                                    text = stringResource(Res.string.tailscale_expired),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            icon = {
                                MaskedIcon(
                                    resource = Res.drawable.computer_cancel,
                                    color = IconMaskColors.IconCoral,
                                )
                            },
                        )
                    }
                }
                if (peer.exitNodeOption) {
                    item("exit_node", PreferenceType.PREFERENCE) {
                        Preference(
                            title = { Text(stringResource(Res.string.tailscale_exit_node)) },
                            summary = {
                                Text(
                                    stringResource(
                                        if (peer.exitNode) {
                                            Res.string.active
                                        } else {
                                            Res.string.netbird_available
                                        },
                                    ),
                                )
                            },
                            icon = {
                                MaskedIcon(
                                    resource = Res.drawable.public_icon,
                                    color = if (peer.exitNode) {
                                        IconMaskColors.IconLightGreen
                                    } else {
                                        IconMaskColors.IconCyan
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

private sealed interface NetBirdPeerConnection {
    val address: String
    val title: StringResource
    val addressLabel: StringResource

    data class Direct(override val address: String) : NetBirdPeerConnection {
        override val title: StringResource = Res.string.tailscale_ping_direct
        override val addressLabel: StringResource = Res.string.tailscale_ping_endpoint
    }

    data class Relay(override val address: String) : NetBirdPeerConnection {
        override val title: StringResource = Res.string.netbird_relayed
        override val addressLabel: StringResource = Res.string.netbird_relay_server
    }
}

@Composable
private fun NetBirdPingCard(
    peer: NetBirdPeer,
    ping: NetBirdPingState,
    onToggle: () -> Unit,
) {
    val result = ping.lastResult
    val connection = when {
        peer.connection == NETBIRD_CONNECTION_CONNECTED ->
            if (peer.relayed) {
                NetBirdPeerConnection.Relay(peer.relayServer)
            } else {
                NetBirdPeerConnection.Direct(peer.endpoint)
            }

        result == null -> null

        result.isDirect -> NetBirdPeerConnection.Direct(result.endpoint)

        else -> NetBirdPeerConnection.Relay(result.relayServer)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = PreferenceGroupDefaults.groupShape,
        color = PreferenceGroupDefaults.itemContainerColor,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(Res.string.tailscale_ping),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TooltipIconButton(
                    onClick = onToggle,
                    icon = vectorResource(
                        if (ping.running) {
                            Res.drawable.stop
                        } else {
                            Res.drawable.play_arrow
                        },
                    ),
                    contentDescription = stringResource(
                        if (ping.running) {
                            Res.string.stop
                        } else {
                            Res.string.start
                        },
                    ),
                    colors = if (ping.running) {
                        IconButtonDefaults.filledTonalIconButtonColors()
                    } else {
                        IconButtonDefaults.filledIconButtonColors()
                    },
                )
            }

            if (connection != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val lastLatency = ping.latencyHistory.lastOrNull()
                    if (lastLatency != null) {
                        Text(
                            text = stringResource(Res.string.available, lastLatency.roundToInt()),
                            style = MaterialTheme.typography.displaySmall,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Text(
                            text = stringResource(connection.title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (connection is NetBirdPeerConnection.Direct) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                    ) {
                        Text(
                            text = stringResource(connection.title),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                if (ping.latencyHistory.size >= MIN_SPARKLINE_SAMPLES) {
                    NetBirdPingSparkline(samples = ping.latencyHistory)
                }
                if (connection.address.isNotEmpty()) {
                    SelectionContainer {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(
                                text = stringResource(connection.addressLabel),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = connection.address,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            } else if (ping.running) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(Res.string.connecting),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = stringResource(Res.string.tailscale_ping_no_data),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (ping.error.isNotEmpty()) {
                Text(
                    text = ping.error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun NetBirdPingSparkline(samples: List<Float>) {
    val lineColor = MaterialTheme.colorScheme.primary
    val areaColor = lineColor.copy(alpha = 0.16f)
    val min = samples.min()
    val max = samples.max()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
            val strokeWidth = 2.dp.toPx()
            val top = strokeWidth / 2
            val plotHeight = size.height - strokeWidth
            val span = (max - min).takeIf { value -> value > 0f } ?: 1f
            val line = Path()
            samples.forEachIndexed { index, sample ->
                val x = index.toFloat() / samples.lastIndex.toFloat() * size.width
                val y = top + plotHeight - (sample - min) / span * plotHeight
                if (index == 0) {
                    line.moveTo(x, y)
                } else {
                    line.lineTo(x, y)
                }
            }
            val area = Path().apply {
                addPath(line)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(path = area, color = areaColor)
            drawPath(
                path = line,
                color = lineColor,
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
        Column(
            modifier = Modifier.fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            for (value in listOf(max, min)) {
                Text(
                    text = stringResource(Res.string.available, value.roundToInt()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun CopyAddressButton(text: String) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val snackbar = LocalSnackbarEmitter.current
    SimpleIconButton(
        imageVector = vectorResource(Res.drawable.content_copy),
        contentDescription = stringResource(Res.string.action_copy),
        onClick = {
            scope.launch {
                clipboard.setPlainText(text)
            }
            snackbar.show(StringOrRes.Res(Res.string.copy_success))
        },
    )
}
