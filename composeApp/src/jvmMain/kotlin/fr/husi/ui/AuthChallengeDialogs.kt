package fr.husi.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import fr.husi.ui.vpn.VpnAuthController
import fr.husi.ui.vpn.VpnAuthDialog
import org.koin.compose.koinInject

@Composable
fun AuthChallengeDialogs(onDismissed: () -> Unit) {
    val vpnController = koinInject<VpnAuthController>()
    val pendingVpnAuth by vpnController.pendingDialogAuth.collectAsState()
    pendingVpnAuth?.let { pending ->
        VpnAuthDialog(
            pending = pending,
            actions = vpnController,
            onDismiss = {
                vpnController.dismissDialog(pending.endpointTag, pending.challenge.id)
                onDismissed()
            },
        )
    }
}
