package fr.husi.ui.vpn

import fr.husi.proto.daemon.VPNAuthChallengeCancel
import fr.husi.proto.daemon.VPNStatusUpdate
import fr.husi.remote.RemoteState
import fr.husi.vpn.PendingVpnAuth
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VpnAuthChallengeState
import fr.husi.vpn.VpnBrowserResultState
import fr.husi.vpn.VpnEndpointState
import fr.husi.vpn.buildVpnAuthSubmission
import fr.husi.vpn.buildVpnDeviceCodeRequest
import fr.husi.vpn.toEndpointStates
import fr.husi.vpn.vpnAuthChallengeKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal class RemoteVpnActions(private val state: RemoteState) : VpnAuthActions {
    override val endpoints: StateFlow<List<VpnEndpointState>>
        field = MutableStateFlow(emptyList())

    val pendingChallengeKeys: StateFlow<Set<String>>
        field = MutableStateFlow(emptySet())

    override val pendingDialogAuth: StateFlow<PendingVpnAuth?>
        field = MutableStateFlow(null)

    private val dismissedChallenges = mutableSetOf<String>()
    private var activeEndpointTag: String? = null

    fun update(value: VPNStatusUpdate): List<VpnEndpointState> {
        val mapped = value.toEndpointStates(isRemote = true)
        endpoints.value = mapped
        recomputePending(mapped)
        return mapped
    }

    override fun dismissDialog(endpointTag: String, challengeId: String) {
        dismissedChallenges.add(vpnAuthChallengeKey(endpointTag, challengeId))
        recomputePending(endpoints.value)
    }

    override fun undismissDialog(endpointTag: String, challengeId: String) {
        if (dismissedChallenges.remove(vpnAuthChallengeKey(endpointTag, challengeId))) {
            recomputePending(endpoints.value)
        }
    }

    override fun setActiveEndpoint(endpointTag: String?) {
        if (activeEndpointTag == endpointTag) return
        activeEndpointTag = endpointTag
        recomputePending(endpoints.value)
    }

    fun clearDismissed() {
        if (dismissedChallenges.isEmpty()) return
        dismissedChallenges.clear()
        recomputePending(endpoints.value)
    }

    private fun recomputePending(list: List<VpnEndpointState>) {
        val keys = HashSet<String>()
        var firstDialog: PendingVpnAuth? = null
        for (endpoint in list) {
            if (endpoint.state != VPN_ENDPOINT_STATE_AUTH_PENDING) continue
            val challenge = endpoint.authChallenge ?: continue
            val key = vpnAuthChallengeKey(endpoint.tag, challenge.id)
            keys.add(key)
            if (firstDialog == null &&
                endpoint.tag != activeEndpointTag &&
                key !in dismissedChallenges
            ) {
                firstDialog = PendingVpnAuth(
                    endpointTag = endpoint.tag,
                    protocolName = endpoint.protocolName,
                    challenge = challenge,
                )
            }
        }
        pendingChallengeKeys.value = keys
        pendingDialogAuth.value = firstDialog
    }

    override suspend fun submitAuthChallenge(
        endpointTag: String,
        challenge: VpnAuthChallengeState,
        formValues: Map<String, String>?,
        browserResult: VpnBrowserResultState?,
    ): String? = state.perform {
        SubmitVPNAuthResponse().execute(
            buildVpnAuthSubmission(
                endpointTag = endpointTag,
                challengeId = challenge.id,
                formValues = formValues,
                browserResult = browserResult,
            ),
        )
    }

    override suspend fun requestDeviceCode(endpointTag: String, challengeId: String): String? =
        state.perform {
            SubmitVPNAuthResponse().execute(buildVpnDeviceCodeRequest(endpointTag, challengeId))
        }

    override suspend fun cancelAuthChallenge(endpointTag: String, challengeId: String): String? =
        state.perform {
            CancelVPNAuthChallenge().execute(
                VPNAuthChallengeCancel(endpointTag = endpointTag, challengeID = challengeId),
            )
        }
}
