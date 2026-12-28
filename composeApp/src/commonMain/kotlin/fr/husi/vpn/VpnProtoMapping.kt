@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.vpn

import fr.husi.proto.daemon.VPNAuthChallenge
import fr.husi.proto.daemon.VPNAuthForm
import fr.husi.proto.daemon.VPNAuthFormResponse
import fr.husi.proto.daemon.VPNAuthResponseSubmission
import fr.husi.proto.daemon.VPNBrowserCookie
import fr.husi.proto.daemon.VPNBrowserHeader
import fr.husi.proto.daemon.VPNBrowserRequest
import fr.husi.proto.daemon.VPNBrowserResult
import fr.husi.proto.daemon.VPNEndpointStatus
import fr.husi.proto.daemon.VPNStatusUpdate
import fr.husi.proto.daemon.VPNTunnelInfo

fun VPNStatusUpdate.toEndpointStates(isRemote: Boolean = false): List<VpnEndpointState> {
    return endpoints.map {
        it.toState(isRemote)
    }
}

fun VPNEndpointStatus.toState(isRemote: Boolean = false) = VpnEndpointState(
    tag = endpointTag,
    endpointType = endpointType,
    protocolName = protocolName,
    state = state,
    stateText = stateText,
    error = error,
    lastError = lastError,
    tunnelInfo = tunnelInfo?.toState(),
    authChallenge = authChallenge?.toState(isRemote, endpointType),
)

fun VPNTunnelInfo.toState() = VpnTunnelInfoState(
    server = server,
    transport = transport,
    network = network,
    flavor = flavor,
    cipher = cipher,
    authMethod = authMethod,
    localAddress = localAddress,
    remoteAddress = remoteAddress,
    ipv4 = ipv4,
    ipv6 = ipv6,
    dns = dns,
    mtu = mtu,
    connectedSince = connectedSince,
)

@Suppress("DEPRECATION")
fun VPNAuthChallenge.toState(
    isRemote: Boolean = false,
    endpointType: String = "",
): VpnAuthChallengeState {
    val source = links
    val urls = source?.urls?.filter { it.url.isNotEmpty() }.orEmpty()
    val visibleLinks = when {
        source != null -> VpnAuthLinksState(
            urls = urls.filterNot { isRemote && it.local }.map {
                VpnAuthUrlState(it.url, it.local, it.code, it.deadline)
            },
            canRequestDeviceCode = source.canRequestDeviceCode,
        )
        openURL.isNotEmpty() -> VpnAuthLinksState(urls = listOf(VpnAuthUrlState(openURL)))
        else -> null
    }
    return VpnAuthChallengeState(
        id = id,
        banner = banner,
        message = message,
        error = error,
        deadline = deadline,
        username = username,
        form = form?.toState(),
        browser = browser?.toState(),
        links = visibleLinks,
        localLoginRequired = isRemote && form == null && browser == null &&
            visibleLinks?.urls.isNullOrEmpty() && visibleLinks?.canRequestDeviceCode != true &&
            (urls.any { it.local } || endpointType == VPN_ENDPOINT_TYPE_NETBIRD),
    )
}

fun VPNAuthForm.toState() = VpnAuthFormState(
    fields = fields.map { field ->
        VpnAuthFormField(
            submissionKey = field.submissionKey,
            name = field.name,
            label = field.label,
            kind = field.kind,
            value = field.value_,
            options = field.options.map { option ->
                VpnAuthFormChoice(value = option.value_, label = option.label)
            },
        )
    },
)

fun VPNBrowserRequest.toState(): VpnBrowserRequestState {
    val callback = callback
    val cookies = cookies
    val headers = headers
    val mode = when {
        callback != null -> VpnBrowserMode.Callback(prefixes = callback.prefixes)
        cookies != null -> VpnBrowserMode.Cookie(
            finalUrl = cookies.finalURL,
            names = cookies.names,
            earlyNames = cookies.earlyNames,
        )

        headers != null -> VpnBrowserMode.Header(
            required = headers.required,
            alternatives = headers.alternatives,
        )

        else -> VpnBrowserMode.Invalid
    }
    return VpnBrowserRequestState(
        url = url,
        storageId = storageID,
        mode = mode,
    )
}

fun VpnBrowserResultState.toProto() = VPNBrowserResult(
    finalURL = finalUrl,
    cookies = cookies
        .filterValues { it.isNotEmpty() }
        .map { (key, value) ->
            VPNBrowserCookie(
                name = key,
                value_ = value,
            )
        },
    headers = headers.mapNotNull { (key, value) ->
        value.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
            .takeIf { it.isNotEmpty() }
            ?.let {
                VPNBrowserHeader(
                    name = key,
                    values = it,
                )
            }
    },
)

fun buildVpnAuthSubmission(
    endpointTag: String,
    challengeId: String,
    formValues: Map<String, String>? = null,
    browserResult: VpnBrowserResultState? = null,
) = VPNAuthResponseSubmission(
    endpointTag = endpointTag,
    challengeID = challengeId,
    form = formValues?.let { VPNAuthFormResponse(values = it) },
    browser = ifOrNull(formValues == null) { browserResult?.toProto() },
)
