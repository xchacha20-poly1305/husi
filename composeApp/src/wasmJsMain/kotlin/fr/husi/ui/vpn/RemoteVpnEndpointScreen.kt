package fr.husi.ui.vpn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.remote.RemoteState
import fr.husi.ui.LocalNavigator
import fr.husi.ui.RemoteRoute
import org.koin.compose.koinInject

@Composable
internal fun RemoteVpnEndpointBinding(tag: String) {
    val remote = koinInject<RemoteState>()
    val navigator = LocalNavigator.current
    DisposableEffect(remote, tag) {
        remote.vpnActions.setActiveEndpoint(tag)
        onDispose {
            remote.vpnActions.setActiveEndpoint(null)
        }
    }
    val endpoints by remote.vpnActions.endpoints.collectAsStateWithLifecycle()
    val endpoint = endpoints.firstOrNull { it.tag == tag }
    val session = remote.nativeSession
    val netBird = remember(session) { session?.client?.service?.let(::RemoteNetBirdControl) }
    VpnEndpointContent(
        endpointTag = tag,
        endpoint = endpoint,
        actions = remote.vpnActions,
        netBird = netBird,
        onBackPress = { navigator.popBackStack() },
        onOpenNetBirdPeer = { publicKey ->
            navigator.navigateTo(RemoteRoute.NetBirdPeer(tag, publicKey))
        },
        onOpenNetBirdExitNode = {
            navigator.navigateTo(RemoteRoute.NetBirdExitNode(tag))
        },
        onOpenNetBirdNetworks = {
            navigator.navigateTo(RemoteRoute.NetBirdNetworks(tag))
        },
    )
}

@Composable
internal fun RemoteNetBirdPeerBinding(tag: String, publicKey: String) {
    val remote = koinInject<RemoteState>()
    val navigator = LocalNavigator.current
    val session = remote.nativeSession
    val netBird = remember(session) {
        session?.client?.service?.let(::RemoteNetBirdControl)
    }
    NetBirdPeerContent(
        endpointTag = tag,
        publicKey = publicKey,
        control = netBird,
        onBackPress = { navigator.popBackStack() },
    )
}

@Composable
internal fun RemoteNetBirdExitNodeBinding(tag: String) {
    val remote = koinInject<RemoteState>()
    val navigator = LocalNavigator.current
    val session = remote.nativeSession
    val netBird = remember(session) {
        session?.client?.service?.let(::RemoteNetBirdControl)
    }
    NetBirdExitNodeContent(
        endpointTag = tag,
        control = netBird,
        onBackPress = { navigator.popBackStack() },
    )
}

@Composable
internal fun RemoteNetBirdNetworksBinding(tag: String) {
    val remote = koinInject<RemoteState>()
    val navigator = LocalNavigator.current
    val session = remote.nativeSession
    val netBird = remember(session) {
        session?.client?.service?.let(::RemoteNetBirdControl)
    }
    NetBirdNetworksContent(
        endpointTag = tag,
        control = netBird,
        onBackPress = { navigator.popBackStack() },
    )
}
