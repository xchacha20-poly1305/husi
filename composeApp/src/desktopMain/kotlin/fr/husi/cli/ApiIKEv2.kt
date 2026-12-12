package fr.husi.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.subcommands
import fr.husi.CLI_STREAM_TIMEOUT
import fr.husi.vpn.toState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

private const val IKEV2_NAME = "ikev2"

internal class ApiIKEv2Command : CliktCommand(IKEV2_NAME) {
    init {
        subcommands(
            ApiIKEv2StatusCommand(),
        )
    }

    override fun help(context: Context) = "Inspect IKEv2 endpoints"

    override fun run() = Unit
}

private class ApiIKEv2StatusCommand : ApiClientCommand("status") {
    override fun help(context: Context) = "Print IKEv2 endpoint status"

    override fun run() = withClient { client ->
        val update = withTimeout(CLI_STREAM_TIMEOUT) {
            client.subscribeIKEv2Status().first()
        }
        val endpoints = update.endpoints.map {
            it.toState()
        }
        if (endpoints.isEmpty()) {
            writeStderrLine("no $IKEV2_NAME endpoint is configured")
            return@withClient
        }
        for ([index, endpoint] in endpoints.withIndex()) {
            if (index > 0) {
                println()
            }
            val block = BlockWriter()
            block.addLine("Endpoint", endpoint.tag)
            block.addLine("State", endpoint.state)
            if (endpoint.error.isNotEmpty()) {
                block.addLine("Error", endpoint.error)
            } else if (endpoint.lastError.isNotEmpty()) {
                block.addLine("Last error", endpoint.lastError)
            }
            val tunnelInfo = endpoint.tunnelInfo
            if (tunnelInfo != null) {
                if (tunnelInfo.server.isNotEmpty()) block.addLine("Server", tunnelInfo.server)
                if (tunnelInfo.transport.isNotEmpty()) block.addLine("Transport", tunnelInfo.transport)
                if (tunnelInfo.localAddress.isNotEmpty()) block.addLine("Local address", tunnelInfo.localAddress)
                if (tunnelInfo.remoteAddress.isNotEmpty()) block.addLine("Remote address", tunnelInfo.remoteAddress)
                if (tunnelInfo.ipv4.isNotEmpty()) block.addLine("IPv4", tunnelInfo.ipv4.joinToString(", "))
                if (tunnelInfo.ipv6.isNotEmpty()) block.addLine("IPv6", tunnelInfo.ipv6.joinToString(", "))
                if (tunnelInfo.dns.isNotEmpty()) block.addLine("DNS", tunnelInfo.dns.joinToString(", "))
                if (tunnelInfo.mtu > 0) block.addLine("MTU", tunnelInfo.mtu.toString())
                if (tunnelInfo.connectedSince > 0L) {
                    block.addLine("Connected since", formatVpnConnectedSince(tunnelInfo.connectedSince))
                }
            }
            block.flush()
        }
    }
}
