package fr.husi.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.husi.compose.material3.Text
import fr.husi.ktx.DisplayTime
import fr.husi.resources.Res
import fr.husi.resources.action_ikev2
import fr.husi.resources.connected_since
import fr.husi.resources.dns
import fr.husi.resources.ikev2_local_address
import fr.husi.resources.ikev2_remote_address
import fr.husi.resources.ikev2_transport
import fr.husi.resources.ipv4
import fr.husi.resources.ipv6
import fr.husi.resources.mtu
import fr.husi.resources.server_address
import fr.husi.resources.state
import fr.husi.vpn.IKEV2_STATE_CONNECTED
import fr.husi.vpn.IKEv2EndpointState
import fr.husi.vpn.IKEv2TunnelInfoState
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@Composable
internal fun IKEv2StatusSection(
    endpoints: List<IKEv2EndpointState>,
    modifier: Modifier = Modifier,
) {
    VpnEndpointStatusSection(
        title = stringResource(Res.string.action_ikev2),
        endpoints = endpoints,
        modifier = modifier,
    ) { endpoint, showTag ->
        EndpointContent(
            endpoint = endpoint,
            showTag = showTag,
        )
    }
}

@Composable
private fun EndpointContent(
    endpoint: IKEv2EndpointState,
    showTag: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showTag) {
            Text(endpoint.tag, style = MaterialTheme.typography.titleMedium)
        }
        VpnStatusInfoRow(
            label = stringResource(Res.string.state),
            value = vpnAuthStateText(endpoint.state, endpoint.stateText),
            color = vpnAuthStateColor(endpoint.state),
        )
        if (endpoint.error.isNotEmpty()) {
            Text(
                endpoint.error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (endpoint.lastError.isNotEmpty()) {
            Text(
                endpoint.lastError,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        endpoint.tunnelInfo?.takeIf {
            endpoint.state == IKEV2_STATE_CONNECTED
        }?.let { TunnelInfoContent(it) }
    }
}

@Composable
private fun TunnelInfoContent(info: IKEv2TunnelInfoState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (info.server.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.server_address), info.server)
        }
        if (info.transport.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.ikev2_transport), info.transport)
        }
        if (info.localAddress.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.ikev2_local_address), info.localAddress)
        }
        if (info.remoteAddress.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.ikev2_remote_address), info.remoteAddress)
        }
        if (info.ipv4.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.ipv4), info.ipv4.joinToString(", "))
        }
        if (info.ipv6.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.ipv6), info.ipv6.joinToString(", "))
        }
        if (info.dns.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.dns), info.dns.joinToString(", "))
        }
        if (info.mtu > 0) {
            VpnStatusInfoRow(stringResource(Res.string.mtu), info.mtu.toString())
        }
        if (info.connectedSince > 0) {
            VpnStatusInfoRow(
                stringResource(Res.string.connected_since),
                DisplayTime.dateTime(Instant.fromEpochSeconds(info.connectedSince)),
            )
        }
    }
}
