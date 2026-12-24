package fr.husi.ui.vpn

import fr.husi.core.remote.CoreTarget
import fr.husi.core.remote.requireRunning
import fr.husi.database.DataStore
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.database.SagerDatabase
import fr.husi.fmt.openconnect.OpenConnectBean
import fr.husi.fmt.openconnect.OpenConnectFormEntry
import fr.husi.ktx.Logs
import fr.husi.ktx.readableMessage
import fr.husi.vpn.PendingVpnAuth
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENCONNECT
import fr.husi.vpn.VPN_FIELD_KIND_PASSWORD
import fr.husi.vpn.VpnAuthChallengeState
import fr.husi.vpn.VpnBrowserResultState
import fr.husi.vpn.VpnEndpointState
import fr.husi.vpn.buildVpnAuthSubmission
import fr.husi.vpn.buildVpnDeviceCodeRequest
import fr.husi.vpn.toEndpointStates
import fr.husi.vpn.vpnAuthChallengeKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Long-lived owner of the unified VPN endpoint status subscription.
 *
 * The auth challenge lives in the core as part of the endpoint state; this
 * controller only mirrors it. Dismissing the dialog hides it locally (and
 * viewing the endpoint's detail screen suppresses the global dialog), while
 * [cancelAuthChallenge] aborts authentication in the core.
 */
class VpnAuthController(
    internal val targets: StateFlow<CoreTarget?>,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : VpnAuthActions {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var subscriptionJob: Job? = null

    override val endpoints: StateFlow<List<VpnEndpointState>>
        field = MutableStateFlow(emptyList())

    val pendingChallengeKeys: StateFlow<Set<String>> =
        endpoints.map { endpointList ->
            endpointList.mapNotNullTo(HashSet()) { endpoint ->
                endpoint.authChallenge?.takeIf {
                    endpoint.state == VPN_ENDPOINT_STATE_AUTH_PENDING
                }?.let { challenge ->
                    vpnAuthChallengeKey(endpoint.tag, challenge.id)
                }
            }
        }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    private val dismissedChallenges = MutableStateFlow<Set<String>>(emptySet())
    private val activeEndpointTag = MutableStateFlow<String?>(null)

    override val pendingDialogAuth: StateFlow<PendingVpnAuth?> =
        combine(
            endpoints,
            dismissedChallenges,
            activeEndpointTag,
        ) { endpointList, dismissed, activeTag ->
            endpointList.firstNotNullOfOrNull { endpoint ->
                if (endpoint.state != VPN_ENDPOINT_STATE_AUTH_PENDING) return@firstNotNullOfOrNull null
                if (endpoint.tag == activeTag) return@firstNotNullOfOrNull null
                val challenge = endpoint.authChallenge ?: return@firstNotNullOfOrNull null
                val key = vpnAuthChallengeKey(endpoint.tag, challenge.id)
                if (key in dismissed) return@firstNotNullOfOrNull null
                PendingVpnAuth(
                    endpointTag = endpoint.tag,
                    protocolName = endpoint.protocolName,
                    challenge = challenge,
                )
            }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            targets.collect { target ->
                stop()
                if (target != null) start(target)
            }
        }
    }

    private fun start(target: CoreTarget) {
        subscriptionJob = scope.launch {
            try {
                target.client.subscribeVPNStatus().collect { update ->
                    endpoints.value = update.toEndpointStates(isRemote = target.isRemote)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w("subscribe vpn status", e)
            }
        }
    }

    private fun stop() {
        subscriptionJob?.cancel()
        subscriptionJob = null
        endpoints.value = emptyList()
        dismissedChallenges.value = emptySet()
    }

    override fun dismissDialog(endpointTag: String, challengeId: String) {
        dismissedChallenges.update { it + vpnAuthChallengeKey(endpointTag, challengeId) }
    }

    override fun undismissDialog(endpointTag: String, challengeId: String) {
        dismissedChallenges.update { it - vpnAuthChallengeKey(endpointTag, challengeId) }
    }

    override fun setActiveEndpoint(endpointTag: String?) {
        activeEndpointTag.value = endpointTag
    }

    /** @return an error message, or null on success. */
    override suspend fun submitAuthChallenge(
        endpointTag: String,
        challenge: VpnAuthChallengeState,
        formValues: Map<String, String>?,
        browserResult: VpnBrowserResultState?,
    ): String? = perform("submit vpn auth challenge") { target ->
        target.client.submitVPNAuthResponse(
            buildVpnAuthSubmission(
                endpointTag = endpointTag,
                challengeId = challenge.id,
                formValues = formValues,
                browserResult = browserResult,
            ),
        )
        val endpointType = endpoints.value.firstOrNull { it.tag == endpointTag }?.endpointType
        if (!target.isRemote &&
            challenge.form != null &&
            formValues != null &&
            (endpointType == null || endpointType == VPN_ENDPOINT_TYPE_OPENCONNECT)
        ) {
            persistFormEntries(endpointTag, challenge, formValues)
        }
    }

    /**
     * Remember the submitted non-secret answers in the profile's
     * [OpenConnectBean.formEntries] so the next connection can replay
     * them without interaction.
     */
    private suspend fun persistFormEntries(
        endpointTag: String,
        challenge: VpnAuthChallengeState,
        values: Map<String, String>,
    ) {
        val newEntries = challenge.form?.fields.orEmpty().mapNotNull { field ->
            if (field.kind == VPN_FIELD_KIND_PASSWORD) return@mapNotNull null
            val value = values[field.submissionKey] ?: return@mapNotNull null
            if (value.isBlank()) return@mapNotNull null
            OpenConnectFormEntry(
                formId = challenge.id,
                submissionKey = field.submissionKey,
                name = field.name,
                value = value,
            )
        }
        if (newEntries.isEmpty()) return
        try {
            val profile = findProfile(endpointTag) ?: return
            val bean = profile.requireBean() as OpenConnectBean
            val replacedKeys = newEntries.mapTo(HashSet()) { it.formId to it.submissionKey }
            bean.formEntries = (bean.formEntries.filterNot {
                (it.formId to it.submissionKey) in replacedKeys
            } + newEntries).toList()
            val _ = profile.putBean(bean)
            ProfileManager.updateProfile(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logs.w("persist openconnect form entries", e)
        }
    }

    private suspend fun findProfile(endpointTag: String): ProxyEntity? {
        SagerDatabase.proxyDao.getById(DataStore.currentProfile.get())?.let { current ->
            if (current.requireBean() is OpenConnectBean && current.displayName() == endpointTag) {
                return current
            }
        }
        val candidates = SagerDatabase.proxyDao.getAll().filter { entity ->
            entity.requireBean() is OpenConnectBean && entity.displayName() == endpointTag
        }
        return candidates.singleOrNull()
    }

    /** @return an error message, or null on success. */
    override suspend fun requestDeviceCode(endpointTag: String, challengeId: String): String? =
        perform("request vpn device code") { target ->
            target.client.submitVPNAuthResponse(buildVpnDeviceCodeRequest(endpointTag, challengeId))
        }

    override suspend fun cancelAuthChallenge(endpointTag: String, challengeId: String): String? =
        perform("cancel vpn auth challenge") { target ->
            target.client.cancelVPNAuthChallenge(endpointTag, challengeId)
        }

    private suspend fun perform(action: String, block: suspend (CoreTarget) -> Unit): String? =
        withContext(dispatcher) {
            try {
                block(targets.requireRunning())
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w(action, e)
                e.readableMessage
            }
        }
}
