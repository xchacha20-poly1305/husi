package fr.husi.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import fr.husi.CLI_STREAM_TIMEOUT
import fr.husi.core.CoreClient
import fr.husi.proto.daemon.NetBirdActiveExitNode
import fr.husi.proto.daemon.NetBirdEndpointStatus
import fr.husi.proto.daemon.NetBirdExitNodeSelection
import fr.husi.proto.daemon.NetBirdPeer
import fr.husi.proto.daemon.NetBirdPingResponse
import fr.husi.ui.vpn.NetBirdControl
import fr.husi.vpn.VPN_ENDPOINT_STATE_SUSPENDED
import fr.husi.vpn.VPN_ENDPOINT_TYPE_NETBIRD
import fr.husi.vpn.VpnEndpointState
import fr.husi.vpn.toState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private const val NETBIRD_ENDPOINT_HELP = "NetBird endpoint tag (default: the only NetBird endpoint)"
private const val NETBIRD_CONNECTED = "connected"
private const val NETBIRD_EXIT_DEFAULT = "default"
private const val NETBIRD_EXIT_DISABLED = "disabled"
private const val NETBIRD_EXIT_NETWORK = "network"
private const val NETBIRD_EXIT_PEER = "peer"
private const val NETBIRD_PING_COUNT = 10
private val NETBIRD_PING_TIMEOUT = 25.seconds

internal interface NetBirdEndpointFlagged {
    val endpointOption: String
}

internal abstract class ApiNetBirdCommandBase(name: String) : ApiClientCommand(name), NetBirdEndpointFlagged {
    val endpoint by option("--endpoint", help = NETBIRD_ENDPOINT_HELP).default("")

    override val endpointOption: String
        get() = endpoint

    protected fun requireNetBird(client: CoreClient): NetBirdControl =
        client.netBird ?: throw VpnCliException("NetBird control is not available")

    protected suspend fun fetchStatus(client: CoreClient): NetBirdEndpointStatus {
        val netBird = requireNetBird(client)
        val status = withTimeout(CLI_STREAM_TIMEOUT) {
            netBird.status(findEndpointOption()).first()
        }
        return validateNetBirdStatus(status)
    }

    protected fun resolvePeer(
        entries: List<NetBirdPeerEntry>,
        selector: String,
    ): NetBirdPeerEntry {
        val result = resolveNetBirdPeer(entries, selector)
        if (result.error != null) {
            echo(result.error, err = true)
            throw ProgramResult(1)
        }
        return result.entry!!
    }

    protected fun findEndpointOption(): String {
        if (endpoint.isNotEmpty()) return endpoint
        return generateSequence(currentContext.parent) { it.parent }
            .mapNotNull { it.command as? NetBirdEndpointFlagged }
            .firstOrNull { it.endpointOption.isNotEmpty() }
            ?.endpointOption.orEmpty()
    }
}

internal class ApiNetBirdCommand : CliktCommand("netbird") {
    init {
        subcommands(
            ApiVpnStatusCommand(
                displayName = "NetBird",
                domain = "netbird",
                endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
                authCommand = "netbird login",
            ),
            ApiNetBirdPeerCommand(),
            ApiNetBirdExitNodeCommand(),
            ApiNetBirdNetworkCommand(),
            ApiNetBirdPingCommand(),
            ApiNetBirdLoginCommand(),
            ApiNetBirdLogoutCommand(),
        )
    }

    override fun help(context: Context) = "Manage NetBird endpoints"

    override fun run() = Unit
}

internal class ApiNetBirdPeerCommand : CliktCommand("peer"), NetBirdEndpointFlagged {
    val endpoint by option("--endpoint", help = NETBIRD_ENDPOINT_HELP).default("")

    override val endpointOption: String
        get() = endpoint

    init {
        subcommands(
            ApiNetBirdPeerListCommand(),
            ApiNetBirdPeerShowCommand(),
        )
    }

    override fun help(context: Context) = "Manage NetBird peers"

    override fun run() = Unit
}

private class ApiNetBirdPeerListCommand : ApiNetBirdCommandBase("list") {
    override fun help(context: Context) = "List NetBird peers"

    override fun run() = withClient { client ->
        val endpoint = fetchStatus(client)
        val entries = netBirdPeerEntries(endpoint)
        val sortedEntries = if (entries.isNotEmpty() && entries[0].self) {
            listOf(entries[0]) + entries.drop(1).sortedBy { netBirdPeerName(it.peer).lowercase() }
        } else {
            entries.sortedBy { netBirdPeerName(it.peer).lowercase() }
        }
        val table = TableWriter(
            header = listOf("DNS NAME", "IP", "CONNECTION"),
            emptyMessage = "no peers",
        )
        for (entry in sortedEntries) {
            table.addRow(
                netBirdPeerName(entry.peer),
                netBirdPeerAddress(entry.peer),
                formatNetBirdConnection(entry),
            )
        }
        table.flush()
    }
}

private class ApiNetBirdPeerShowCommand : ApiNetBirdCommandBase("show") {
    private val peerSelector by argument(name = "peer", help = "NetBird peer")

    override fun help(context: Context) = "Print NetBird peer details"

    override fun run() = withClient { client ->
        val endpoint = fetchStatus(client)
        val entry = resolvePeer(netBirdPeerEntries(endpoint), peerSelector)
        val peer = entry.peer
        val exitNode = when {
            peer.exitNode -> "in use"
            peer.exitNodeOption -> "offered"
            else -> "no"
        }
        val block = BlockWriter()
        block.addLine("DNS name", peer.fqdn.removeSuffix("."))
        block.addLine("Host name", peer.hostName)
        block.addLine("Public key", peer.publicKey)
        block.addLine("Agent version", peer.agentVersion)
        block.addLine("IPs", peer.netBirdIPs.joinToString(", "))
        block.addLine("Connection", formatNetBirdConnection(entry))
        block.addLine("Endpoint", peer.endpoint)
        block.addLine("Relay server", peer.relayServer)
        block.addLine("Expired", formatYesNo(peer.expired))
        block.addLine("Exit node", exitNode)
        block.addLine("Rx bytes", peer.rxBytes.toString())
        block.addLine("Tx bytes", peer.txBytes.toString())
        block.flush()
    }
}

internal class ApiNetBirdExitNodeCommand : ApiNetBirdCommandBase("exit-node") {
    override val invokeWithoutSubcommand = true

    init {
        subcommands(
            ApiNetBirdExitNodeListCommand(),
            ApiNetBirdExitNodeSetCommand(),
            ApiNetBirdExitNodeClearCommand(),
            ApiNetBirdExitNodeResetCommand(),
        )
    }

    override fun help(context: Context) = "Print the current NetBird exit node"

    override fun run() {
        if (currentContext.invokedSubcommand != null) return
        withClient { client ->
            val endpoint = fetchStatus(client)
            val exitNode = endpoint.exitNode
            val selection = exitNode?.selection
            val selectionText = when (val mode = selection?.mode.orEmpty()) {
                NETBIRD_EXIT_DEFAULT -> {
                    val defaultNode = exitNode?.defaultExitNode.orEmpty().ifEmpty { "automatic" }
                    "default ($defaultNode)"
                }

                NETBIRD_EXIT_NETWORK -> "network ${selection?.networkID.orEmpty()}"
                NETBIRD_EXIT_PEER -> "peer ${netBirdPeerNameByKey(endpoint, selection?.publicKey.orEmpty())}"
                else -> mode
            }
            val block = BlockWriter()
            block.addLine("Selection", selectionText)
            block.addLine("IPv4", formatNetBirdActiveExitNode(endpoint, exitNode?.ipv4))
            block.addLine("IPv6", formatNetBirdActiveExitNode(endpoint, exitNode?.ipv6))
            val error = exitNode?.error.orEmpty()
            if (error.isNotEmpty()) {
                block.addLine("Error", error)
            }
            block.flush()
        }
    }
}

private class ApiNetBirdExitNodeListCommand : ApiNetBirdCommandBase("list") {
    override fun help(context: Context) = "List available NetBird exit nodes"

    override fun run() = withClient { client ->
        val endpoint = fetchStatus(client)
        val table = TableWriter(
            header = listOf("NETWORK", "PEER", "IP", "CONNECTION", "ACTIVE"),
            emptyMessage = "no exit nodes",
        )
        val exitNode = endpoint.exitNode
        for (network in endpoint.exitNodes) {
            val publicKeys = network.routes.flatMap { it.peers }.distinct()
            for (publicKey in publicKeys) {
                val peer = findNetBirdPeer(endpoint, publicKey) ?: continue
                val families = buildList {
                    val ipv4 = exitNode?.ipv4
                    if (ipv4 != null && ipv4.networkID == network.id && ipv4.publicKey == publicKey) {
                        add("IPv4")
                    }
                    val ipv6 = exitNode?.ipv6
                    if (ipv6 != null && ipv6.networkID == network.id && ipv6.publicKey == publicKey) {
                        add("IPv6")
                    }
                }
                table.addRow(
                    network.id,
                    netBirdPeerName(peer),
                    netBirdPeerAddress(peer),
                    formatNetBirdConnection(NetBirdPeerEntry(peer = peer)),
                    families.joinToString(", "),
                )
            }
        }
        table.flush()
    }
}

private class ApiNetBirdExitNodeSetCommand : ApiNetBirdCommandBase("set") {
    private val selector by argument(name = "network|peer", help = "NetBird network ID or peer")

    override fun help(context: Context) = "Use a NetBird network or peer as exit node"

    override fun run() = withClient { client ->
        val netBird = requireNetBird(client)
        val endpoint = fetchStatus(client)
        val selection = if (endpoint.exitNodes.any { it.id == selector }) {
            NetBirdExitNodeSelection(mode = NETBIRD_EXIT_NETWORK, networkID = selector)
        } else {
            val entry = resolvePeer(netBirdPeerEntries(endpoint), selector)
            NetBirdExitNodeSelection(mode = NETBIRD_EXIT_PEER, publicKey = entry.peer.publicKey)
        }
        netBird.selectExitNode(endpoint.status?.endpointTag.orEmpty(), selection)
    }
}

private class ApiNetBirdExitNodeClearCommand : ApiNetBirdCommandBase("clear") {
    override fun help(context: Context) = "Stop using a NetBird exit node"

    override fun run() = withClient { client ->
        val netBird = requireNetBird(client)
        netBird.selectExitNode(
            findEndpointOption(),
            NetBirdExitNodeSelection(mode = NETBIRD_EXIT_DISABLED),
        )
    }
}

private class ApiNetBirdExitNodeResetCommand : ApiNetBirdCommandBase("reset") {
    override fun help(context: Context) = "Use the default NetBird exit node"

    override fun run() = withClient { client ->
        val netBird = requireNetBird(client)
        netBird.selectExitNode(
            findEndpointOption(),
            NetBirdExitNodeSelection(mode = NETBIRD_EXIT_DEFAULT),
        )
    }
}

internal class ApiNetBirdNetworkCommand : CliktCommand("network"), NetBirdEndpointFlagged {
    val endpoint by option("--endpoint", help = NETBIRD_ENDPOINT_HELP).default("")

    override val endpointOption: String
        get() = endpoint

    init {
        subcommands(
            ApiNetBirdNetworkListCommand(),
            ApiNetBirdNetworkEnableCommand(),
            ApiNetBirdNetworkDisableCommand(),
        )
    }

    override fun help(context: Context) = "Manage NetBird networks"

    override fun run() = Unit
}

private class ApiNetBirdNetworkListCommand : ApiNetBirdCommandBase("list") {
    override fun help(context: Context) = "List NetBird networks"

    override fun run() = withClient { client ->
        val endpoint = fetchStatus(client)
        val table = TableWriter(
            header = listOf("NETWORK", "ENABLED", "ROUTE", "ADDRESSES", "ACTIVE PEER"),
            emptyMessage = "no networks",
        )
        for (network in endpoint.networks) {
            for (route in network.routes) {
                val destinations = buildList {
                    addAll(route.domains)
                    if (route.prefix.isNotEmpty()) {
                        add(route.prefix)
                    }
                }
                val activePeer = if (route.activePeer.isNotEmpty()) {
                    netBirdPeerNameByKey(endpoint, route.activePeer)
                } else {
                    ""
                }
                table.addRow(
                    network.id,
                    formatYesNo(network.enabled),
                    destinations.joinToString(", "),
                    route.addresses.joinToString(", "),
                    activePeer,
                )
            }
        }
        table.flush()
    }
}

private class ApiNetBirdNetworkEnableCommand : ApiNetBirdCommandBase("enable") {
    private val networkIDs by argument(name = "network", help = "NetBird network IDs").multiple(required = true)

    override fun help(context: Context) = "Enable NetBird networks"

    override fun run() = withClient { client ->
        val netBird = requireNetBird(client)
        netBird.setNetworksEnabled(findEndpointOption(), networkIDs.distinct(), enabled = true)
    }
}

private class ApiNetBirdNetworkDisableCommand : ApiNetBirdCommandBase("disable") {
    private val networkIDs by argument(name = "network", help = "NetBird network IDs").multiple(required = true)

    override fun help(context: Context) = "Disable NetBird networks"

    override fun run() = withClient { client ->
        val netBird = requireNetBird(client)
        netBird.setNetworksEnabled(findEndpointOption(), networkIDs.distinct(), enabled = false)
    }
}

private class ApiNetBirdPingCommand : ApiNetBirdCommandBase("ping") {
    private val peerSelector by argument(name = "peer", help = "NetBird peer")

    override fun help(context: Context) = "Ping a NetBird peer"

    override fun run() = withClient { client ->
        val netBird = requireNetBird(client)
        val endpoint = fetchStatus(client)
        val entry = resolvePeer(netBirdPeerEntries(endpoint), peerSelector)
        val peerAddress = netBirdPeerAddress(entry.peer)
        val peerName = netBirdPeerName(entry.peer).substringBefore('.')
        coroutineScope {
            val channel = Channel<NetBirdPingResponse>(Channel.UNLIMITED)
            val job = launch {
                try {
                    netBird.ping(endpoint.status?.endpointTag.orEmpty(), entry.peer.publicKey)
                        .collect { channel.send(it) }
                } catch (e: Throwable) {
                    channel.close(e)
                } finally {
                    channel.close()
                }
            }
            try {
                var pongCount = 0
                var lastRelayServer = ""
                while (pongCount < NETBIRD_PING_COUNT) {
                    val result = withTimeoutOrNull(NETBIRD_PING_TIMEOUT) {
                        channel.receiveCatching()
                    } ?: run {
                        echo("no reply from $peerName ($peerAddress) after $NETBIRD_PING_TIMEOUT", err = true)
                        throw ProgramResult(1)
                    }
                    if (result.isClosed) {
                        result.exceptionOrNull()?.let { throw it }
                        break
                    }
                    val response = result.getOrThrow()
                    if (response.error.isNotEmpty()) {
                        echo("ping error: ${response.error}", err = true)
                        throw ProgramResult(1)
                    }
                    println(formatNetBirdPong(peerName, peerAddress, response))
                    pongCount++
                    if (response.endpoint.isNotEmpty()) {
                        return@coroutineScope
                    }
                    lastRelayServer = response.relayServer
                }
                if (lastRelayServer.isNotEmpty()) {
                    println("direct connection not established, relayed by $lastRelayServer")
                } else {
                    println("direct connection not established")
                }
            } finally {
                job.cancel()
            }
        }
    }
}

private class ApiNetBirdLoginCommand : ApiClientCommand("login") {
    private val endpointOption by option("-e", "--endpoint", help = NETBIRD_ENDPOINT_HELP).default("")
    private val device by option(
        "--device",
        help = "Log in with a device code on another device when supported",
    ).flag()

    override fun help(context: Context) = "Start or resume NetBird login and wait for authentication"

    override fun run() = withClient { client ->
        try {
            withPendingAuthShutdownNotice { onChallengePendingChanged ->
                runNetBirdLogin(
                    client = client,
                    endpointTag = endpointOption,
                    device = device,
                    apiUrl = api.url,
                    onChallengePendingChanged = onChallengePendingChanged,
                )
            }
        } catch (e: VpnCliException) {
            throw wrapVpnAuthError("netbird login", e)
        }
    }
}

internal suspend fun runNetBirdLogin(
    client: CoreClient,
    endpointTag: String,
    device: Boolean = false,
    apiUrl: String = "",
    input: InteractiveConsoleInput = InteractiveConsoleInput(),
    onChallengePendingChanged: (Boolean) -> Unit = {},
) = coroutineScope {
    val netBird = client.netBird ?: throw VpnCliException("NetBird control is not available")
    var watcher = VpnStatusWatcher()
    var collector = launch {
        watcher.collectFrom(
            netBird.status(endpointTag).map {
                listOf(it.toVpnAuthStatus(endpointTag))
            },
        )
    }
    try {
        var first = withTimeout(CLI_STREAM_TIMEOUT) {
            watcher.awaitChange(0L)
        }
        first.error?.let { throw VpnCliException(it) }
        var status = validateVpnAuthEndpoint(
            first.endpoints.firstOrNull()
                ?: throw VpnCliException("no netbird endpoint is configured"),
        )
        val resolvedTag = status.endpoint.tag
        if (!status.netBirdRegistered && status.endpoint.authChallenge == null) {
            collector.cancel()
            netBird.login(resolvedTag)
            // Read a fresh snapshot so a retry cannot report the previous login error.
            watcher = VpnStatusWatcher()
            collector = launch {
                watcher.collectFrom(
                    netBird.status(resolvedTag).map { listOf(it.toVpnAuthStatus(resolvedTag)) },
                )
            }
            first = withTimeout(CLI_STREAM_TIMEOUT) {
                watcher.awaitChange(0L)
            }
            first.error?.let { throw VpnCliException(it) }
            status = validateVpnAuthEndpoint(
                first.endpoints.firstOrNull()
                    ?: throw VpnCliException("endpoint not found: $resolvedTag"),
            )
        }
        runVpnAuthLoop(
            client = client,
            authCommand = "netbird login",
            endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
            callbackPort = DEFAULT_CALLBACK_PORT,
            watcher = watcher,
            input = input,
            endpointTag = status.endpoint.tag,
            device = device,
            apiUrl = apiUrl,
            onChallengePendingChanged = onChallengePendingChanged,
        )
    } finally {
        collector.cancel()
    }
}

internal fun validateNetBirdStatus(status: NetBirdEndpointStatus): NetBirdEndpointStatus {
    val endpointStatus = status.status
    if (endpointStatus?.state == VPN_ENDPOINT_STATE_SUSPENDED) {
        throw VpnCliException("endpoint ${endpointStatus.endpointTag} is suspended")
    }
    return status
}

private fun NetBirdEndpointStatus.toVpnAuthStatus(fallbackTag: String): VpnAuthEndpointStatus {
    val endpoint = status?.toState(isRemote = false) ?: VpnEndpointState(
        tag = fallbackTag,
        endpointType = VPN_ENDPOINT_TYPE_NETBIRD,
        state = "",
    )
    return VpnAuthEndpointStatus(
        endpoint = endpoint,
        netBirdRegistered = registered,
    )
}

private class ApiNetBirdLogoutCommand : ApiNetBirdCommandBase("logout") {
    override fun help(context: Context) = "Log out of the NetBird network"

    override fun run() = withClient { client ->
        val netBird = requireNetBird(client)
        netBird.logout(findEndpointOption())
    }
}

internal data class NetBirdPeerEntry(
    val peer: NetBirdPeer,
    val self: Boolean = false,
)

internal class NetBirdPeerResolutionResult(
    val entry: NetBirdPeerEntry? = null,
    val error: String? = null,
)

internal fun netBirdPeerEntries(endpoint: NetBirdEndpointStatus): List<NetBirdPeerEntry> = buildList {
    endpoint.self?.let { add(NetBirdPeerEntry(peer = it, self = true)) }
    for (peer in endpoint.peers) {
        add(NetBirdPeerEntry(peer = peer))
    }
}

internal fun netBirdPeerName(peer: NetBirdPeer): String {
    var name = peer.fqdn.removeSuffix(".")
    if (name.isEmpty()) {
        name = peer.hostName
    }
    if (name.isEmpty()) {
        name = peer.publicKey
    }
    return name
}

internal fun findNetBirdPeer(endpoint: NetBirdEndpointStatus, publicKey: String): NetBirdPeer? =
    endpoint.peers.firstOrNull { it.publicKey == publicKey }

internal fun netBirdPeerNameByKey(endpoint: NetBirdEndpointStatus, publicKey: String): String {
    val peer = findNetBirdPeer(endpoint, publicKey) ?: return publicKey
    return netBirdPeerName(peer)
}

internal fun netBirdPeerAddress(peer: NetBirdPeer): String =
    peer.netBirdIPs.firstOrNull().orEmpty()

internal fun formatNetBirdConnection(entry: NetBirdPeerEntry): String = when {
    entry.self -> ""
    entry.peer.connection != NETBIRD_CONNECTED -> entry.peer.connection
    entry.peer.relayed -> "relayed"
    else -> "direct"
}

internal fun formatNetBirdActiveExitNode(
    endpoint: NetBirdEndpointStatus,
    active: NetBirdActiveExitNode?,
): String {
    if (active == null) return "none"
    return "${active.networkID} via ${netBirdPeerNameByKey(endpoint, active.publicKey)}"
}

internal fun formatNetBirdPong(
    peerName: String,
    peerAddress: String,
    response: NetBirdPingResponse,
): String {
    val via = response.endpoint.ifEmpty {
        if (response.relayServer.isEmpty()) "relay" else "relay ${response.relayServer}"
    }
    val latency = formatPingLatency(response.latencyMs)
    return "pong from $peerName ($peerAddress) via $via in $latency"
}

internal fun resolveNetBirdPeer(
    entries: List<NetBirdPeerEntry>,
    selector: String,
): NetBirdPeerResolutionResult {
    val selectorIp = parseIp(selector)
    val matchers: List<(NetBirdPeer) -> Boolean> = listOf(
        // Matcher 1: public key
        { peer -> peer.publicKey == selector },
        // Matcher 2: NetBird IP address
        { peer ->
            if (selectorIp == null) {
                false
            } else {
                peer.netBirdIPs.any { ip -> parseIp(ip) == selectorIp }
            }
        },
        // Matcher 3: full FQDN
        { peer ->
            val fqdn = peer.fqdn
            if (fqdn.isEmpty()) {
                false
            } else {
                fqdn.equals(selector, ignoreCase = true) ||
                    fqdn.removeSuffix(".").equals(selector, ignoreCase = true)
            }
        },
        // Matcher 4: first DNS label
        { peer ->
            val label = peer.fqdn.substringBefore('.')
            label.isNotEmpty() && label.equals(selector, ignoreCase = true)
        },
        // Matcher 5: host name
        { peer ->
            peer.hostName.isNotEmpty() && peer.hostName.equals(selector, ignoreCase = true)
        },
    )

    for (matcher in matchers) {
        val matches = entries.filter { matcher(it.peer) }
        if (matches.size == 1) {
            return NetBirdPeerResolutionResult(entry = matches[0])
        }
        if (matches.size > 1) {
            return NetBirdPeerResolutionResult(error = newNetBirdAmbiguousPeerError(selector, matches))
        }
    }
    return NetBirdPeerResolutionResult(error = "peer not found: $selector")
}

private fun newNetBirdAmbiguousPeerError(
    selector: String,
    matches: List<NetBirdPeerEntry>,
): String {
    val sortedMatches = matches.sortedBy { netBirdPeerName(it.peer).lowercase() }
    val names = sortedMatches.map { netBirdPeerName(it.peer) }
    val addresses = sortedMatches.map { netBirdPeerAddress(it.peer).ifEmpty { "-" } }
    val nameWidth = names.maxOf { it.length }
    val addressWidth = addresses.maxOf { it.length }
    return buildString {
        append("ambiguous peer: ")
        append(selector)
        for (index in sortedMatches.indices) {
            append("\n  ")
            append(names[index])
            append(" ".repeat(nameWidth - names[index].length + 3))
            append(addresses[index])
            append(" ".repeat(addressWidth - addresses[index].length + 3))
            append(sortedMatches[index].peer.publicKey)
        }
    }
}
