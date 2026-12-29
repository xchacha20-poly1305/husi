package fr.husi.vpn

const val VPN_ENDPOINT_TYPE_NETBIRD = "netbird"

const val VPN_ENDPOINT_STATE_CONNECTING = "connecting"
const val VPN_ENDPOINT_STATE_AUTH_PENDING = "auth-pending"
const val VPN_ENDPOINT_STATE_CONNECTED = "connected"
const val VPN_ENDPOINT_STATE_SUSPENDED = "suspended"
const val VPN_ENDPOINT_STATE_ERROR = "error"

const val VPN_ENDPOINT_TYPE_OPENCONNECT = "openconnect"
const val VPN_ENDPOINT_TYPE_OPENVPN = "openvpn-client"
const val VPN_ENDPOINT_TYPE_IKEV2 = "ikev2-client"
const val VPN_ENDPOINT_TYPE_SSTP = "sstp-client"

const val VPN_FIELD_KIND_TEXT = "text"
const val VPN_FIELD_KIND_PASSWORD = "password"
const val VPN_FIELD_KIND_SELECT = "select"

data class VpnAuthFormChoice(
    val value: String,
    val label: String,
)

data class VpnAuthFormField(
    val submissionKey: String,
    val name: String,
    val label: String,
    val kind: String,
    val value: String,
    val options: List<VpnAuthFormChoice> = emptyList(),
)

data class VpnAuthFormState(
    val fields: List<VpnAuthFormField>,
)

sealed interface VpnBrowserMode {
    data class Callback(val prefixes: List<String>) : VpnBrowserMode

    data class Cookie(
        val finalUrl: String,
        val names: List<String>,
        val earlyNames: List<String> = emptyList(),
    ) : VpnBrowserMode

    data class Header(
        val required: List<String>,
        val alternatives: List<String> = emptyList(),
    ) : VpnBrowserMode

    data object Invalid : VpnBrowserMode
}

data class VpnBrowserResultState(
    val finalUrl: String,
    val cookies: Map<String, String>,
    val headers: Map<String, String>,
)

data class VpnBrowserRequestState(
    val url: String,
    val storageId: String = "",
    val mode: VpnBrowserMode,
) {
    /**
     * Validates that the request selects a well-formed completion mode so neither front end
     * starts an authentication flow that the core will reject.
     */
    val validatedMode: VpnBrowserMode
        get() {
            if (url.isEmpty()) return VpnBrowserMode.Invalid
            return when (mode) {
                is VpnBrowserMode.Callback -> {
                    if (mode.prefixes.isEmpty() || mode.prefixes.hasEmptyOrDuplicate()) {
                        VpnBrowserMode.Invalid
                    } else {
                        mode
                    }
                }

                is VpnBrowserMode.Cookie -> {
                    val invalid = mode.names.isEmpty() ||
                        mode.names.hasEmptyOrDuplicate() ||
                        mode.earlyNames.hasEmptyOrDuplicate() ||
                        mode.earlyNames.any { it in mode.names }
                    if (invalid) VpnBrowserMode.Invalid else mode
                }

                is VpnBrowserMode.Header -> {
                    val allNames = mode.required + mode.alternatives
                    if (allNames.isEmpty() || allNames.hasEmptyOrDuplicate(ignoreCase = true)) {
                        VpnBrowserMode.Invalid
                    } else {
                        mode
                    }
                }

                VpnBrowserMode.Invalid -> VpnBrowserMode.Invalid
            }
        }

    fun buildResult(
        finalUrl: String,
        cookies: Map<String, String>,
        headers: Map<String, String>,
    ): VpnBrowserResultState = when (val activeMode = validatedMode) {
        is VpnBrowserMode.Callback -> VpnBrowserResultState(finalUrl, emptyMap(), emptyMap())
        is VpnBrowserMode.Cookie -> {
            val earlyResult = activeMode.earlyNames.firstNotNullOfOrNull { name ->
                cookies[name]?.takeIf { it.isNotEmpty() }?.let { value ->
                    VpnBrowserResultState("", mapOf(name to value), emptyMap())
                }
            }
            earlyResult ?: VpnBrowserResultState(
                finalUrl,
                cookies.filterKeys { it in activeMode.names },
                emptyMap(),
            )
        }

        is VpnBrowserMode.Header -> VpnBrowserResultState("", emptyMap(), headers)
        VpnBrowserMode.Invalid -> VpnBrowserResultState(finalUrl, cookies, headers)
    }
}

private fun List<String>.hasEmptyOrDuplicate(ignoreCase: Boolean = false): Boolean {
    val seen = mutableSetOf<String>()
    for (value in this) {
        if (value.isEmpty()) return true
        if (!seen.add(if (ignoreCase) value.lowercase() else value)) return true
    }
    return false
}

data class VpnAuthUrlState(
    val url: String,
    val local: Boolean = false,
    val code: String = "",
    val deadline: Long = 0L,
)

data class VpnAuthLinksState(
    val urls: List<VpnAuthUrlState> = emptyList(),
    val canRequestDeviceCode: Boolean = false,
)

data class VpnAuthChallengeState(
    val id: String,
    val banner: String = "",
    val message: String = "",
    val error: String = "",
    /** Unix seconds, zero when the challenge never expires. */
    val deadline: Long = 0L,
    val username: String = "",
    val form: VpnAuthFormState? = null,
    val browser: VpnBrowserRequestState? = null,
    val links: VpnAuthLinksState? = null,
    val localLoginRequired: Boolean = false,
) {
    fun activeUrls(nowEpochSeconds: Long): List<VpnAuthUrlState> {
        if (deadline in 1..nowEpochSeconds) return emptyList()
        return links?.urls.orEmpty().filter {
            it.deadline == 0L || it.deadline > nowEpochSeconds
        }
    }

    val answerable: Boolean
        get() = form != null || browser != null
}

data class VpnTunnelInfoState(
    val server: String = "",
    val transport: String = "",
    val network: String = "",
    val flavor: String = "",
    val cipher: String = "",
    val authMethod: String = "",
    val localAddress: String = "",
    val remoteAddress: String = "",
    val ipv4: List<String> = emptyList(),
    val ipv6: List<String> = emptyList(),
    val dns: List<String> = emptyList(),
    val mtu: Int = 0,
    /** Unix seconds, zero when unset. */
    val connectedSince: Long = 0L,
)

data class VpnEndpointState(
    val tag: String,
    val endpointType: String = "",
    val protocolName: String = "",
    val state: String,
    val stateText: String = "",
    val error: String = "",
    val lastError: String = "",
    val tunnelInfo: VpnTunnelInfoState? = null,
    val authChallenge: VpnAuthChallengeState? = null,
)

data class PendingVpnAuth(
    val endpointTag: String,
    val protocolName: String,
    val challenge: VpnAuthChallengeState,
)

data class VpnAuthPendingNotice(
    val endpointTag: String,
    val protocolName: String,
    val challengeId: String,
)

fun vpnAuthChallengeKey(endpointTag: String, challengeId: String): String = "$endpointTag\n$challengeId"

fun firstVpnAuthPending(endpoints: List<VpnEndpointState>): VpnAuthPendingNotice? {
    for (endpoint in endpoints) {
        if (endpoint.state != VPN_ENDPOINT_STATE_AUTH_PENDING) continue
        val challenge = endpoint.authChallenge ?: continue
        return VpnAuthPendingNotice(
            endpointTag = endpoint.tag,
            protocolName = endpoint.protocolName,
            challengeId = challenge.id,
        )
    }
    return null
}

/** Remaining time until [deadline], or null when the challenge never expires. */
fun formatVpnRemaining(deadline: Long, nowEpochSeconds: Long): String? {
    if (deadline <= 0L) return null
    val remaining = (deadline - nowEpochSeconds).coerceAtLeast(0L)
    return "${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')}"
}
