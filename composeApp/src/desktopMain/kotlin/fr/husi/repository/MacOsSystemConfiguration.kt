@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.repository

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import fr.husi.proto.v1.SystemProxyEndpoint
import fr.husi.ktx.Logs
import kotlin.time.TimeSource

@Suppress("FunctionName")
private interface SystemConfigurationLibrary : Library {
    fun SCPreferencesCreate(allocator: Pointer?, name: Pointer, id: Pointer?): Pointer?
    fun SCNetworkSetCopyCurrent(preferences: Pointer): Pointer?
    fun SCNetworkSetCopyServices(set: Pointer): Pointer?
    fun SCNetworkServiceCopy(preferences: Pointer, id: Pointer): Pointer?
    fun SCNetworkServiceGetServiceID(service: Pointer): Pointer
    fun SCNetworkServiceGetName(service: Pointer): Pointer?
    fun SCNetworkServiceGetEnabled(service: Pointer): Byte
    fun SCNetworkServiceGetInterface(service: Pointer): Pointer?
    fun SCNetworkInterfaceGetBSDName(networkInterface: Pointer): Pointer?
    fun SCNetworkServiceCopyProtocol(service: Pointer, type: Pointer): Pointer?
    fun SCNetworkProtocolGetConfiguration(protocol: Pointer): Pointer?
    fun SCError(): Int
    fun SCErrorString(status: Int): String?
}

@Suppress("FunctionName")
private interface CoreFoundationLibrary : Library {
    fun CFRelease(value: Pointer)
    fun CFGetTypeID(value: Pointer): NativeLong
    fun CFStringGetTypeID(): NativeLong
    fun CFNumberGetTypeID(): NativeLong
    fun CFStringCreateWithCString(allocator: Pointer?, value: ByteArray, encoding: Int): Pointer?
    fun CFStringGetLength(value: Pointer): NativeLong
    fun CFStringGetMaximumSizeForEncoding(length: NativeLong, encoding: Int): NativeLong
    fun CFStringGetCString(value: Pointer, buffer: ByteArray, size: NativeLong, encoding: Int): Byte
    fun CFArrayGetCount(array: Pointer): NativeLong
    fun CFArrayGetValueAtIndex(array: Pointer, index: NativeLong): Pointer
    fun CFDictionaryGetValue(dictionary: Pointer, key: Pointer): Pointer?
    fun CFNumberGetValue(number: Pointer, type: NativeLong, value: IntByReference): Byte
}

/**
 * Read-only macOS SystemConfiguration reader.
 *
 * Opening preferences with `SCPreferencesCreate` without authorization or a lock never prompts
 * for administrator credentials and lets [MacOsSystemProxyBackend] compute minimal diffs before
 * applying writes via the root daemon or `networksetup`.
 */
internal object MacOsSystemConfiguration : MacOsProxyReader {
    private const val UTF8 = 0x08000100
    private val signedInt32 = NativeLong(3) // kCFNumberSInt32Type
    private val configuration by lazy { Native.load("SystemConfiguration", SystemConfigurationLibrary::class.java) }
    private val cf by lazy { Native.load("CoreFoundation", CoreFoundationLibrary::class.java) }

    override fun readServices(trackedServices: Set<String>): Map<String, MacOsProxyService> {
        val started = TimeSource.Monotonic.markNow()
        val references = mutableListOf<Pointer>()
        fun own(value: Pointer): Pointer = value.also(references::add)
        fun string(value: String): Pointer = own(checkNotNull(cfString(value)))

        try {
            val preferences = own(
                requireReference(
                    configuration.SCPreferencesCreate(null, string("Husi"), null),
                    "open network preferences",
                ),
            )
            val set = own(
                requireReference(
                    configuration.SCNetworkSetCopyCurrent(preferences),
                    "get current network location",
                ),
            )
            val services = own(
                requireReference(
                    configuration.SCNetworkSetCopyServices(set),
                    "list network services",
                ),
            )
            val proxyType = string("Proxies")
            val httpKeys = ProtocolKeys(string("HTTPEnable"), string("HTTPProxy"), string("HTTPPort"))
            val httpsKeys = ProtocolKeys(string("HTTPSEnable"), string("HTTPSProxy"), string("HTTPSPort"))
            val socksKeys = ProtocolKeys(string("SOCKSEnable"), string("SOCKSProxy"), string("SOCKSPort"))
            return buildMap {
                fun addService(id: String, service: Pointer, inCurrentSet: Boolean) {
                    val protocol = configuration.SCNetworkServiceCopyProtocol(service, proxyType) ?: return
                    val _ = own(protocol)
                    val name = configuration.SCNetworkServiceGetName(service)?.let(::readString)
                    val device = configuration.SCNetworkServiceGetInterface(service)
                        ?.let(configuration::SCNetworkInterfaceGetBSDName)
                        ?.let(::readString)
                    val dictionary = configuration.SCNetworkProtocolGetConfiguration(protocol)
                    put(
                        id,
                        MacOsProxyService(
                            name = name,
                            device = device,
                            enabled = configuration.SCNetworkServiceGetEnabled(service) != 0.toByte(),
                            inCurrentSet = inCurrentSet,
                            http = readEndpoint(dictionary, httpKeys),
                            https = readEndpoint(dictionary, httpsKeys),
                            socks = readEndpoint(dictionary, socksKeys),
                        ),
                    )
                }

                val locationServices = mutableSetOf<String>()
                for (index in 0L until cf.CFArrayGetCount(services).toLong()) {
                    val service = cf.CFArrayGetValueAtIndex(services, NativeLong(index))
                    val id = readString(configuration.SCNetworkServiceGetServiceID(service))
                    locationServices += id
                    addService(id, service, inCurrentSet = true)
                }
                // A location change can move a previously configured service out of the active set.
                for (id in trackedServices - locationServices) {
                    val service = configuration.SCNetworkServiceCopy(preferences, string(id)) ?: continue
                    addService(id, own(service), inCurrentSet = false)
                }
            }
        } finally {
            for (value in references.asReversed()) {
                cf.CFRelease(value)
            }
            Logs.d("macOS system proxy read: ${started.elapsedNow().inWholeMilliseconds}ms")
        }
    }

    private data class ProtocolKeys(
        val enable: Pointer,
        val host: Pointer,
        val port: Pointer,
    )

    private fun readEndpoint(dictionary: Pointer?, keys: ProtocolKeys): SystemProxyEndpoint {
        if (dictionary == null) return SystemProxyEndpoint()
        val enableValue = cf.CFDictionaryGetValue(dictionary, keys.enable)
        val enabled = when {
            enableValue == null -> false
            cf.CFGetTypeID(enableValue) == cf.CFNumberGetTypeID() -> readInt(enableValue) != 0
            // Unexpected non-number values still count as enabled so disable() resets them.
            else -> true
        }
        val hostValue = cf.CFDictionaryGetValue(dictionary, keys.host)
        val host = if (hostValue != null && cf.CFGetTypeID(hostValue) == cf.CFStringGetTypeID()) {
            readString(hostValue)
        } else {
            ""
        }
        val portValue = cf.CFDictionaryGetValue(dictionary, keys.port)
        val port = if (portValue != null && cf.CFGetTypeID(portValue) == cf.CFNumberGetTypeID()) {
            readInt(portValue) ?: 0
        } else {
            0
        }
        return SystemProxyEndpoint(enabled = enabled, host = host, port = port)
    }

    private fun cfString(value: String): Pointer? {
        return cf.CFStringCreateWithCString(null, value.encodeToByteArray() + 0.toByte(), UTF8)
    }

    private fun readString(value: Pointer): String {
        val maximum = cf.CFStringGetMaximumSizeForEncoding(cf.CFStringGetLength(value), UTF8).toInt()
        val bytes = ByteArray(maximum + 1)
        check(cf.CFStringGetCString(value, bytes, NativeLong(bytes.size.toLong()), UTF8) != 0.toByte())
        return bytes.decodeToString(endIndex = bytes.indexOf(0))
    }

    private fun readInt(value: Pointer): Int? {
        val result = IntByReference()
        return ifOrNull(cf.CFNumberGetValue(value, signedInt32, result) != 0.toByte()) {
            result.value
        }
    }

    private fun requireReference(result: Pointer?, operation: String): Pointer {
        return result ?: fail(operation)
    }

    private fun fail(operation: String): Nothing {
        val status = configuration.SCError()
        error("Could not $operation ($status): ${configuration.SCErrorString(status).orEmpty()}")
    }
}
