package fr.husi.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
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
import fr.husi.vpn.VPN_FIELD_KIND_PASSWORD
import fr.husi.vpn.VPN_FIELD_KIND_SELECT
import fr.husi.vpn.VPN_FIELD_KIND_TEXT
import fr.husi.vpn.VpnAuthChallengeState
import fr.husi.vpn.VpnAuthFormChoice
import fr.husi.vpn.VpnAuthFormField
import fr.husi.vpn.VpnAuthUrlState
import fr.husi.vpn.VpnBrowserMode
import fr.husi.vpn.VpnBrowserRequestState
import fr.husi.vpn.VpnBrowserResultState
import fr.husi.vpn.VpnEndpointState
import fr.husi.vpn.buildVpnAuthSubmission
import fr.husi.vpn.toEndpointStates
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
import io.github.xchacha20_poly1305.kpuri.Url
import java.io.IOException
import java.net.InetSocketAddress
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_CALLBACK_PORT = 8020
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
        VpnAuthSignal("challenge deadline expired; the server will retry the connection")

    class StreamFailed(message: String) : VpnAuthSignal(message)
}

internal class ApiVpnCommand(
    private val displayName: String,
    endpointType: String,
) : CliktCommand(displayName.lowercase()) {
    private val domain = displayName.lowercase()

    init {
        subcommands(
            ApiVpnStatusCommand(displayName, domain, endpointType),
            ApiVpnAuthCommand(displayName, domain, endpointType),
            ApiVpnCancelCommand(displayName, domain, endpointType),
        )
    }

    override fun help(context: Context) = "Manage $displayName endpoints"

    override fun run() = Unit
}

internal fun endpointOptionHelp(domain: String) =
    "$domain endpoint tag (default: the only configured endpoint)"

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

internal fun isRemoteVpnTarget(target: String): Boolean {
    val url = target.trim()
    if (url.isEmpty() || url.equals("local", ignoreCase = true)) return false
    val address = if (url.contains("://")) {
        url
    } else {
        "http://$url"
    }
    return !runCatching {
        Url.parse(address).host.orEmpty().isLoopbackHost()
    }.getOrDefault(false)
}

private fun VpnAuthUrlState.label() = if (local) "Local URL" else "Any-device URL"

private class ApiVpnStatusCommand(
    private val displayName: String,
    private val domain: String,
    private val endpointType: String,
) : ApiClientCommand("status") {
    private val endpointOption by option("-e", "--endpoint", help = endpointOptionHelp(domain))

    override fun help(context: Context) = "Print $displayName endpoint status"

    override fun run() = withClient { client ->
        val allEndpoints = withTimeout(CLI_STREAM_TIMEOUT) {
            client.subscribeVPNStatus().first().toEndpointStates(isRemote = isRemoteVpnTarget(api.url))
        }
        val endpoints = filterVpnEndpoints(allEndpoints, endpointType, endpointOption)
        if (endpoints.isEmpty()) {
            if (!endpointOption.isNullOrEmpty()) {
                throw VpnCliException("endpoint not found: $endpointOption")
            }
            writeStderrLine("no $domain endpoint is configured")
            return@withClient
        }
        for ([index, endpoint] in endpoints.withIndex()) {
            if (index > 0) println()
            val block = BlockWriter()
            block.addLine("Endpoint", endpoint.tag)
            if (endpointType.isEmpty() && endpoint.protocolName.isNotEmpty()) {
                block.addLine("Protocol", endpoint.protocolName)
            }
            block.addLine("State", endpoint.state)
            describeVpnEndpoint(block, endpoint)
            block.flush()
            if (endpoint.authChallenge != null) {
                writeStderrLine("")
                writeStderrLine("run \"$APP_NAME api $domain auth\" to continue")
            }
        }
    }
}

private fun describeVpnEndpoint(block: BlockWriter, endpoint: VpnEndpointState) {
    fun addDetail(label: String, value: String) {
        if (value.isNotEmpty()) block.addLine(label, value)
    }

    val challenge = endpoint.authChallenge
    val tunnel = endpoint.tunnelInfo
    when {
        challenge != null -> {
            block.addLine("Challenge", challengeSummary(challenge))
            addDetail("Message", challenge.message)
            for (link in challenge.activeUrls(Clock.System.now().epochSeconds)) {
                block.addLine(link.label(), link.url)
                addDetail("Code", link.code)
                if (link.deadline != 0L) {
                    block.addLine("URL deadline", "in ${formatGoDuration(vpnRemaining(link.deadline))}")
                }
            }
            if (challenge.links?.canRequestDeviceCode == true) block.addLine("Device code", "available")
            if (challenge.deadline != 0L) {
                block.addLine("Deadline", "in ${formatGoDuration(vpnRemaining(challenge.deadline))}")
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

private fun challengeSummary(challenge: VpnAuthChallengeState): String = when {
    challenge.form != null -> "form (${challenge.form.fields.size} fields)"
    challenge.localLoginRequired -> "local login required"
    challenge.links != null -> "links"
    challenge.browser != null -> when (challenge.browser.validatedMode) {
        is VpnBrowserMode.Callback -> "browser (callback)"
        is VpnBrowserMode.Cookie -> "browser (cookies)"
        is VpnBrowserMode.Header -> "browser (headers)"
        VpnBrowserMode.Invalid -> "browser"
    }

    else -> "message"
}

private class ApiVpnCancelCommand(
    private val displayName: String,
    private val domain: String,
    private val endpointType: String,
) : ApiClientCommand("cancel") {
    private val endpointOption by option("-e", "--endpoint", help = endpointOptionHelp(domain))

    override fun help(context: Context) = "Cancel the pending $displayName authentication challenge"

    override fun run() = withClient { client ->
        val allEndpoints = withTimeout(CLI_STREAM_TIMEOUT) {
            client.subscribeVPNStatus().first().toEndpointStates(isRemote = isRemoteVpnTarget(api.url))
        }
        val filtered = filterVpnEndpoints(allEndpoints, endpointType, endpointTag = null)
        val endpoint = resolveVpnEndpoint(filtered, endpointOption, domain) { it.tag }
        val challenge = endpoint.authChallenge
            ?: throw VpnCliException("no pending authentication challenge on ${endpoint.tag}")
        client.cancelVPNAuthChallenge(endpoint.tag, challenge.id)
        println("${endpoint.tag}: authentication challenge canceled")
    }
}

private class ApiVpnAuthCommand(
    private val displayName: String,
    private val domain: String,
    private val endpointType: String,
) : ApiClientCommand("auth") {
    private val endpointOption by option("-e", "--endpoint", help = endpointOptionHelp(domain))

    private val device by option("--device", help = "Prefer signing in on another device").flag()

    private val callbackPort by option(
        "--callback-port",
        help = "Local port for the browser single sign-on callback listener",
    ).int().restrictTo(1..65535).default(DEFAULT_CALLBACK_PORT)

    override fun help(context: Context) =
        "Answer $displayName authentication challenges.\n\nCtrl-C leaves the challenge pending: run the command again to resume, or use `cancel` to cancel it."

    override fun run() = withClient { client ->
        // No SIGINT handler: Ctrl-C just kills the process and the challenge stays pending in
        // the core. sing-box installs one only because Go needs it to cancel the stream context.
        coroutineScope {
            val isRemote = isRemoteVpnTarget(api.url)
            val watcher = VpnStatusWatcher()
            val collector = launch {
                watcher.collectFrom(
                    client.subscribeVPNStatus().map { update ->
                        filterVpnEndpoints(update.toEndpointStates(isRemote), endpointType, endpointTag = null)
                    },
                )
            }
            try {
                val first = withTimeout(CLI_STREAM_TIMEOUT) { watcher.awaitChange(0L) }
                first.error?.let { throw VpnCliException(it) }
                val endpoint = resolveVpnEndpoint(first.endpoints, endpointOption, domain) { it.tag }
                if (endpoint.authChallenge == null) {
                    when (endpoint.state) {
                        VPN_ENDPOINT_STATE_CONNECTED ->
                            throw VpnCliException("endpoint ${endpoint.tag} is already connected")

                        VPN_ENDPOINT_STATE_ERROR ->
                            throw VpnCliException("endpoint ${endpoint.tag} failed: ${endpoint.error}")
                    }
                }
                val input = InteractiveConsoleInput()
                runVpnAuthLoop(client, domain, callbackPort, watcher, input, endpoint.tag, device)
            } finally {
                collector.cancel()
            }
        }
    }
}

internal suspend fun runVpnAuthLoop(
    client: CoreClient,
    domain: String,
    callbackPort: Int,
    watcher: VpnStatusWatcher,
    input: InteractiveConsoleInput,
    endpointTag: String,
    device: Boolean,
) {
    var rendered: VpnAuthChallengeState? = null
    var waitingPrinted = false
    var revision = 0L
    while (true) {
        val snapshot = watcher.awaitChange(revision)
        snapshot.error?.let { throw VpnCliException(it) }
        revision = snapshot.revision
        val endpoint = snapshot.endpoints.firstOrNull { it.tag == endpointTag }
            ?: throw VpnCliException("endpoint not found: $endpointTag")
        val challenge = endpoint.authChallenge
        if (challenge == null) {
            rendered = null
            when (endpoint.state) {
                VPN_ENDPOINT_STATE_CONNECTED -> {
                    println("$endpointTag: connected")
                    return
                }

                VPN_ENDPOINT_STATE_ERROR ->
                    throw VpnCliException("endpoint $endpointTag failed: ${endpoint.error}")

                else -> if (!waitingPrinted) {
                    waitingPrinted = true
                    printErrorLine("waiting for an authentication challenge on $endpointTag...")
                }
            }
            continue
        }
        if (challenge == rendered) continue
        rendered = challenge
        waitingPrinted = false
        try {
            answerVpnChallenge(client, domain, callbackPort, watcher, input, endpoint, challenge, device)
        } catch (_: VpnAuthSignal.ChallengeUpdated) {
            // Re-render the updated challenge on the next iteration.
        } catch (e: VpnAuthSignal.ChallengeWithdrawn) {
            printErrorLine(e.message)
        } catch (e: VpnAuthSignal.DeadlineExpired) {
            writeAuthError(domain, e.message)
        } catch (e: VpnAuthSignal.StreamFailed) {
            throw VpnCliException(e.message)
        }
    }
}

private suspend fun answerVpnChallenge(
    client: CoreClient,
    domain: String,
    callbackPort: Int,
    watcher: VpnStatusWatcher,
    input: InteractiveConsoleInput,
    endpoint: VpnEndpointState,
    challenge: VpnAuthChallengeState,
    device: Boolean,
) = coroutineScope {
    val prompter = VpnAuthPrompter(input)
    val watchJob = launch {
        watchVpnChallenge(watcher, endpoint.tag, challenge, prompter)
    }
    try {
        handleVpnChallenge(client, domain, callbackPort, prompter, endpoint.tag, challenge, device)
    } finally {
        watchJob.cancel()
    }
}

private suspend fun handleVpnChallenge(
    client: CoreClient,
    domain: String,
    callbackPort: Int,
    prompter: VpnAuthPrompter,
    endpointTag: String,
    challenge: VpnAuthChallengeState,
    device: Boolean,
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
        form != null -> submitFormChallenge(client, domain, prompter, endpointTag, challenge, form.fields)
        browser != null -> submitBrowserChallenge(client, domain, callbackPort, prompter, endpointTag, challenge, browser)
        challenge.localLoginRequired -> printErrorLine("Sign in on the device running the VPN service.")
        challenge.links != null -> promptVpnLinks(client, endpointTag, challenge, prompter, device)
    }
}

private suspend fun submitFormChallenge(
    client: CoreClient,
    domain: String,
    prompter: VpnAuthPrompter,
    endpointTag: String,
    challenge: VpnAuthChallengeState,
    fields: List<VpnAuthFormField>,
) {
    requireAuthTerminal(domain)
    while (true) {
        val values = mutableMapOf<String, String>()
        for (field in fields) {
            values[field.submissionKey] = promptField(prompter, field)
        }
        val accepted = submitVpnResponse(domain) {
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
    domain: String,
    callbackPort: Int,
    prompter: VpnAuthPrompter,
    endpointTag: String,
    challenge: VpnAuthChallengeState,
    request: VpnBrowserRequestState,
) {
    while (true) {
        val answer = collectBrowserAnswer(domain, callbackPort, prompter, request)
        val accepted = submitVpnResponse(domain, "browser authentication rejected") {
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
    domain: String,
    callbackPort: Int,
    prompter: VpnAuthPrompter,
    request: VpnBrowserRequestState,
): BrowserAnswer = when (val mode = request.validatedMode) {
    is VpnBrowserMode.Callback -> {
        requireAuthTerminal(domain)
        val target = parseCallbackTarget(mode.prefixes, callbackPort)
        val capturedUrl = runCallbackListener(prompter, target, request.url)
        BrowserAnswer(
            VpnBrowserResultState(finalUrl = capturedUrl, cookies = emptyMap(), headers = emptyMap()),
            reportsFailure = false,
        )
    }

    is VpnBrowserMode.Cookie -> {
        requireAuthTerminal(domain)
        promptBrowserCookies(prompter, request.url, mode)
    }

    is VpnBrowserMode.Header -> throw VpnCliException(
        "this single sign-on requires reading HTTP response headers, which cannot be done from a terminal; use the $APP_NAME app",
    )

    VpnBrowserMode.Invalid -> throw VpnCliException(
        "browser authentication request must select exactly one valid completion mode",
    )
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
    endpointTag: String,
    challenge: VpnAuthChallengeState,
    prompter: VpnAuthPrompter,
    device: Boolean,
) {
    val now = Clock.System.now().epochSeconds
    if (challenge.deadline in 1..now) throw VpnAuthSignal.DeadlineExpired()
    val urls = challenge.activeUrls(now)
    for (link in urls) {
        printErrorLine("${link.label()}${formatVpnRemainingSuffix(link.deadline)}: ${link.url}")
        if (link.code.isNotEmpty()) {
            printErrorLine("  Code: ${link.code}")
        }
    }
    if (challenge.links?.canRequestDeviceCode == true) {
        if (device || urls.isEmpty()) {
            printErrorLine("requesting a device code...")
            try {
                client.requestVPNDeviceCode(endpointTag, challenge.id)
            } catch (e: CoreRpcException) {
                if (classifyVpnSubmitError(e) == VpnSubmitOutcome.STALE) {
                    throw VpnAuthSignal.ChallengeWithdrawn()
                }
                throw VpnCliException(e.message)
            }
            return
        }
        printErrorLine("Run with --device to sign in on another device.")
    }
    val target = urls.firstOrNull { it.local != device } ?: urls.firstOrNull()
    if (target != null && authInputIsTerminal && prompter.promptConfirm("Open ${target.label()} now? [Y/n] ")) {
        if (target in challenge.activeUrls(Clock.System.now().epochSeconds)) {
            openUri(target.url)?.let { printErrorLine("failed to open the default browser: $it") }
        } else {
            printErrorLine("Login link expired.")
        }
    }
    printErrorLine("waiting for the server" + formatVpnRemainingSuffix(challenge.deadline))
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
        val endpoint = snapshot.endpoints.firstOrNull { it.tag == endpointTag }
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
        val endpoints: List<VpnEndpointState>,
        val revision: Long,
        val error: String?,
    )

    val snapshots = MutableStateFlow(Snapshot(emptyList(), revision = 0L, error = null))

    /** Mirrors sing-box: collects until the stream ends or fails, then reports a terminal error. */
    suspend fun collectFrom(updates: Flow<List<VpnEndpointState>>) {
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

internal fun writeAuthError(domain: String, message: String) =
    printErrorLine("$domain auth: $message")

internal fun writeAuthHeader(endpointTag: String, title: String) =
    printErrorLine("\n$endpointTag: $title")

internal fun writeAuthBanner(banner: String) {
    for (line in banner.replace("\r\n", "\n").split('\n')) {
        printErrorLine("  $line")
    }
}

internal fun requireAuthTerminal(domain: String) {
    if (!authInputIsTerminal) {
        throw VpnCliException("$domain auth: authentication requires an interactive terminal")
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
    e.code == GrpcStatus.FAILED_PRECONDITION || "no pending" in e.message -> VpnSubmitOutcome.STALE
    else -> VpnSubmitOutcome.REJECTED
}

/**
 * Runs one submission attempt.
 *
 * @return true when the core accepted the answer, false when the user should be prompted again.
 */
internal suspend fun submitVpnResponse(
    domain: String,
    rejectedPrefix: String = "submit rejected",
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
                writeAuthError(domain, "$rejectedPrefix: ${e.message}")
                return false
            }
        }
    }
}

/** Go's `time.Until(deadline)`; [deadline] is unix seconds. */
internal fun vpnRemaining(deadline: Long): Duration =
    (deadline.seconds - System.currentTimeMillis().milliseconds).coerceAtLeast(Duration.ZERO)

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
