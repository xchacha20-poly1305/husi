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
    )
}
