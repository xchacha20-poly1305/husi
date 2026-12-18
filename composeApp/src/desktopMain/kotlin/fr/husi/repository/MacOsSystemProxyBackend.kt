package fr.husi.repository

import com.squareup.wire.GrpcStatus
import fr.husi.core.CoreClient
import fr.husi.core.CoreRpcException
import fr.husi.ktx.Logs
import fr.husi.proto.v1.SetSystemProxyRequest
import fr.husi.proto.v1.SystemProxyEndpoint
import fr.husi.proto.v1.SystemProxyServiceUpdate
import java.net.InetAddress
import java.net.NetworkInterface

private const val NETWORKSETUP = "networksetup"

internal data class MacOsProxyService(
    val name: String?,
    val device: String?,
    val enabled: Boolean,
    val inCurrentSet: Boolean,
    val http: SystemProxyEndpoint = SystemProxyEndpoint(),
    val https: SystemProxyEndpoint = SystemProxyEndpoint(),
    val socks: SystemProxyEndpoint = SystemProxyEndpoint(),
)

internal interface MacOsProxyReader {
    fun readServices(trackedServices: Set<String>): Map<String, MacOsProxyService>
}

internal class MacOsSystemProxyBackend(
    private val reader: MacOsProxyReader = MacOsSystemConfiguration,
    private val daemonClient: () -> CoreClient? = { null },
    private val runner: SystemCommandRunner = ProcessCommandRunner,
    private val activeDevicesProvider: () -> Set<String> = ::detectActiveNetworkDevices,
) : SystemProxyBackend {

    private var appliedServices = emptySet<String>()
    private var applyPending = false

    override val needsCleanup: Boolean
        get() = appliedServices.isNotEmpty() || applyPending

    override suspend fun enable(host: String, port: Int) {
        val activeDevices = activeDevicesProvider()
        val services = reader.readServices(appliedServices)
        val eligible = services.filterValues { it.inCurrentSet && it.enabled }
        val targets = eligible.filterValues { it.device in activeDevices }.keys.ifEmpty { eligible.keys }

        val updates = buildMap {
            for ([id, service] in services) {
                val update = when (id) {
                    in targets -> computeEnableUpdate(id, service, host, port)
                    in appliedServices -> computeDisableUpdate(id, service)
                    else -> null
                }
                if (update != null) {
                    put(id, update)
                }
            }
        }

        if (updates.isEmpty() && !applyPending) {
            appliedServices = targets
            return
        }

        val client = daemonClient()
        if (client != null) {
            val appliedByDaemon = tryApplyViaDaemon(
                client = client,
                updates = updates.values.toList(),
                allowUnavailableFallback = false,
                onFailure = {
                    appliedServices = appliedServices + targets
                    applyPending = true
                },
            )
            if (appliedByDaemon) {
                appliedServices = targets
                applyPending = false
                return
            }
        }

        applyEnableViaNetworkSetup(
            services = services,
            targets = targets,
            updates = updates,
        )
    }

    override suspend fun disable() {
        if (!needsCleanup) return
        val services = reader.readServices(appliedServices)
        val updates = buildMap {
            for (id in appliedServices) {
                val update = services[id]?.let { computeDisableUpdate(id, it) }
                if (update != null) {
                    put(id, update)
                }
            }
        }

        if (updates.isEmpty() && !applyPending) {
            appliedServices = emptySet()
            return
        }

        val client = daemonClient()
        if (client != null) {
            val appliedByDaemon = tryApplyViaDaemon(
                client = client,
                updates = updates.values.toList(),
                allowUnavailableFallback = true,
                onFailure = {
                    applyPending = true
                },
            )
            if (appliedByDaemon) {
                appliedServices = emptySet()
                applyPending = false
                return
            }
        }

        applyDisableViaNetworkSetup(services = services, updates = updates)
    }

    private suspend fun tryApplyViaDaemon(
        client: CoreClient,
        updates: List<SystemProxyServiceUpdate>,
        allowUnavailableFallback: Boolean,
        onFailure: () -> Unit,
    ): Boolean {
        val request = SetSystemProxyRequest(
            services = updates,
            apply_pending = applyPending,
        )
        return try {
            client.setSystemProxy(request)
            true
        } catch (e: CoreRpcException) {
            val canFallback = e.code == GrpcStatus.UNIMPLEMENTED ||
                (allowUnavailableFallback && e.code == GrpcStatus.UNAVAILABLE)
            if (canFallback) {
                Logs.d("daemon system proxy unavailable (${e.code}), falling back to networksetup")
                false
            } else {
                onFailure()
                throw e
            }
        } catch (e: Exception) {
            onFailure()
            throw e
        }
    }

    private fun applyEnableViaNetworkSetup(
        services: Map<String, MacOsProxyService>,
        targets: Set<String>,
        updates: Map<String, SystemProxyServiceUpdate>,
    ) {
        val tracked = appliedServices.toMutableSet()
        for (id in appliedServices - targets) {
            val update = updates[id]
            if (update == null) {
                tracked.remove(id)
                continue
            }
            val service = services[id]
            val serviceName = service?.name
            if (service == null || !service.inCurrentSet || serviceName.isNullOrBlank()) {
                tracked.remove(id)
                continue
            }
            // Best-effort cleanup so a stale interface failure does not block enabling active ones.
            if (runDisableCommandsBestEffort(serviceName, update) == null) {
                tracked.remove(id)
            }
        }
        appliedServices = tracked.toSet()

        for (id in targets) {
            val update = updates[id]
            if (update == null) {
                tracked.add(id)
                appliedServices = tracked.toSet()
                continue
            }
            val service = services[id] ?: continue
            val serviceName = service.name?.takeIf { it.isNotBlank() } ?: continue
            val commands = networksetupEnableCommands(serviceName, update)
            for (command in commands) {
                val _ = runner.run(command)
                if (tracked.add(id)) {
                    appliedServices = tracked.toSet()
                }
            }
            if (commands.isEmpty() && tracked.add(id)) {
                appliedServices = tracked.toSet()
            }
        }
        applyPending = false
    }

    private fun applyDisableViaNetworkSetup(
        services: Map<String, MacOsProxyService>,
        updates: Map<String, SystemProxyServiceUpdate>,
    ) {
        val tracked = appliedServices.toMutableSet()
        var firstError: Exception? = null
        for (id in appliedServices.toList()) {
            val update = updates[id]
            if (update == null) {
                tracked.remove(id)
                continue
            }
            val service = services[id]
            val serviceName = service?.name
            if (service == null || !service.inCurrentSet || serviceName.isNullOrBlank()) {
                tracked.remove(id)
                continue
            }
            val error = runDisableCommandsBestEffort(serviceName, update)
            if (error == null) {
                tracked.remove(id)
            } else if (firstError == null) {
                firstError = error
            }
        }
        appliedServices = tracked.toSet()
        if (firstError != null) {
            throw firstError
        }
        applyPending = false
    }

    private fun runDisableCommandsBestEffort(serviceName: String, update: SystemProxyServiceUpdate): Exception? {
        var firstError: Exception? = null
        for (command in networksetupDisableCommands(serviceName, update)) {
            try {
                val _ = runner.run(command)
            } catch (e: Exception) {
                if (firstError == null) {
                    firstError = e
                }
            }
        }
        return firstError
    }

    private fun computeEnableUpdate(
        serviceId: String,
        service: MacOsProxyService,
        host: String,
        port: Int,
    ): SystemProxyServiceUpdate? {
        val target = SystemProxyEndpoint(enabled = true, host = host, port = port)
        val http = target.takeIf { service.http != it }
        val https = target.takeIf { service.https != it }
        val socks = target.takeIf { service.socks != it }
        if (http == null && https == null && socks == null) return null
        return SystemProxyServiceUpdate(
            service_id = serviceId,
            http = http,
            https = https,
            socks = socks,
        )
    }

    private fun computeDisableUpdate(
        serviceId: String,
        service: MacOsProxyService,
    ): SystemProxyServiceUpdate? {
        val disabled = SystemProxyEndpoint(enabled = false)
        val http = disabled.takeIf { service.http.enabled }
        val https = disabled.takeIf { service.https.enabled }
        val socks = disabled.takeIf { service.socks.enabled }
        if (http == null && https == null && socks == null) return null
        return SystemProxyServiceUpdate(
            service_id = serviceId,
            http = http,
            https = https,
            socks = socks,
        )
    }
}

internal fun networksetupEnableCommands(
    serviceName: String,
    update: SystemProxyServiceUpdate,
): List<List<String>> {
    return buildList {
        update.http?.takeIf { it.enabled }?.let {
            add(listOf(NETWORKSETUP, "-setwebproxy", serviceName, it.host, it.port.toString()))
        }
        update.https?.takeIf { it.enabled }?.let {
            add(listOf(NETWORKSETUP, "-setsecurewebproxy", serviceName, it.host, it.port.toString()))
        }
        update.socks?.takeIf { it.enabled }?.let {
            add(listOf(NETWORKSETUP, "-setsocksfirewallproxy", serviceName, it.host, it.port.toString()))
        }
    }
}

internal fun networksetupDisableCommands(
    serviceName: String,
    update: SystemProxyServiceUpdate,
): List<List<String>> {
    return buildList {
        if (update.http?.enabled == false) {
            add(listOf(NETWORKSETUP, "-setwebproxystate", serviceName, "off"))
        }
        if (update.https?.enabled == false) {
            add(listOf(NETWORKSETUP, "-setsecurewebproxystate", serviceName, "off"))
        }
        if (update.socks?.enabled == false) {
            add(listOf(NETWORKSETUP, "-setsocksfirewallproxystate", serviceName, "off"))
        }
    }
}

/** Returns BSD names of up, non-loopback network interfaces holding at least one routable address. */
internal fun detectActiveNetworkDevices(): Set<String> {
    val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return emptySet()
    val result = LinkedHashSet<String>()
    while (interfaces.hasMoreElements()) {
        val networkInterface = interfaces.nextElement()
        val name = networkInterface.name ?: continue
        val active = runCatching {
            networkInterface.isUp
                && !networkInterface.isLoopback
                && hasRoutableAddress(networkInterface.interfaceAddresses.mapNotNull { it.address })
        }.getOrDefault(false)
        if (active) {
            result += name
        }
    }
    return result
}

internal fun hasRoutableAddress(addresses: Iterable<InetAddress>): Boolean {
    return addresses.any {
        !it.isLoopbackAddress
            && !it.isLinkLocalAddress
            && !it.isAnyLocalAddress
            && !it.isMulticastAddress
    }
}
