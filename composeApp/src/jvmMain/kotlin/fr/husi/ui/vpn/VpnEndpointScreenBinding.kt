package fr.husi.ui.vpn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject

@Composable
fun VpnEndpointScreen(
    endpointTag: String,
    onBackPress: () -> Unit,
    onOpenNetBirdPeer: (String) -> Unit,
    onOpenNetBirdExitNode: () -> Unit,
    onOpenNetBirdNetworks: () -> Unit,
    modifier: Modifier = Modifier,
    controller: VpnAuthController = koinInject(),
) {
    DisposableEffect(controller, endpointTag) {
        controller.setActiveEndpoint(endpointTag)
        onDispose {
            controller.setActiveEndpoint(null)
        }
    }
    val endpoints by controller.endpoints.collectAsStateWithLifecycle()
    val endpoint = endpoints.firstOrNull { it.tag == endpointTag }
    val target by controller.targets.collectAsStateWithLifecycle()
    VpnEndpointContent(
        endpointTag = endpointTag,
        endpoint = endpoint,
        actions = controller,
        onBackPress = onBackPress,
        modifier = modifier,
        netBird = target?.client?.netBird,
        onOpenNetBirdPeer = onOpenNetBirdPeer,
        onOpenNetBirdExitNode = onOpenNetBirdExitNode,
        onOpenNetBirdNetworks = onOpenNetBirdNetworks,
    )
}

@Composable
fun NetBirdPeerScreen(
    endpointTag: String,
    publicKey: String,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
    controller: VpnAuthController = koinInject(),
) {
    val target by controller.targets.collectAsStateWithLifecycle()
    NetBirdPeerContent(
        endpointTag = endpointTag,
        publicKey = publicKey,
        control = target?.client?.netBird,
        onBackPress = onBackPress,
        modifier = modifier,
    )
}

@Composable
fun NetBirdExitNodeScreen(
    endpointTag: String,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
    controller: VpnAuthController = koinInject(),
) {
    val target by controller.targets.collectAsStateWithLifecycle()
    NetBirdExitNodeContent(
        endpointTag = endpointTag,
        control = target?.client?.netBird,
        onBackPress = onBackPress,
        modifier = modifier,
    )
}

@Composable
fun NetBirdNetworksScreen(
    endpointTag: String,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
    controller: VpnAuthController = koinInject(),
) {
    val target by controller.targets.collectAsStateWithLifecycle()
    NetBirdNetworksContent(
        endpointTag = endpointTag,
        control = target?.client?.netBird,
        onBackPress = onBackPress,
        modifier = modifier,
    )
}
