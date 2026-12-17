package fr.husi.ui.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.remote.RemoteState
import fr.husi.remote.RemoteSubscription
import fr.husi.tailscale.toTailscaleEndpoints
import fr.husi.ui.LocalNavigator
import fr.husi.ui.RemoteRoute
import fr.husi.ui.remote.RemoteBanner
import fr.husi.ui.remote.RemoteMenu
import org.koin.compose.koinInject

@Composable
internal fun RemoteDashboardBinding(page: DashboardPage) {
    val remote = koinInject<RemoteState>()
    val presenter = koinInject<RemoteDashboardPresenter>()
    val navigator = LocalNavigator.current
    val vpnEndpoints by remote.vpnActions.endpoints.collectAsStateWithLifecycle()
    val subscription = when (page) {
        DashboardPage.Stats -> RemoteSubscription.STATS
        DashboardPage.ProxySet -> RemoteSubscription.PROXY_SET
        DashboardPage.Connections -> RemoteSubscription.CONNECTIONS
    }
    LifecycleResumeEffect(remote, presenter, subscription) {
        val release = remote.retainSubscription(subscription)
        onPauseOrDispose {
            release()
            if (subscription == RemoteSubscription.PROXY_SET) {
                presenter.cancelUrlTests()
            }
        }
    }
    DashboardContent(
        dashboardViewModel = presenter,
        targetMenu = { count, dismiss -> RemoteMenu(count, dismiss) },
        onOpenTailscaleEndpoint = { navigator.navigateTo(RemoteRoute.Endpoint(it)) },
        onOpenVpnEndpoint = { navigator.navigateTo(RemoteRoute.VpnEndpoint(it)) },
        tailscaleEndpoints = remote.tailscale.toTailscaleEndpoints(),
        vpnEndpoints = vpnEndpoints,
        targetConnected = remote.connected,
        remoteSessionKey = remote.selected?.id?.hashCode()?.toLong(),
        remoteBanner = { RemoteBanner() },
        page = page,
    )
}
