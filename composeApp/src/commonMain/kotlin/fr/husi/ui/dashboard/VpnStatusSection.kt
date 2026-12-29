package fr.husi.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.husi.compose.material3.Text
import fr.husi.resources.Res
import fr.husi.resources.auth_required
import fr.husi.resources.connected
import fr.husi.resources.connecting
import fr.husi.resources.error_title
import fr.husi.resources.state
import fr.husi.resources.vpn_endpoints
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.VPN_ENDPOINT_STATE_ERROR
import fr.husi.vpn.VPN_ENDPOINT_TYPE_NETBIRD
import fr.husi.vpn.VpnEndpointState
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun VpnStatusSection(
    endpoints: List<VpnEndpointState>,
    onOpenEndpoint: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (endpoints.isEmpty()) return

    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        // The rows carry their own inner padding, so the hover highlight stays rounded
        // and the content lines up with the card title.
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(Res.string.vpn_endpoints),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
            )
            val orderedEndpoints = endpoints.sortedByDescending {
                it.endpointType == VPN_ENDPOINT_TYPE_NETBIRD
            }
            for ([index, endpoint] in orderedEndpoints.withIndex()) {
                if (index > 0) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 8.dp))
                }
                VpnEndpointSummaryRow(endpoint = endpoint, onOpenEndpoint = onOpenEndpoint)
            }
        }
    }
}

@Composable
private fun VpnEndpointSummaryRow(
    endpoint: VpnEndpointState,
    onOpenEndpoint: (String) -> Unit,
) {
    val label = if (endpoint.protocolName.isNotEmpty()) {
        "${endpoint.protocolName}: ${endpoint.tag}"
    } else {
        endpoint.tag
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { onOpenEndpoint(endpoint.tag) }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        VpnStatusInfoRow(
            label = stringResource(Res.string.state),
            value = vpnAuthStateText(endpoint.state, endpoint.stateText),
            color = vpnAuthStateColor(endpoint.state),
        )
        if (endpoint.state == VPN_ENDPOINT_STATE_AUTH_PENDING) {
            Text(
                text = stringResource(Res.string.auth_required),
                color = MaterialTheme.colorScheme.tertiary,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else if (endpoint.error.isNotEmpty()) {
            Text(
                text = endpoint.error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
internal fun VpnStatusInfoRow(label: String, value: String, color: Color = Color.Unspecified) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.padding(end = 16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = value,
            color = color,
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun vpnAuthStateText(state: String, stateText: String = ""): String {
    if (stateText.isNotEmpty()) return stateText
    return stringResource(
        when (state) {
            VPN_ENDPOINT_STATE_CONNECTED -> Res.string.connected
            VPN_ENDPOINT_STATE_AUTH_PENDING -> Res.string.auth_required
            VPN_ENDPOINT_STATE_ERROR -> Res.string.error_title
            else -> Res.string.connecting
        },
    )
}

@Composable
internal fun vpnAuthStateColor(state: String): Color = when (state) {
    VPN_ENDPOINT_STATE_CONNECTED -> MaterialTheme.colorScheme.primary
    VPN_ENDPOINT_STATE_AUTH_PENDING -> MaterialTheme.colorScheme.tertiary
    VPN_ENDPOINT_STATE_ERROR -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}
