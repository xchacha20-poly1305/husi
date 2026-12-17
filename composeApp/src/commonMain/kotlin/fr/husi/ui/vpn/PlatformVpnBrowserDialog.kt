package fr.husi.ui.vpn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import fr.husi.vpn.VpnBrowserRequestState
import fr.husi.vpn.VpnBrowserResultState

@Composable
internal expect fun PlatformVpnBrowserDialog(
    challengeId: String,
    title: String,
    request: VpnBrowserRequestState,
    visible: Boolean,
    onDismiss: () -> Unit,
    onResult: (VpnBrowserResultState) -> Unit,
    onError: (String) -> Unit,
)

@Composable
internal expect fun PlatformVpnBrowserAuthContent(
    request: VpnBrowserRequestState,
    finalUrl: String,
    onFinalUrlChange: (String) -> Unit,
    cookies: SnapshotStateMap<String, String>,
    headers: SnapshotStateMap<String, String>,
    enabled: Boolean,
)
