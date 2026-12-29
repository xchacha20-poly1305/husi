package fr.husi.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.restrictTo
import com.squareup.wire.GrpcStatus
import com.sun.net.httpserver.HttpServer
import fr.husi.APP_NAME
import fr.husi.CLI_STREAM_TIMEOUT
import fr.husi.core.CoreClient
import fr.husi.core.CoreRpcException
import fr.husi.ktx.isLoopbackHost
import fr.husi.ktx.joinAddress
import fr.husi.ktx.openUri
import fr.husi.ktx.readableMessage
import fr.husi.ktx.unwrapIPV6Host
import fr.husi.net.HttpStatus
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.VPN_ENDPOINT_STATE_ERROR
import fr.husi.vpn.VPN_ENDPOINT_STATE_SUSPENDED
import fr.husi.vpn.VPN_ENDPOINT_TYPE_NETBIRD
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENCONNECT
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENVPN
import fr.husi.vpn.VPN_FIELD_KIND_PASSWORD
import fr.husi.vpn.VPN_FIELD_KIND_SELECT
import fr.husi.vpn.VPN_FIELD_KIND_TEXT
import fr.husi.vpn.VpnAuthChallengeState
import fr.husi.vpn.VpnAuthFormChoice
import fr.husi.vpn.VpnAuthFormField
import fr.husi.vpn.VpnAuthLinksState
import fr.husi.vpn.VpnAuthUrlState
import fr.husi.vpn.VpnBrowserMode
import fr.husi.vpn.VpnBrowserRequestState
import fr.husi.vpn.VpnBrowserResultState
import fr.husi.vpn.VpnEndpointState
import fr.husi.vpn.buildVpnAuthSubmission
import fr.husi.vpn.toEndpointStates
import io.github.xchacha20_poly1305.kpuri.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal const val DEFAULT_CALLBACK_PORT = 8020
private const val LOOPBACK_LISTEN_ADDRESS = "127.0.0.1"

private const val CALLBACK_PAGE = """<!DOCTYPE html>
<html lang="en">
<head><meta charset="utf-8"><title>single sign-on</title></head>
<body style="font-family:system-ui,sans-serif;text-align:center;margin-top:4em">
<h3>Single sign-on completed</h3>
<p>You may close this tab and return to the terminal.</p>
</body>
</html>
"""

internal class VpnCliException(override val message: String) : Exception(message)

internal sealed class VpnAuthSignal(override val message: String) : Exception(message) {
    class ChallengeWithdrawn :
        VpnAuthSignal("challenge no longer pending, waiting for the next one")

    class ChallengeUpdated :
        VpnAuthSignal("challenge updated")

    class DeadlineExpired :
        VpnAuthSignal("challenge deadline expired")

    class StreamFailed(message: String) : VpnAuthSignal(message)
}

internal data class VpnAuthEndpointStatus(
    val endpoint: VpnEndpointState,
    val netBirdRegistered: Boolean = false,
)

internal class VpnLinksSession {
    var lastLink: VpnAuthUrlState? = null
}

internal interface VpnEndpointFlagged {
    val endpointOption: String?
}

internal abstract class ApiVpnCommandBase(
    name: String,
    endpointHelp: String,
) : ApiClientCommand(name), VpnEndpointFlagged {
    override val endpointOption by option("-e", "--endpoint", help = endpointHelp)

    protected fun findEndpointOption(): String? {
        if (!endpointOption.isNullOrEmpty()) return endpointOption
        return generateSequence(currentContext.parent) { it.parent }
            .mapNotNull { it.command as? VpnEndpointFlagged }
            .firstNotNullOfOrNull { it.endpointOption?.takeIf(String::isNotEmpty) }
    }
}

internal class ApiVpnCommand(
    private val displayName: String,
    endpointType: String,
) : CliktCommand(displayName.lowercase()), VpnEndpointFlagged {
    private val domain = displayName.lowercase()

    override val endpointOption by option("-e", "--endpoint", help = "$displayName endpoint tag")

    init {
        val supportsAuth = endpointType == VPN_ENDPOINT_TYPE_OPENCONNECT ||
            endpointType == VPN_ENDPOINT_TYPE_OPENVPN
        val authCommand = if (supportsAuth) "$domain auth" else ""
        val children = buildList<CliktCommand> {
            add(ApiVpnStatusCommand(displayName, domain, endpointType, authCommand))
            if (supportsAuth) {
                if (endpointType == VPN_ENDPOINT_TYPE_OPENCONNECT) {
                    add(ApiOpenConnectAuthCommand(displayName, domain, endpointType, authCommand))
                } else {
                    add(ApiVpnAuthCommand(displayName, domain, endpointType, authCommand))
                }
            }
        }
        subcommands(children)
    }

    override fun help(context: Context) = "Manage $displayName endpoints"

    override fun run() = Unit
}

internal fun filterVpnEndpoints(
    endpoints: List<VpnEndpointState>,
    endpointType: String,
    endpointTag: String?,
): List<VpnEndpointState> = endpoints.filter { endpoint ->
    (endpointType.isEmpty() || endpoint.endpointType == endpointType) &&
        (endpointTag.isNullOrEmpty() || endpoint.tag == endpointTag)
}

/**
 * Picks the endpoint a command targets: an explicit `--endpoint` tag must exist, otherwise the
 * single configured endpoint is implied.
 */
internal fun <T> resolveVpnEndpoint(
    endpoints: List<T>,
    endpointTag: String?,
    domain: String,
    tagOf: (T) -> String,
): T {
    if (!endpointTag.isNullOrEmpty()) {
        return endpoints.firstOrNull { tagOf(it) == endpointTag }
            ?: throw VpnCliException("endpoint not found: $endpointTag")
    }
    return when (endpoints.size) {
        0 -> throw VpnCliException("no $domain endpoint is configured")
        1 -> endpoints[0]
        else -> throw VpnCliException(
            "multiple $domain endpoints; select one with -e: " +
                endpoints.joinToString(", ") { tagOf(it) },
        )
    }
}

internal fun validateVpnAuthEndpoint(status: VpnAuthEndpointStatus): VpnAuthEndpointStatus {
    if (status.endpoint.state == VPN_ENDPOINT_STATE_SUSPENDED) {
        throw VpnCliException("endpoint ${status.endpoint.tag} is suspended")
    }
    return status
}

internal fun activeVpnAuthUrls(
    links: VpnAuthLinksState,
    nowEpochSeconds: Long,
): List<VpnAuthUrlState> = links.urls.filter { link ->
    link.deadline == 0L || link.deadline > nowEpochSeconds
}

internal fun isPlaintextRemoteApiUrl(target: String): Boolean {
    val url = target.trim()
    if (url.isEmpty() || url.equals("local", ignoreCase = true)) return false
    val address = if (url.contains("://")) {
        url
    } else {
        "http://$url"
    }
    val parsed = runCatching { Url.parse(address) }.getOrNull() ?: return false
    if (parsed.scheme.equals("https", ignoreCase = true)) return false
    return !parsed.host.orEmpty().isLoopbackHost()
}

internal fun wrapVpnAuthError(authCommand: String, error: VpnCliException): VpnCliException {
    val prefix = "$authCommand: "
    if (error.message.startsWith(prefix)) return error
    return VpnCliException(prefix + error.message)
}

internal inline fun <T> withPendingAuthShutdownNotice(
    block: (onChallengePendingChanged: (Boolean) -> Unit) -> T,
): T {
    val challengePending = AtomicBoolean(false)
    val hook = Thread {
        if (challengePending.get()) {
            printErrorLine("authentication is still pending — run this command again to continue")
        }
    }
    val runtime = Runtime.getRuntime()
    val registered = runCatching { runtime.addShutdownHook(hook) }.isSuccess
    return try {
        block { pending ->
            challengePending.set(pending)
        }
    } finally {
        challengePending.set(false)
        if (registered) {
            val _ = runCatching {
                runtime.removeShutdownHook(hook)
            }
        }
    }
}

internal class ApiVpnStatusCommand(
    private val displayName: String,
    private val domain: String,
    private val endpointType: String,
    private val authCommand: String,
) : ApiVpnCommandBase("status", "$displayName endpoint tag") {
    override fun help(context: Context) = "Print $displayName endpoint status"

    override fun run() = withClient { client ->
        val selectedTag = findEndpointOption()
        val allEndpoints = withTimeout(CLI_STREAM_TIMEOUT) {
            client.subscribeVPNStatus().first().toEndpointStates(isRemote = false)
        }
        val endpoints = filterVpnEndpoints(allEndpoints, endpointType, selectedTag)
        if (endpoints.isEmpty()) {
            if (!selectedTag.isNullOrEmpty()) {
                throw VpnCliException("endpoint not found: $selectedTag")
            }
            writeStderrLine("no $domain endpoint is configured")
            return@withClient
        }
        for ([index, endpoint] in endpoints.withIndex()) {
            if (index > 0) println()
            val block = BlockWriter()
            block.addLine("Endpoint", endpoint.tag)
            block.addLine("State", endpoint.state)
            describeVpnEndpoint(block, endpoint)
            block.flush()
            if (endpoint.authChallenge != null && authCommand.isNotEmpty()) {
                writeStderrLine("")
                writeStderrLine("""run "$APP_NAME api $authCommand" to continue""")
            }
        }
    }
}

internal fun describeVpnEndpoint(
    block: BlockWriter,
    endpoint: VpnEndpointState,
    nowEpochSeconds: Long = Clock.System.now().epochSeconds,
) {
    fun addDetail(label: String, value: String) {
        if (value.isNotEmpty()) block.addLine(label, value)
    }

    val challenge = endpoint.authChallenge
    val tunnel = endpoint.tunnelInfo
    when {
        challenge != null -> {
            when {
                challenge.form != null ->
                    block.addLine("Challenge", "form (${challenge.form.fields.size} fields)")

                challenge.links != null -> {
                    block.addLine("Challenge", "links")
                    for (link in activeVpnAuthUrls(challenge.links, nowEpochSeconds)) {
                        block.addLine(if (link.local) "Local URL" else "URL", link.url)
                        addDetail("Code", link.code)
                        if (link.deadline != 0L) {
                            block.addLine(
                                "URL expires",
                                "in ${formatGoDuration(vpnRemaining(link.deadline, nowEpochSeconds))}",
                            )
                        }
                    }
                    if (challenge.links.canRequestDeviceCode) {
                        block.addLine("Device code", "available")
                    }
                }

                challenge.browser != null -> {
                    val mode = when (challenge.browser.validatedMode) {
                        is VpnBrowserMode.Callback -> "browser (callback)"
                        is VpnBrowserMode.Cookie -> "browser (cookies)"
                        is VpnBrowserMode.Header -> "browser (headers)"
                        VpnBrowserMode.Invalid -> "browser"
                    }
                    block.addLine("Challenge", mode)
                }

                else -> block.addLine("Challenge", "message")
            }
            addDetail("Message", challenge.message)
            if (challenge.deadline != 0L) {
                block.addLine(
                    "Deadline",
                    "in ${formatGoDuration(vpnRemaining(challenge.deadline, nowEpochSeconds))}",
                )
            }
            addDetail("Error", challenge.error)
        }

        tunnel != null -> {
            addDetail("Server", tunnel.server)
            addDetail("Flavor", tunnel.flavor)
            addDetail("Transport", tunnel.transport)
            addDetail("Network", tunnel.network)
            addDetail("Cipher", tunnel.cipher)
            addDetail("Authentication", tunnel.authMethod)
            addDetail("Local address", tunnel.localAddress)
            addDetail("Remote address", tunnel.remoteAddress)
            addDetail("IPv4", tunnel.ipv4.joinToString(", "))
            addDetail("IPv6", tunnel.ipv6.joinToString(", "))
            addDetail("DNS", tunnel.dns.joinToString(", "))
            if (tunnel.mtu > 0) block.addLine("MTU", tunnel.mtu.toString())
            if (tunnel.connectedSince != 0L) {
                block.addLine("Connected since", formatVpnConnectedSince(tunnel.connectedSince))
            }
        }

        endpoint.error.isNotEmpty() -> block.addLine("Error", endpoint.error)

        else -> addDetail("Last error", endpoint.lastError)
    }
}

private open class ApiVpnAuthCommand(
    private val displayName: String,
    private val domain: String,
    private val endpointType: String,
    private val authCommand: String,
) : ApiVpnCommandBase("auth", "$displayName endpoint tag") {
    protected open val callbackPort: Int
        get() = DEFAULT_CALLBACK_PORT

    override fun help(context: Context) = "Answer $displayName authentication challenges"

    override fun run() = withClient { client ->
        try {
            withPendingAuthShutdownNotice { onChallengePendingChanged ->
                coroutineScope {
                    val watcher = VpnStatusWatcher()
                    val collector = launch {
                        watcher.collectFrom(
                            client.subscribeVPNStatus().map { update ->
                                filterVpnEndpoints(
                                    update.toEndpointStates(isRemote = false),
                                    endpointType,
                                    endpointTag = null,
                                ).map { VpnAuthEndpointStatus(it) }
                            },
                        )
                    }
                    try {
                        val first = withTimeout(CLI_STREAM_TIMEOUT) { watcher.awaitChange(0L) }
                        first.error?.let { throw VpnCliException(it) }
                        val status = validateVpnAuthEndpoint(
                            resolveVpnEndpoint(first.endpoints, findEndpointOption(), domain) {
                                it.endpoint.tag
                            },
                        )
                        when (status.endpoint.state) {
                            VPN_ENDPOINT_STATE_CONNECTED ->
                                throw VpnCliException("endpoint ${status.endpoint.tag} is already connected")

                            VPN_ENDPOINT_STATE_ERROR ->
                                throw VpnCliException(
                                    "endpoint ${status.endpoint.tag} failed: ${status.endpoint.error}",
                                )
                        }
                        val input = InteractiveConsoleInput()
                        runVpnAuthLoop(
                            client = client,
                            authCommand = authCommand,
                            endpointType = endpointType,
                            callbackPort = callbackPort,
                            watcher = watcher,
                            input = input,
                            endpointTag = status.endpoint.tag,
                            apiUrl = api.url,
                            onChallengePendingChanged = onChallengePendingChanged,
                        )
                    } finally {
                        collector.cancel()
                    }
                }
            }
        } catch (e: VpnCliException) {
            throw wrapVpnAuthError(authCommand, e)
        }
    }
}

private class ApiOpenConnectAuthCommand(
    displayName: String,
    domain: String,
    endpointType: String,
    authCommand: String,
) : ApiVpnAuthCommand(displayName, domain, endpointType, authCommand) {
    override val callbackPort by option(
        "--callback-port",
        help = "Local port for the browser single sign-on callback listener",
    ).int().restrictTo(1..65535).default(DEFAULT_CALLBACK_PORT)
}

internal suspend fun runVpnAuthLoop(
    client: CoreClient,
    authCommand: String,
    endpointType: String,
    callbackPort: Int,
    watcher: VpnStatusWatcher,
    input: InteractiveConsoleInput,
    endpointTag: String,
    device: Boolean = false,
    apiUrl: String = "",
    onChallengePendingChanged: (Boolean) -> Unit = {},
) {
    var rendered: VpnAuthChallengeState? = null
    var linksSession = VpnLinksSession()
    var waitingPrinted = false
    var revision = 0L
    while (true) {
        val snapshot = watcher.awaitChange(revision)
        snapshot.error?.let { throw VpnCliException(it) }
        revision = snapshot.revision
        val status = validateVpnAuthEndpoint(
            snapshot.endpoints.firstOrNull { it.endpoint.tag == endpointTag }
                ?: throw VpnCliException("endpoint not found: $endpointTag"),
        )
        val endpoint = status.endpoint
        val challenge = endpoint.authChallenge
        onChallengePendingChanged(challenge != null)
        when {
            endpoint.state == VPN_ENDPOINT_STATE_CONNECTED -> {
                println("$endpointTag: connected")
                return
            }

            endpoint.state == VPN_ENDPOINT_STATE_ERROR ->
                throw VpnCliException("endpoint $endpointTag failed: ${endpoint.error}")

            status.netBirdRegistered -> {
                println("$endpointTag: authenticated")
                return
            }

            challenge != null && challenge != rendered -> {
                if (rendered?.links == null || challenge.links == null || rendered.id != challenge.id) {
                    linksSession = VpnLinksSession()
                }
                rendered = challenge
                waitingPrinted = false
                try {
                    answerVpnChallenge(
                        client = client,
                        authCommand = authCommand,
                        endpointType = endpointType,
                        callbackPort = callbackPort,
                        watcher = watcher,
                        input = input,
                        linksSession = linksSession,
                        endpoint = endpoint,
                        challenge = challenge,
                        device = device,
                        apiUrl = apiUrl,
                    )
                } catch (_: VpnAuthSignal.ChallengeUpdated) {
                    // Re-render the updated challenge on the next iteration.
                } catch (e: VpnAuthSignal.ChallengeWithdrawn) {
                    printErrorLine(e.message)
                } catch (e: VpnAuthSignal.DeadlineExpired) {
                    writeAuthError(authCommand, e.message)
                } catch (e: VpnAuthSignal.StreamFailed) {
                    throw VpnCliException(e.message)
                }
            }

            challenge == null && !waitingPrinted -> {
                rendered = null
                waitingPrinted = true
                printErrorLine("waiting for $endpointTag to connect...")
            }
        }
    }
}

private suspend fun answerVpnChallenge(
    client: CoreClient,
    authCommand: String,
    endpointType: String,
    callbackPort: Int,
    watcher: VpnStatusWatcher,
    input: InteractiveConsoleInput,
    linksSession: VpnLinksSession,
    endpoint: VpnEndpointState,
    challenge: VpnAuthChallengeState,
    device: Boolean,
    apiUrl: String,
) = coroutineScope {
    val prompter = VpnAuthPrompter(input)
    val watchJob = launch {
        watchVpnChallenge(watcher, endpoint.tag, challenge, prompter)
    }
    try {
        handleVpnChallenge(
            client = client,
            authCommand = authCommand,
            endpointType = endpointType,
            callbackPort = callbackPort,
            prompter = prompter,
            linksSession = linksSession,
            endpointTag = endpoint.tag,
            challenge = challenge,
            device = device,
            apiUrl = apiUrl,
        )
    } finally {
        watchJob.cancel()
    }
}

private suspend fun handleVpnChallenge(
    client: CoreClient,
    authCommand: String,
    endpointType: String,
    callbackPort: Int,
    prompter: VpnAuthPrompter,
    linksSession: VpnLinksSession,
    endpointTag: String,
    challenge: VpnAuthChallengeState,
    device: Boolean,
    apiUrl: String,
) {
    val title = when {
        challenge.browser != null -> "browser authentication"
        challenge.form == null && challenge.links == null -> "notice"
        else -> "authentication"
    }
    writeAuthHeader(endpointTag, title)
    if (challenge.banner.isNotEmpty()) writeAuthBanner(challenge.banner)
    if (challenge.error.isNotEmpty()) printErrorLine("previous attempt failed: ${challenge.error}")
    if (challenge.username.isNotEmpty()) printErrorLine("user: ${challenge.username}")
    if (challenge.message.isNotEmpty()) {
        printErrorLine(challenge.message + formatVpnRemainingSuffix(challenge.deadline))
    }

    val form = challenge.form
    val browser = challenge.browser
    when {
        form != null -> submitFormChallenge(
            client = client,
            authCommand = authCommand,
            prompter = prompter,
            endpointTag = endpointTag,
            challenge = challenge,
            fields = form.fields,
        )

        browser != null -> submitBrowserChallenge(
            client = client,
            authCommand = authCommand,
            callbackPort = callbackPort,
            prompter = prompter,
            endpointTag = endpointTag,
            challenge = challenge,
            request = browser,
            apiUrl = apiUrl,
        )

        challenge.links != null -> promptVpnLinks(
            client = client,
            endpointType = endpointType,
            endpointTag = endpointTag,
            challenge = challenge,
            links = challenge.links,
            prompter = prompter,
            linksSession = linksSession,
            device = device,
        )
    }
}

private suspend fun submitFormChallenge(
    client: CoreClient,
    authCommand: String,
    prompter: VpnAuthPrompter,
    endpointTag: String,
    challenge: VpnAuthChallengeState,
    fields: List<VpnAuthFormField>,
) {
    requireAuthTerminal()
    while (true) {
        val values = mutableMapOf<String, String>()
        for (field in fields) {
            values[field.submissionKey] = promptField(prompter, field)
        }
        val accepted = submitVpnResponse(authCommand) {
            client.submitVPNAuthResponse(
                buildVpnAuthSubmission(
                    endpointTag = endpointTag,
                    challengeId = challenge.id,
                    formValues = values,
                ),
            )
        }
        if (accepted) return
    }
}

private suspend fun promptField(
    prompter: VpnAuthPrompter,
    field: VpnAuthFormField,
): String {
    val label = field.label.ifEmpty { field.name }
    return when (field.kind) {
        VPN_FIELD_KIND_TEXT -> prompter.promptText(label, field.value)
        VPN_FIELD_KIND_PASSWORD -> prompter.promptPassword(label, field.value)
        VPN_FIELD_KIND_SELECT -> promptSelect(prompter, label, field.options, field.value)
        else -> throw VpnCliException("unsupported authentication field kind: ${field.kind}")
    }
}

private suspend fun promptSelect(
    prompter: VpnAuthPrompter,
    label: String,
    options: List<VpnAuthFormChoice>,
    defaultValue: String,
): String {
    val prompt = label.removeSuffix(":")
    printErrorLine("$prompt:")
    for ([index, option] in options.withIndex()) {
        val optionLabel = option.label.ifEmpty { option.value }
        val defaultMark = if (option.value == defaultValue) "  [default]" else ""
        printErrorLine("  ${index + 1}) $optionLabel$defaultMark")
    }
    while (true) {
        val line = prompter.read("$prompt: ", hidden = false).trim()
        if (line.isEmpty() && defaultValue.isNotEmpty()) return defaultValue
        val selected = line.toIntOrNull()
        if (selected != null && selected in 1..options.size) return options[selected - 1].value
        if (options.any { it.value == line }) return line
        printErrorLine("select a number between 1 and ${options.size}")
    }
}

private class BrowserAnswer(
    val result: VpnBrowserResultState,
    val reportsFailure: Boolean,
)

private suspend fun submitBrowserChallenge(
    client: CoreClient,
    authCommand: String,
    callbackPort: Int,
    prompter: VpnAuthPrompter,
    endpointTag: String,
    challenge: VpnAuthChallengeState,
    request: VpnBrowserRequestState,
    apiUrl: String,
) {
    requireAuthTerminal()
    while (true) {
        val answer = collectBrowserAnswer(callbackPort, prompter, request)
        if (isPlaintextRemoteApiUrl(apiUrl)) {
            printErrorLine("warning: submitting single sign-on credentials over a plaintext API connection")
        }
        val accepted = submitVpnResponse(authCommand) {
            client.submitVPNAuthResponse(
                buildVpnAuthSubmission(
                    endpointTag = endpointTag,
                    challengeId = challenge.id,
                    browserResult = answer.result,
                ),
            )
        }
        if (accepted) {
            if (answer.reportsFailure) {
                printErrorLine("single sign-on failed; the client will retry authentication")
            }
            return
        }
    }
}

private suspend fun collectBrowserAnswer(
    callbackPort: Int,
    prompter: VpnAuthPrompter,
    request: VpnBrowserRequestState,
): BrowserAnswer = when (val mode = request.validatedMode) {
    is VpnBrowserMode.Callback -> {
        val target = parseCallbackTarget(mode.prefixes, callbackPort)
        val capturedUrl = runCallbackListener(prompter, target, request.url)
        BrowserAnswer(
            VpnBrowserResultState(finalUrl = capturedUrl, cookies = emptyMap(), headers = emptyMap()),
            reportsFailure = false,
        )
    }

    is VpnBrowserMode.Cookie -> promptBrowserCookies(prompter, request.url, mode)

    is VpnBrowserMode.Header -> throw VpnCliException(
        "use the $APP_NAME desktop application for single sign-on with HTTP response headers",
    )

    VpnBrowserMode.Invalid -> throw VpnCliException("unsupported browser authentication mode")
}

private suspend fun promptBrowserCookies(
    prompter: VpnAuthPrompter,
    loginUrl: String,
    mode: VpnBrowserMode.Cookie,
): BrowserAnswer {
    printErrorLine("This single sign-on must be completed manually.")
    printErrorLine("")
    printErrorLine(" 1. Open this URL in any browser:")
    printErrorLine("      $loginUrl")
    if (mode.finalUrl.isNotEmpty()) {
        printErrorLine(" 2. Sign in and wait for the browser to reach:")
        printErrorLine("      ${mode.finalUrl}")
    } else {
        printErrorLine(" 2. Sign in to the VPN gateway.")
    }
    printErrorLine(" 3. Open Developer Tools (F12) > Application > Cookies and enter")
    printErrorLine("    each requested cookie value for that site.")
    printErrorLine("")
    val errorCookieName = mode.earlyNames.firstOrNull()
    val cookies = mutableMapOf<String, String>()
    for ([index, name] in mode.names.withIndex()) {
        val offersError = index == 0 && errorCookieName != null
        val prompt = if (offersError) {
            "Cookie \"$name\" (or \"!\" if the page reported an error): "
        } else {
            "Cookie \"$name\": "
        }
        while (true) {
            val value = prompter.read(prompt, hidden = true)
            if (offersError && value == "!") {
                val errorValue = promptRequiredCookie(prompter, "Error cookie \"$errorCookieName\": ")
                return BrowserAnswer(
                    VpnBrowserResultState(
                        finalUrl = "",
                        cookies = mapOf(errorCookieName to errorValue),
                        headers = emptyMap(),
                    ),
                    reportsFailure = true,
                )
            }
            if (value.isEmpty()) {
                printErrorLine("cookie value must not be empty")
                continue
            }
            cookies[name] = value
            break
        }
    }
    printErrorLine(if (cookies.size == 1) "submitting 1 cookie" else "submitting ${cookies.size} cookies")
    return BrowserAnswer(
        VpnBrowserResultState(
            finalUrl = mode.finalUrl,
            cookies = cookies,
            headers = emptyMap(),
        ),
        reportsFailure = false,
    )
}

private suspend fun promptRequiredCookie(prompter: VpnAuthPrompter, prompt: String): String {
    while (true) {
        val value = prompter.read(prompt, hidden = true)
        if (value.isNotEmpty()) return value
        printErrorLine("cookie value must not be empty")
    }
}

private suspend fun promptVpnLinks(
    client: CoreClient,
    endpointType: String,
    endpointTag: String,
    challenge: VpnAuthChallengeState,
    links: VpnAuthLinksState,
    prompter: VpnAuthPrompter,
    linksSession: VpnLinksSession,
    device: Boolean,
) {
    val urls = activeVpnAuthUrls(links, Clock.System.now().epochSeconds)
    var localUrl: VpnAuthUrlState? = null
    var anyDeviceUrl: VpnAuthUrlState? = null
    for (link in urls) {
        val title = if (link.local) {
            if (localUrl == null) localUrl = link
            "You must open this link on the device running $APP_NAME"
        } else {
            if (anyDeviceUrl == null) anyDeviceUrl = link
            if (urls.size > 1 || link.code.isNotEmpty() || links.canRequestDeviceCode) {
                "Sign in on any device"
            } else {
                "Complete authentication in your browser"
            }
        }
        printErrorLine("$title${formatVpnRemainingSuffix(link.deadline)}:")
        printErrorLine("")
        printErrorLine("  ${link.url}")
        if (link.code.isNotEmpty()) {
            printErrorLine("  code: ${link.code}")
        }
        printErrorLine("")
    }
    if (endpointType == VPN_ENDPOINT_TYPE_NETBIRD && links.canRequestDeviceCode) {
        if (device || urls.isEmpty()) {
            requestVpnDeviceCode(client, endpointTag, challenge.id, prompter, linksSession)
            return
        }
        printErrorLine("Run this command with --device to sign in on another device.")
    }
    var target = anyDeviceUrl
    var prompt = "Open it now? [Y/n] "
    if (localUrl != null && (!device || anyDeviceUrl == null)) {
        target = localUrl
        prompt = "Open the local login link now? [Y/n] "
    } else if (urls.size > 1) {
        prompt = "Open the link for any device now? [Y/n] "
    }
    if (target != null && linksSession.lastLink != target) {
        linksSession.lastLink = target
        if (authInputIsTerminal && prompter.promptConfirm(prompt)) {
            if (target.deadline == 0L || target.deadline > Clock.System.now().epochSeconds) {
                openUri(target.url)?.let { printErrorLine("failed to open the default browser: $it") }
            }
        }
    }
    printErrorLine("waiting for the server" + formatVpnRemainingSuffix(challenge.deadline))
}

private suspend fun requestVpnDeviceCode(
    client: CoreClient,
    endpointTag: String,
    challengeId: String,
    prompter: VpnAuthPrompter,
    linksSession: VpnLinksSession,
) {
    val previousLink = linksSession.lastLink
    if (previousLink != null && !previousLink.local) {
        if (!authInputIsTerminal) {
            throw VpnCliException(
                "the device code is no longer valid, run this command again to request a new one",
            )
        }
        val confirmed = prompter.promptConfirm(
            "The device code is no longer valid. Request a new one? [Y/n] ",
        )
        if (!confirmed) {
            throw VpnCliException("the device code is no longer valid")
        }
    }
    linksSession.lastLink = null
    printErrorLine("requesting a device code...")
    try {
        client.requestVPNDeviceCode(endpointTag, challengeId)
    } catch (e: CoreRpcException) {
        if (classifyVpnSubmitError(e) == VpnSubmitOutcome.STALE) {
            throw VpnAuthSignal.ChallengeWithdrawn()
        }
        throw VpnCliException(e.message)
    }
}

private class CallbackTarget(val scheme: String, val host: String, val port: Int) {
    fun resolve(requestUri: String): String = "$scheme://${joinAddress(host, port)}$requestUri"
}

private fun parseCallbackTarget(prefixes: List<String>, defaultPort: Int): CallbackTarget {
    var scheme = ""
    var host = ""
    var port = -1
    for (prefix in prefixes) {
        val url = runCatching { Url.parse(prefix) }.getOrNull()
        val prefixHost = url?.host.orEmpty()
        if (!prefixHost.isLoopbackHost()) {
            throw VpnCliException("callback URL prefix is not on loopback: $prefix")
        }
        if (scheme.isEmpty()) {
            scheme = url?.scheme.orEmpty()
            host = prefixHost.unwrapIPV6Host()
        }
        val prefixPort = url?.port?.toIntOrNull()
        if (port == -1 && prefixPort != null) {
            port = prefixPort
        }
    }
    return CallbackTarget(scheme, host, if (port == -1) defaultPort else port)
}

/** Serves the single sign-on callback until the browser hits it, or the challenge is withdrawn. */
private suspend fun runCallbackListener(
    prompter: VpnAuthPrompter,
    target: CallbackTarget,
    loginUrl: String,
): String {
    val server = try {
        HttpServer.create(InetSocketAddress(LOOPBACK_LISTEN_ADDRESS, target.port), 0)
    } catch (e: IOException) {
        throw VpnCliException(
            "cannot listen on $LOOPBACK_LISTEN_ADDRESS:${target.port}: ${e.readableMessage}; pass --callback-port",
        )
    }
    val callbackUri = CompletableDeferred<String>()
    server.createContext("/") { exchange ->
        callbackUri.complete(exchange.requestURI.toString())
        val body = CALLBACK_PAGE.toByteArray()
        exchange.responseHeaders.set("Content-Type", "text/html; charset=utf-8")
        exchange.responseHeaders.set("Connection", "close")
        exchange.sendResponseHeaders(HttpStatus.OK, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
    }
    server.executor = null
    server.start()
    try {
        printErrorLine("Complete single sign-on in your browser; this command finishes automatically.")
        printErrorLine("")
        printErrorLine("  listening on  ${target.resolve("/")}")
        printErrorLine("  url           $loginUrl")
        printErrorLine("")
        if (!prompter.promptConfirm("Open it now? [Y/n] ")) {
            printErrorLine("waiting for the callback...")
        } else {
            val openError = openUri(loginUrl)
            if (openError != null) {
                printErrorLine("failed to open the default browser: $openError")
                printErrorLine("waiting for the callback...")
            } else {
                printErrorLine("opened in the default browser; waiting for the callback...")
            }
        }
        return select {
            callbackUri.onAwait { requestUri ->
                printErrorLine("received callback")
                target.resolve(requestUri)
            }
            prompter.aborted.onAwait { throw it }
        }
    } finally {
        server.stop(0)
    }
}

private suspend fun watchVpnChallenge(
    watcher: VpnStatusWatcher,
    endpointTag: String,
    rendered: VpnAuthChallengeState,
    prompter: VpnAuthPrompter,
) {
    var revision = 0L
    while (true) {
        val snapshot = watcher.awaitChange(revision)
        snapshot.error?.let {
            prompter.abort(VpnAuthSignal.StreamFailed(it))
            return
        }
        revision = snapshot.revision
        val endpoint = snapshot.endpoints.firstOrNull { it.endpoint.tag == endpointTag }?.endpoint
        val challenge = endpoint?.authChallenge
        if (challenge == null || challenge.id != rendered.id) {
            prompter.abort(VpnAuthSignal.ChallengeWithdrawn())
            return
        }
        if (challenge != rendered) {
            prompter.abort(VpnAuthSignal.ChallengeUpdated())
            return
        }
        val deadline = challenge.deadline
        if (deadline == 0L) continue
        val next = withTimeoutOrNull(vpnRemaining(deadline)) { watcher.awaitChange(revision) }
        if (next == null) {
            prompter.abort(VpnAuthSignal.DeadlineExpired())
            return
        }
        // The new snapshot is re-read from the top: awaitChange(revision) hands it back.
    }
}

internal class VpnStatusWatcher {
    internal data class Snapshot(
        val endpoints: List<VpnAuthEndpointStatus>,
        val revision: Long,
        val error: String?,
    )

    val snapshots = MutableStateFlow(Snapshot(emptyList(), revision = 0L, error = null))

    /** Mirrors sing-box: collects until the stream ends or fails, then reports a terminal error. */
    suspend fun collectFrom(updates: Flow<List<VpnAuthEndpointStatus>>) {
        try {
            updates.collect { endpoints ->
                snapshots.update { Snapshot(endpoints, it.revision + 1, error = null) }
            }
            fail("api service closed the status stream")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e.readableMessage)
        }
    }

    /** The first snapshot newer than [sinceRevision]; returns the current one when it already is. */
    suspend fun awaitChange(sinceRevision: Long): Snapshot =
        snapshots.first { it.revision > sinceRevision }

    private fun fail(message: String) {
        snapshots.update { Snapshot(it.endpoints, it.revision + 1, message) }
    }
}

internal class InteractiveConsoleInput {
    private val mutex = Mutex()

    suspend fun read(prompt: String, hidden: Boolean): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            System.err.print(prompt)
            readConsoleLine(hidden)
        }
    }

    private fun readConsoleLine(hidden: Boolean): String {
        if (hidden) {
            val console = System.console() ?: throw IOException("no console for hidden input")
            val chars = console.readPassword() ?: throw IOException("stdin closed")
            return String(chars)
        }
        return readlnOrNull() ?: throw IOException("stdin closed")
    }
}

internal class VpnAuthPrompter(private val input: InteractiveConsoleInput) {
    /** Completed at most once; every pending or later prompt then throws the signal. */
    val aborted = CompletableDeferred<VpnAuthSignal>()
    private val readScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun abort(signal: VpnAuthSignal) {
        aborted.complete(signal)
        readScope.cancel()
    }

    suspend fun read(prompt: String, hidden: Boolean): String {
        if (aborted.isCompleted) throw aborted.await()
        val result = readScope.async {
            runCatching {
                input.read(prompt, hidden)
            }
        }
        return try {
            select {
                result.onAwait { outcome ->
                    outcome.getOrElse { throw VpnCliException(it.readableMessage) }
                }
                aborted.onAwait { throw it }
            }
        } catch (e: Throwable) {
            result.cancel()
            throw e
        }
    }

    suspend fun promptText(label: String, value: String): String {
        var prompt = label.removeSuffix(":")
        if (value.isNotEmpty()) prompt += " [$value]"
        return read("$prompt: ", hidden = false).ifEmpty { value }
    }

    suspend fun promptPassword(label: String, value: String): String {
        var prompt = label.removeSuffix(":")
        if (value.isNotEmpty()) prompt += " (unchanged)"
        return read("$prompt: ", hidden = true).ifEmpty { value }
    }

    suspend fun promptConfirm(prompt: String): Boolean =
        when (read(prompt, hidden = false).trim().lowercase()) {
            "", "y", "yes" -> true
            else -> false
        }
}

internal fun writeAuthError(authCommand: String, message: String) =
    printErrorLine("$authCommand: $message")

internal fun writeAuthHeader(endpointTag: String, title: String) =
    printErrorLine("\n$endpointTag: $title")

internal fun writeAuthBanner(banner: String) {
    for (line in banner.replace("\r\n", "\n").split('\n')) {
        printErrorLine("  $line")
    }
}

internal fun requireAuthTerminal() {
    if (!authInputIsTerminal) {
        throw VpnCliException("authentication requires an interactive terminal")
    }
}

internal enum class VpnSubmitOutcome {
    REJECTED,
    STALE,
    FATAL,
}

private val FATAL_SUBMIT_CODES = setOf(
    GrpcStatus.UNAVAILABLE,
    GrpcStatus.CANCELLED,
    GrpcStatus.DEADLINE_EXCEEDED,
    GrpcStatus.UNAUTHENTICATED,
    GrpcStatus.UNIMPLEMENTED,
)

internal fun classifyVpnSubmitError(e: CoreRpcException): VpnSubmitOutcome = when {
    e.code in FATAL_SUBMIT_CODES -> VpnSubmitOutcome.FATAL
    e.code == GrpcStatus.FAILED_PRECONDITION -> VpnSubmitOutcome.STALE
    else -> VpnSubmitOutcome.REJECTED
}

/**
 * Runs one submission attempt.
 *
 * @return true when the core accepted the answer, false when the user should be prompted again.
 */
internal suspend fun submitVpnResponse(
    authCommand: String,
    submit: suspend () -> Unit,
): Boolean {
    try {
        submit()
        return true
    } catch (e: CoreRpcException) {
        when (classifyVpnSubmitError(e)) {
            VpnSubmitOutcome.STALE -> throw VpnAuthSignal.ChallengeWithdrawn()
            VpnSubmitOutcome.FATAL -> throw VpnCliException(e.message)
            VpnSubmitOutcome.REJECTED -> {
                writeAuthError(authCommand, "submit rejected: ${e.message}")
                return false
            }
        }
    }
}

/** Go's `time.Until(deadline)`; [deadline] is unix seconds. */
internal fun vpnRemaining(
    deadline: Long,
    nowEpochSeconds: Long = Clock.System.now().epochSeconds,
): Duration = (deadline - nowEpochSeconds).coerceAtLeast(0L).seconds

/** ` (<remaining> remaining)`, or "" when the challenge never expires. */
internal fun formatVpnRemainingSuffix(deadline: Long): String {
    if (deadline == 0L) return ""
    return " (${formatGoDuration(vpnRemaining(deadline))} remaining)"
}

/** `<RFC3339> (<elapsed>)` like sing-box; [connectedSince] is unix seconds, "" when unset. */
internal fun formatVpnConnectedSince(connectedSince: Long): String {
    if (connectedSince == 0L) return ""
    val since = connectedSince.seconds
    val elapsed = System.currentTimeMillis().milliseconds - since
    return "${formatApiTime(since.inWholeMilliseconds)} (${formatGoDuration(elapsed)})"
}
