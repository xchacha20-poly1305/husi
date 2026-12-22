package fr.husi.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.husi.compose.DropDownSelector
import fr.husi.compose.ScrollableDialog
import fr.husi.compose.material3.Text
import fr.husi.database.ProxyEntity
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.resources.Res
import fr.husi.resources.cancel
import fr.husi.resources.ok
import fr.husi.resources.outbound_default
import fr.husi.resources.outbound_parameters
import fr.husi.resources.tailscale_exit_node
import fr.husi.resources.wireguard_peer
import org.jetbrains.compose.resources.stringResource

internal fun ProxyEntity.wireGuardPeerTags(): List<String> {
    if (type != ProxyEntity.TYPE_WG) return emptyList()
    return wgBean?.peers.orEmpty()
        .map { it.tag.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
}

internal fun ProxyEntity.wireGuardPeerOptions(currentPeer: String): List<String> {
    val options = ArrayList<String>()
    options.add("")
    options.addAll(wireGuardPeerTags())
    val trimmedCurrent = currentPeer.trim()
    if (trimmedCurrent.isNotEmpty() && trimmedCurrent !in options) {
        options.add(trimmedCurrent)
    }
    return options
}

internal fun ProxyEntity.shouldPromptOutboundParametersOnAdd(): Boolean = when (type) {
    ProxyEntity.TYPE_TAILSCALE -> true
    ProxyEntity.TYPE_WG -> wireGuardPeerTags().isNotEmpty()
    else -> false
}

internal fun ProxyEntity.canEditOutboundParameters(
    current: OutboundRefParameters,
): Boolean {
    return shouldPromptOutboundParametersOnAdd() || !current.effectiveFor(this).isEmpty()
}

@Composable
internal fun outboundRefParameterSummary(
    entity: ProxyEntity,
    parameters: OutboundRefParameters,
): String? {
    val effective = parameters.effectiveFor(entity)
    if (effective.isEmpty()) return null
    return when (entity.type) {
        ProxyEntity.TYPE_WG -> "${stringResource(Res.string.wireguard_peer)}: ${effective.peer}"
        ProxyEntity.TYPE_TAILSCALE -> "${stringResource(Res.string.tailscale_exit_node)}: ${effective.exitNode}"
        else -> null
    }
}

@Composable
internal fun OutboundRefParameterDialog(
    entity: ProxyEntity,
    initialParameters: OutboundRefParameters,
    onDismissRequest: () -> Unit,
    onConfirm: (OutboundRefParameters) -> Unit,
) {
    val effectiveInitial = remember(entity, initialParameters) {
        initialParameters.effectiveFor(entity)
    }
    var selectedPeer by remember(entity, effectiveInitial) {
        mutableStateOf(effectiveInitial.peer)
    }
    var exitNode by remember(entity, effectiveInitial) {
        mutableStateOf(effectiveInitial.exitNode)
    }
    val defaultLabel = stringResource(Res.string.outbound_default)

    ScrollableDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.outbound_parameters)) },
        confirmButton = {
            TextButton(
                onClick = {
                    val result = when (entity.type) {
                        ProxyEntity.TYPE_WG -> if (selectedPeer.isBlank()) {
                            OutboundRefParameters.EMPTY
                        } else {
                            OutboundRefParameters(peer = selectedPeer)
                        }

                        ProxyEntity.TYPE_TAILSCALE -> if (exitNode.isBlank()) {
                            OutboundRefParameters.EMPTY
                        } else {
                            OutboundRefParameters(exitNode = exitNode)
                        }

                        else -> OutboundRefParameters.EMPTY
                    }
                    onConfirm(result)
                },
            ) {
                Text(stringResource(Res.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.cancel))
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = entity.displayName(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            when (entity.type) {
                ProxyEntity.TYPE_WG -> {
                    val peerOptions = remember(entity, effectiveInitial) {
                        entity.wireGuardPeerOptions(effectiveInitial.peer)
                    }
                    DropDownSelector(
                        label = { Text(stringResource(Res.string.wireguard_peer)) },
                        value = selectedPeer,
                        values = peerOptions,
                        onValueChange = { selectedPeer = it },
                        displayValue = { it.ifEmpty { defaultLabel } },
                    )
                }

                ProxyEntity.TYPE_TAILSCALE -> {
                    OutlinedTextField(
                        value = exitNode,
                        onValueChange = { exitNode = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(Res.string.tailscale_exit_node)) },
                        placeholder = { Text(defaultLabel) },
                        singleLine = true,
                    )
                }
            }
        }
    }
}
