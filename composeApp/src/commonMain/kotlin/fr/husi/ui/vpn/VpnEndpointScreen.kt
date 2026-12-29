@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import fr.husi.compose.BoxedVerticalScrollbar
import fr.husi.compose.CapsuleTopBar
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.compose.ProvidePreferenceLocals
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.fadingEdge
import fr.husi.compose.material3.Button
import fr.husi.compose.material3.Text
import fr.husi.compose.safeDrawingInsets
import fr.husi.compose.scaffoldContentWindowInsets
import fr.husi.compose.theme.HusiScrollbarDefaults
import fr.husi.compose.withNavigation
import fr.husi.ktx.DisplayTime
import fr.husi.resources.Res
import fr.husi.resources.arrow_back
import fr.husi.resources.auth_method
import fr.husi.resources.auth_open_url
import fr.husi.resources.auth_submit
import fr.husi.resources.back
import fr.husi.resources.cancel_auth
import fr.husi.resources.cipher
import fr.husi.resources.connected_since
import fr.husi.resources.dns
import fr.husi.resources.flavor
import fr.husi.resources.ipv4
import fr.husi.resources.ipv6
import fr.husi.resources.last_error
import fr.husi.resources.local_address
import fr.husi.resources.mtu
import fr.husi.resources.network
import fr.husi.resources.remote_address
import fr.husi.resources.server_address
import fr.husi.resources.state
import fr.husi.resources.status_status
import fr.husi.resources.transport
import fr.husi.resources.vpn_authentication
import fr.husi.resources.vpn_authentication_protocol
import fr.husi.resources.vpn_endpoint_unavailable
import fr.husi.ui.StringOrRes
import fr.husi.ui.dashboard.VpnStatusInfoRow
import fr.husi.ui.dashboard.vpnAuthStateColor
import fr.husi.ui.dashboard.vpnAuthStateText
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.VPN_ENDPOINT_TYPE_NETBIRD
import fr.husi.vpn.VpnAuthChallengeState
import fr.husi.vpn.VpnBrowserResultState
import fr.husi.vpn.VpnEndpointState
import fr.husi.vpn.VpnTunnelInfoState
import io.github.oikvpqya.compose.fastscroller.rememberScrollbarAdapter
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import kotlin.time.Instant

@Composable
fun VpnEndpointContent(
    endpointTag: String,
    endpoint: VpnEndpointState?,
    actions: VpnAuthActions,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
    netBird: NetBirdControl? = null,
    onOpenNetBirdPeer: (String) -> Unit = {},
    onOpenNetBirdExitNode: () -> Unit = {},
    onOpenNetBirdNetworks: () -> Unit = {},
) {
    val snackbar = LocalSnackbarEmitter.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val hazeState = rememberHazeState()
    val windowInsets = safeDrawingInsets()
    val listState = rememberLazyListState()
    val title = if (endpoint != null && endpoint.protocolName.isNotEmpty()) {
        "${endpoint.protocolName}: ${endpoint.tag}"
    } else {
        endpointTag
    }

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = scaffoldContentWindowInsets(),
        topBar = {
            CapsuleTopBar(
                hazeState = hazeState,
                navigationIcon = {
                    SimpleIconButton(
                        imageVector = vectorResource(Res.drawable.arrow_back),
                        contentDescription = stringResource(Res.string.back),
                        onClick = onBackPress,
                    )
                },
                title = { Text(title) },
                windowInsets = windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        val contentPadding = innerPadding.withNavigation()
        if (endpoint == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.vpn_endpoint_unavailable),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            return@Scaffold
        }
        val isNetBird = endpoint.endpointType == VPN_ENDPOINT_TYPE_NETBIRD && netBird != null
        val netBirdHolder = ifOrNull(isNetBird) {
            key(netBird, endpoint.tag) {
                rememberNetBirdStatusHolder(endpoint.tag, netBird)
            }
        }
        val challenge = endpoint.authChallenge?.takeIf {
            endpoint.state == VPN_ENDPOINT_STATE_AUTH_PENDING
        }

        val body: @Composable () -> Unit = {
            Row(modifier = Modifier.fillMaxSize().hazeSource(hazeState)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .fadingEdge(listState),
                    contentPadding = contentPadding,
                    verticalArrangement = if (isNetBird) {
                        Arrangement.Top
                    } else {
                        Arrangement.spacedBy(12.dp)
                    },
                ) {
                    if (netBirdHolder != null) {
                        netBirdEndpointContent(
                            initialEndpoint = endpoint,
                            statusState = netBirdHolder.state,
                            onReload = netBirdHolder::reload,
                            onLogin = netBirdHolder::login,
                            onOpenPeer = onOpenNetBirdPeer,
                            onOpenExitNode = onOpenNetBirdExitNode,
                            onOpenNetworks = onOpenNetBirdNetworks,
                            authCard = challenge?.let { activeChallenge ->
                                {
                                    VpnEndpointAuthCard(
                                        endpoint = endpoint,
                                        challenge = activeChallenge,
                                        actions = actions,
                                        showError = { message -> snackbar.show(StringOrRes.Direct(message)) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                            },
                        )
                    } else {
                        item(key = "status") {
                            VpnEndpointStatusCard(
                                endpoint = endpoint,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                            )
                        }
                        if (challenge != null) {
                            item(key = "auth:${challenge.id}") {
                                VpnEndpointAuthCard(
                                    endpoint = endpoint,
                                    challenge = challenge,
                                    actions = actions,
                                    showError = { message ->
                                        snackbar.show(StringOrRes.Direct(message))
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }
                BoxedVerticalScrollbar(
                    modifier = Modifier
                        .padding(contentPadding)
                        .fillMaxHeight(),
                    adapter = rememberScrollbarAdapter(scrollState = listState),
                    style = HusiScrollbarDefaults.style(),
                )
            }
        }
        if (isNetBird) {
            ProvidePreferenceLocals(content = body)
        } else {
            body()
        }
    }
}

@Composable
private fun VpnEndpointStatusCard(
    endpoint: VpnEndpointState,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(Res.string.status_status),
                style = MaterialTheme.typography.titleMedium,
            )
            VpnStatusInfoRow(
                label = stringResource(Res.string.state),
                value = vpnAuthStateText(endpoint.state, endpoint.stateText),
                color = vpnAuthStateColor(endpoint.state),
            )
            if (endpoint.error.isNotEmpty()) {
                Text(
                    text = endpoint.error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (endpoint.lastError.isNotEmpty()) {
                Text(
                    text = "${stringResource(Res.string.last_error)}: ${endpoint.lastError}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            endpoint.tunnelInfo?.takeIf {
                endpoint.state == VPN_ENDPOINT_STATE_CONNECTED
            }?.let { info ->
                VpnTunnelInfoRows(info)
            }
        }
    }
}

@Composable
private fun VpnTunnelInfoRows(info: VpnTunnelInfoState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (info.server.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.server_address), info.server)
        }
        if (info.flavor.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.flavor), info.flavor)
        }
        if (info.transport.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.transport), info.transport)
        }
        if (info.network.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.network), info.network)
        }
        if (info.cipher.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.cipher), info.cipher)
        }
        if (info.authMethod.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.auth_method), info.authMethod)
        }
        if (info.localAddress.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.local_address), info.localAddress)
        }
        if (info.remoteAddress.isNotEmpty()) {
            VpnStatusInfoRow(stringResource(Res.string.remote_address), info.remoteAddress)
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
        if (info.connectedSince > 0L) {
            VpnStatusInfoRow(
                stringResource(Res.string.connected_since),
                DisplayTime.dateTime(Instant.fromEpochSeconds(info.connectedSince)),
            )
        }
    }
}

@Composable
private fun VpnEndpointAuthCard(
    endpoint: VpnEndpointState,
    challenge: VpnAuthChallengeState,
    actions: VpnAuthActions,
    showError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val inputState = rememberVpnAuthInputState(endpoint.tag, challenge)
    val nowEpochSeconds = rememberVpnAuthNowEpochSeconds(challenge)
    var working by remember(challenge.id) { mutableStateOf(false) }
    val expired = challenge.deadline in 1..nowEpochSeconds
    val editable = !working && !expired
    val browserTitle = if (endpoint.protocolName.isNotEmpty()) {
        stringResource(Res.string.vpn_authentication_protocol, endpoint.protocolName)
    } else {
        stringResource(Res.string.vpn_authentication)
    }

    fun submit(browserResult: VpnBrowserResultState? = inputState.buildBrowserResult(challenge)) {
        scope.launch {
            working = true
            actions.submitAuthChallenge(
                endpointTag = endpoint.tag,
                challenge = challenge,
                formValues = challenge.form?.let { inputState.values.toMap() },
                browserResult = browserResult,
            )?.let(showError)
            working = false
        }
    }

    VpnAuthAuxDialogs(
        dialogTitle = browserTitle,
        challenge = challenge,
        inputState = inputState,
        onBrowserResult = { result -> submit(browserResult = result) },
        onError = showError,
    )

    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(Res.string.vpn_authentication),
                style = MaterialTheme.typography.titleMedium,
            )
            if (challenge.browser != null) {
                OutlinedButton(
                    enabled = editable,
                    onClick = { inputState.showBrowser = true },
                ) {
                    Text(stringResource(Res.string.auth_open_url))
                }
            }
            VpnDeviceCodeRequestButton(endpoint.tag, challenge, actions, editable, showError)
            VpnAuthChallengeContent(
                endpointTag = endpoint.tag,
                onError = showError,
                challenge = challenge,
                inputState = inputState,
                nowEpochSeconds = nowEpochSeconds,
                enabled = editable,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                OutlinedButton(
                    enabled = !working,
                    onClick = {
                        scope.launch {
                            working = true
                            actions.cancelAuthChallenge(endpoint.tag, challenge.id)?.let(showError)
                            working = false
                        }
                    },
                ) {
                    Text(stringResource(Res.string.cancel_auth))
                }
                if (challenge.answerable) {
                    Button(
                        enabled = editable,
                        onClick = { submit() },
                    ) {
                        Text(stringResource(Res.string.auth_submit))
                    }
                }
            }
        }
    }
}
