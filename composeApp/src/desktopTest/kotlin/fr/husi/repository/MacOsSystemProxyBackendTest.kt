package fr.husi.repository

import com.squareup.wire.GrpcStatus
import fr.husi.core.CoreRpcException
import fr.husi.proto.v1.SetSystemProxyRequest
import fr.husi.proto.v1.SystemProxyEndpoint
import fr.husi.test.FakeCoreClient
import kotlinx.coroutines.test.runTest
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MacOsSystemProxyBackendTest {

    @Test
    fun `daemon path batches cleanup and all three new proxy settings`() = runTest {
        var activeDevices = setOf("en0", "utun3")
        val reader = FakeProxyReader()
        val client = RecordingDaemonClient(reader)
        val commands = mutableListOf<List<String>>()
        val backend = MacOsSystemProxyBackend(
            reader = reader,
            daemonClient = { client },
            runner = { commands += it; "" },
            activeDevicesProvider = { activeDevices },
        )

        backend.enable("127.0.0.1", 2080)
        assertTrue(commands.isEmpty())
        assertEquals(listOf("wifi"), client.setSystemProxyRequests.single().services.map { it.service_id })
        assertEquals(enabledEndpoint, reader.services.getValue("wifi").http)
        assertEquals(enabledEndpoint, reader.services.getValue("wifi").https)
        assertEquals(enabledEndpoint, reader.services.getValue("wifi").socks)

        activeDevices = setOf("en5")
        reader.services["wifi"] = reader.services.getValue("wifi").copy(inCurrentSet = false)
        backend.enable("127.0.0.1", 2080)
        val switchServices = client.setSystemProxyRequests.last().services.associateBy { it.service_id }
        assertEquals(setOf("wifi", "ethernet"), switchServices.keys)
        val wifiDisable = switchServices.getValue("wifi")
        assertEquals(disabledEndpoint, wifiDisable.http)
        assertEquals(disabledEndpoint, wifiDisable.https)
        assertEquals(disabledEndpoint, wifiDisable.socks)
        assertEquals(enabledEndpoint, reader.services.getValue("ethernet").http)
        assertEquals(enabledEndpoint, reader.services.getValue("ethernet").https)
        assertEquals(enabledEndpoint, reader.services.getValue("ethernet").socks)

        backend.disable()
        val disableServices = client.setSystemProxyRequests.last().services.associateBy { it.service_id }
        assertEquals(setOf("ethernet"), disableServices.keys)
        val ethernetDisable = disableServices.getValue("ethernet")
        assertEquals(disabledEndpoint, ethernetDisable.http)
        assertEquals(disabledEndpoint, ethernetDisable.https)
        assertEquals(disabledEndpoint, ethernetDisable.socks)
        assertFalse(backend.needsCleanup)
    }

    @Test
    fun `unmatched interface falls back to enabled proxy capable services in the current location`() = runTest {
        val reader = FakeProxyReader()
        val client = RecordingDaemonClient(reader)
        val backend = MacOsSystemProxyBackend(
            reader = reader,
            daemonClient = { client },
            runner = { error("networksetup should not run") },
            activeDevicesProvider = { setOf("utun3") },
        )

        backend.enable("127.0.0.1", 2080)

        assertEquals(
            setOf("wifi", "ethernet"),
            client.setSystemProxyRequests.single().services.map { it.service_id }.toSet(),
        )
    }

    @Test
    fun `daemon failure leaves service tracked and retries with apply_pending`() = runTest {
        val reader = FakeProxyReader()
        val client = RecordingDaemonClient(reader).apply {
            setSystemProxyThrowable = CoreRpcException(GrpcStatus.INTERNAL, "apply failed")
        }
        val backend = MacOsSystemProxyBackend(
            reader = reader,
            daemonClient = { client },
            runner = { error("networksetup should not run on INTERNAL error") },
            activeDevicesProvider = { setOf("en0") },
        )

        assertFailsWith<CoreRpcException> { backend.enable("127.0.0.1", 2080) }
        assertTrue(backend.needsCleanup)

        client.setSystemProxyThrowable = null
        backend.disable()
        assertFalse(backend.needsCleanup)
        assertTrue(client.setSystemProxyRequests.last().apply_pending)
    }

    @Test
    fun `daemon UNIMPLEMENTED falls back to networksetup for changed protocols only`() = runTest {
        val reader = FakeProxyReader()
        reader.services["wifi"] = reader.services.getValue("wifi").copy(
            http = enabledEndpoint,
        )
        val client = FakeCoreClient().apply {
            setSystemProxyThrowable = CoreRpcException(GrpcStatus.UNIMPLEMENTED, "unimplemented")
        }
        val commands = mutableListOf<List<String>>()
        val backend = MacOsSystemProxyBackend(
            reader = reader,
            daemonClient = { client },
            runner = { command ->
                commands += command
                ""
            },
            activeDevicesProvider = { setOf("en0") },
        )

        backend.enable("127.0.0.1", 2080)

        assertEquals(
            listOf(
                listOf("networksetup", "-setsecurewebproxy", "Wi-Fi", "127.0.0.1", "2080"),
                listOf("networksetup", "-setsocksfirewallproxy", "Wi-Fi", "127.0.0.1", "2080"),
            ),
            commands,
        )
    }

    @Test
    fun `session mode uses networksetup and skips redundant writes`() = runTest {
        val reader = FakeProxyReader()
        val commands = mutableListOf<List<String>>()
        val backend = MacOsSystemProxyBackend(
            reader = reader,
            daemonClient = { null },
            runner = { command ->
                commands += command
                applyNetworksetupToReader(reader, command)
                ""
            },
            activeDevicesProvider = { setOf("en0") },
        )

        backend.enable("127.0.0.1", 2080)
        assertEquals(
            listOf(
                listOf("networksetup", "-setwebproxy", "Wi-Fi", "127.0.0.1", "2080"),
                listOf("networksetup", "-setsecurewebproxy", "Wi-Fi", "127.0.0.1", "2080"),
                listOf("networksetup", "-setsocksfirewallproxy", "Wi-Fi", "127.0.0.1", "2080"),
            ),
            commands,
        )

        commands.clear()
        backend.enable("127.0.0.1", 2080)
        assertTrue(commands.isEmpty())

        backend.disable()
        assertEquals(
            listOf(
                listOf("networksetup", "-setwebproxystate", "Wi-Fi", "off"),
                listOf("networksetup", "-setsecurewebproxystate", "Wi-Fi", "off"),
                listOf("networksetup", "-setsocksfirewallproxystate", "Wi-Fi", "off"),
            ),
            commands,
        )
        assertFalse(backend.needsCleanup)
    }

    @Test
    fun `disable falls back to networksetup when daemon becomes unavailable`() = runTest {
        val reader = FakeProxyReader()
        val client = RecordingDaemonClient(reader)
        val commands = mutableListOf<List<String>>()
        val backend = MacOsSystemProxyBackend(
            reader = reader,
            daemonClient = { client },
            runner = { command ->
                commands += command
                applyNetworksetupToReader(reader, command)
                ""
            },
            activeDevicesProvider = { setOf("en0") },
        )

        backend.enable("127.0.0.1", 2080)
        assertTrue(commands.isEmpty())

        client.setSystemProxyThrowable = CoreRpcException(GrpcStatus.UNAVAILABLE, "daemon down")
        backend.disable()
        assertEquals(3, commands.size)
        assertFalse(backend.needsCleanup)
    }

    @Test
    fun `hasRoutableAddress rejects unusable addresses and accepts usable IPv4 and IPv6`() {
        val nonRoutable = listOf("127.0.0.1", "169.254.1.2", "fe80::1", "::", "224.0.0.1")
            .map(InetAddress::getByName)
        assertFalse(hasRoutableAddress(nonRoutable))
        assertTrue(hasRoutableAddress(listOf(InetAddress.getByName("192.168.1.10"))))
        assertTrue(hasRoutableAddress(listOf(InetAddress.getByName("2001:db8::1"))))
    }

    private class FakeProxyReader : MacOsProxyReader {
        val services = mutableMapOf(
            "wifi" to MacOsProxyService("Wi-Fi", "en0", enabled = true, inCurrentSet = true),
            "ethernet" to MacOsProxyService("Ethernet", "en5", enabled = true, inCurrentSet = true),
            "disabled" to MacOsProxyService("Disabled", "en7", enabled = false, inCurrentSet = true),
            "otherLocation" to MacOsProxyService("Other", "en8", enabled = true, inCurrentSet = false),
        )

        override fun readServices(trackedServices: Set<String>): Map<String, MacOsProxyService> {
            return services.filter { [id, service] -> service.inCurrentSet || id in trackedServices }
        }
    }

    private class RecordingDaemonClient(
        private val reader: FakeProxyReader,
    ) : FakeCoreClient() {
        override suspend fun setSystemProxy(request: SetSystemProxyRequest) {
            super.setSystemProxy(request)
            for (update in request.services) {
                val service = reader.services.getValue(update.service_id)
                reader.services[update.service_id] = service.copy(
                    http = applyEndpoint(service.http, update.http),
                    https = applyEndpoint(service.https, update.https),
                    socks = applyEndpoint(service.socks, update.socks),
                )
            }
        }

        private fun applyEndpoint(
            current: SystemProxyEndpoint,
            update: SystemProxyEndpoint?,
        ): SystemProxyEndpoint {
            if (update == null) return current
            return if (update.enabled) {
                update
            } else {
                current.copy(enabled = false)
            }
        }
    }

    private fun applyNetworksetupToReader(reader: FakeProxyReader, command: List<String>) {
        val flag = command[1]
        val serviceName = command[2]
        val entry = reader.services.entries.first { it.value.name == serviceName }
        val service = entry.value
        reader.services[entry.key] = when (flag) {
            "-setwebproxy" -> service.copy(
                http = SystemProxyEndpoint(enabled = true, host = command[3], port = command[4].toInt()),
            )

            "-setsecurewebproxy" -> service.copy(
                https = SystemProxyEndpoint(enabled = true, host = command[3], port = command[4].toInt()),
            )

            "-setsocksfirewallproxy" -> service.copy(
                socks = SystemProxyEndpoint(enabled = true, host = command[3], port = command[4].toInt()),
            )

            "-setwebproxystate" -> service.copy(http = service.http.copy(enabled = command[3] == "on"))
            "-setsecurewebproxystate" -> service.copy(https = service.https.copy(enabled = command[3] == "on"))
            "-setsocksfirewallproxystate" -> service.copy(socks = service.socks.copy(enabled = command[3] == "on"))
            else -> service
        }
    }

    private companion object {
        val enabledEndpoint = SystemProxyEndpoint(enabled = true, host = "127.0.0.1", port = 2080)
        val disabledEndpoint = SystemProxyEndpoint(enabled = false)
    }
}
