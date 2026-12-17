package fr.husi.ui.vpn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.platform.LocalUriHandler
import fr.husi.vpn.VpnBrowserRequestState
import fr.husi.vpn.VpnBrowserResultState

@Composable
internal actual fun PlatformVpnBrowserDialog(
    challengeId: String,
    title: String,
    request: VpnBrowserRequestState,
    visible: Boolean,
    onDismiss: () -> Unit,
    onResult: (VpnBrowserResultState) -> Unit,
    onError: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(challengeId, visible) {
        if (visible) {
            runCatching { uriHandler.openUri(request.url) }
                .onFailure { onError(it.message ?: "open browser failed") }
            onDismiss()
        }
    }
}

@Composable
internal actual fun PlatformVpnBrowserAuthContent(
    request: VpnBrowserRequestState,
    finalUrl: String,
    onFinalUrlChange: (String) -> Unit,
    cookies: SnapshotStateMap<String, String>,
    headers: SnapshotStateMap<String, String>,
    enabled: Boolean,
) {
    VpnBrowserAuthContent(
        request = request,
        finalUrl = finalUrl,
        onFinalUrlChange = onFinalUrlChange,
        cookies = cookies,
        headers = headers,
        enabled = enabled,
    )
}
