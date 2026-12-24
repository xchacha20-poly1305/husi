package fr.husi.ui.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.husi.compose.material3.Text
import fr.husi.ktx.blankAsNull
import fr.husi.proto.daemon.NetBirdEndpointStatus
import fr.husi.proto.daemon.NetBirdExitNodeSelection
import fr.husi.resources.Res
import fr.husi.resources.disabled
import fr.husi.resources.loading
import fr.husi.resources.netbird_login
import fr.husi.resources.netbird_networks
import fr.husi.resources.netbird_ping_latency
import fr.husi.resources.netbird_reload
import fr.husi.resources.netbird_status_ended
import fr.husi.resources.outbound_default
import fr.husi.resources.peers
import fr.husi.resources.tailscale_exit_node
import fr.husi.resources.tailscale_logout
import fr.husi.resources.tailscale_ping
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTING
import fr.husi.vpn.VpnEndpointState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private const val EXIT_DEFAULT = "default"
private const val EXIT_DISABLED = "disabled"
private const val EXIT_NETWORK = "network"
private const val EXIT_PEER = "peer"

@Composable
internal fun NetBirdManagement(endpoint: VpnEndpointState, control: NetBirdControl) {
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<NetBirdEndpointStatus?>(null) }
    var streamEnded by remember { mutableStateOf(false) }
    var streamError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var pingPeer by remember { mutableStateOf("") }
    var latency by remember { mutableStateOf<Double?>(null) }
    val tag = endpoint.tag

    LaunchedEffect(revision) {
        streamEnded = false
        streamError = null
        status = null
        try {
            control.status(tag).collect { status = it }
            streamEnded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            streamError = e.message ?: e.toString()
        }
    }

    fun perform(action: suspend () -> Unit) {
        if (working) return
        working = true
        actionError = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                actionError = e.message ?: e.toString()
            } finally {
                working = false
            }
        }
    }

    ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val connected = endpoint.state == VPN_ENDPOINT_STATE_CONNECTED
            val authPending = endpoint.state == VPN_ENDPOINT_STATE_AUTH_PENDING && endpoint.authChallenge != null
            if (connected) {
                OutlinedButton(enabled = !working, onClick = { perform { control.logout(tag) } }) {
                    Text(stringResource(Res.string.tailscale_logout))
                }
            } else if (!authPending && endpoint.state != VPN_ENDPOINT_STATE_CONNECTING) {
                OutlinedButton(enabled = !working, onClick = { perform { control.login(tag) } }) {
                    Text(stringResource(Res.string.netbird_login))
                }
            }

            actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (streamEnded || streamError != null) {
                Text(
                    streamError ?: stringResource(Res.string.netbird_status_ended),
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(onClick = { revision++ }) {
                    Text(stringResource(Res.string.netbird_reload))
                }
                return@Column
            }
            val details = status
            if (details == null) {
                Text(stringResource(Res.string.loading))
                return@Column
            }
            details.self?.let { self ->
                val address = self.netBirdIPs.joinToString()
                Text(
                    listOf(self.fqdn.ifBlank { self.hostName }, address).filter(String::isNotBlank).joinToString(" · "),
                )
            }

            if (connected) {
                val exit = details.exitNode
                val selected = exit?.selection
                val options = buildList {
                    addAll(
                        listOf(
                            NetBirdExitNodeSelection(mode = EXIT_DEFAULT) to stringResource(Res.string.outbound_default),
                            NetBirdExitNodeSelection(mode = EXIT_DISABLED) to stringResource(Res.string.disabled),
                        ),
                    )
                    details.exitNodes.mapTo(this) { network ->
                        NetBirdExitNodeSelection(mode = EXIT_NETWORK, networkID = network.id) to network.id
                    }
                    details.peers.filter { it.exitNodeOption && !it.expired }.mapTo(this) { peer ->
                        NetBirdExitNodeSelection(mode = EXIT_PEER, publicKey = peer.publicKey) to
                            peer.fqdn.ifBlank { peer.hostName }.ifBlank { peer.publicKey }
                    }
                }
                Text(stringResource(Res.string.tailscale_exit_node), style = MaterialTheme.typography.titleMedium)
                exit?.error?.blankAsNull()?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                for ([selection, label] in options) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val isSelected = (selected?.mode ?: EXIT_DEFAULT) == selection.mode &&
                            selected?.networkID.orEmpty() == selection.networkID &&
                            selected?.publicKey.orEmpty() == selection.publicKey
                        RadioButton(
                            selected = isSelected,
                            enabled = !working,
                            onClick = { perform { control.selectExitNode(tag, selection) } },
                        )
                        Text(label)
                    }
                }
                if (details.networks.isNotEmpty()) {
                    HorizontalDivider()
                    Text(stringResource(Res.string.netbird_networks), style = MaterialTheme.typography.titleMedium)
                    for (network in details.networks) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(network.id, Modifier.weight(1f))
                            Switch(
                                checked = network.enabled,
                                enabled = !working,
                                onCheckedChange = { enabled ->
                                    perform { control.setNetworkEnabled(tag, network.id, enabled) }
                                },
                            )
                        }
                    }
                }
                if (details.peers.isNotEmpty()) {
                    HorizontalDivider()
                    Text(stringResource(Res.string.peers), style = MaterialTheme.typography.titleMedium)
                    for (peer in details.peers) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(peer.fqdn.ifBlank { peer.hostName }.ifBlank { peer.publicKey })
                                Text(
                                    (peer.netBirdIPs + peer.connection).filter(String::isNotBlank).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (pingPeer == peer.publicKey) {
                                    latency?.let {
                                        Text(
                                            stringResource(
                                                Res.string.netbird_ping_latency,
                                                it.roundToInt(),
                                            ),
                                        )
                                    }
                                }
                            }
                            OutlinedButton(
                                enabled = !working && !peer.expired,
                                onClick = {
                                    perform {
                                        pingPeer = peer.publicKey
                                        latency = null
                                        val result = control.ping(tag, peer.publicKey).first()
                                        if (result.error.isNotEmpty()) {
                                            actionError = result.error
                                        } else {
                                            latency = result.latencyMs
                                        }
                                    }
                                },
                            ) {
                                Text(stringResource(Res.string.tailscale_ping))
                            }
                        }
                    }
                }
            }
        }
    }
}
