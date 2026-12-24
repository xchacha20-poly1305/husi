package fr.husi.ui.vpn

import fr.husi.vpn.PendingVpnAuth
import fr.husi.vpn.VpnAuthChallengeState
import fr.husi.vpn.VpnBrowserResultState
import fr.husi.vpn.VpnEndpointState
import kotlinx.coroutines.flow.StateFlow

interface VpnAuthActions {
    val endpoints: StateFlow<List<VpnEndpointState>>
    val pendingDialogAuth: StateFlow<PendingVpnAuth?>

    suspend fun submitAuthChallenge(
        endpointTag: String,
        challenge: VpnAuthChallengeState,
        formValues: Map<String, String>?,
        browserResult: VpnBrowserResultState?,
    ): String?

    suspend fun requestDeviceCode(endpointTag: String, challengeId: String): String?

    suspend fun cancelAuthChallenge(endpointTag: String, challengeId: String): String?

    fun dismissDialog(endpointTag: String, challengeId: String)

    fun undismissDialog(endpointTag: String, challengeId: String)

    fun setActiveEndpoint(endpointTag: String?)
}
