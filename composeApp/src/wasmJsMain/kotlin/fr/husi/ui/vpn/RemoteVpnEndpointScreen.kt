package fr.husi.ui.vpn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.remote.RemoteState
import fr.husi.ui.LocalNavigator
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
    VpnEndpointContent(
        endpointTag = tag,
        endpoint = endpoint,
        actions = remote.vpnActions,
        onBackPress = { navigator.popBackStack() },
    )
}
