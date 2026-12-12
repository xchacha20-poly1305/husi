package fr.husi.bg

import android.content.pm.PackageManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Build.VERSION.SDK_INT
import android.os.Process
import android.provider.Settings
import android.system.OsConstants
import fr.husi.ktx.Logs
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.defaultOr
import fr.husi.ktx.toPrefix
import fr.husi.libcore.ConnectionOwner
import fr.husi.libcore.InterfaceTypeCellular
import fr.husi.libcore.InterfaceTypeEthernet
import fr.husi.libcore.InterfaceTypeOther
import fr.husi.libcore.InterfaceTypeWIFI
import fr.husi.libcore.InterfaceUpdateListenerRef
import fr.husi.libcore.LocalDNSTransport
import fr.husi.libcore.PlatformInterface
import fr.husi.libcore.WIFIState
import fr.husi.libcore.findConnectionOwnerUid
import fr.husi.repository.resolveAndroidRepository
import fr.husi.utils.PackageCache
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.*
import fr.husi.libcore.NetworkInterface as LibcoreNetworkInterface

class AndroidPlatformInterface : PlatformInterface {

    //  libbox interface

    override fun autoDetectInterfaceControl(fd: Int): Boolean {
        return ServiceRegistry.vpnService?.protect(fd) == true
    }

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListenerRef?) {
        DefaultNetworkMonitor.setListener(listener)
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListenerRef?) {
        DefaultNetworkMonitor.setListener(null)
        listener?.close()
    }

    override fun openTun(): Int {
        if (ServiceRegistry.vpnService == null) throw NullPointerException("no vpnService")
        return ServiceRegistry.vpnService!!.startVpn()
    }

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int,
    ): ConnectionOwner {
        try {
            val uid = if (SDK_INT >= Build.VERSION_CODES.Q) {
                resolveAndroidRepository().connectivity.getConnectionOwnerUid(
                    ipProtocol,
                    InetSocketAddress(sourceAddress, sourcePort),
                    InetSocketAddress(destinationAddress, destinationPort),
                )
            } else {
                findConnectionOwnerUid(
                    ipProtocol,
                    sourceAddress,
                    sourcePort,
                    destinationAddress,
                    destinationPort,
                )
            }
            if (uid == Process.INVALID_UID) error("android: connection owner not found")
            PackageCache.awaitLoadSync()
            val packages = PackageCache.uidMap[uid]
            return ConnectionOwner(uid, packages?.toList().orEmpty())
        } catch (e: Exception) {
            Logs.e(e)
            throw e
        }
    }

    override fun readWIFIState(): WIFIState {
        if (!resolveAndroidRepository().packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)) {
            return WIFIState("", "")
        }
        // TODO API 34
        @Suppress("DEPRECATION")
        val wifiInfo = resolveAndroidRepository().wifi.connectionInfo
            ?: return WIFIState("", "")
        var ssid = wifiInfo.ssid
        if (ssid == "<unknown ssid>") return WIFIState("", "")
        if (ssid.startsWith("\"") && ssid.endsWith("\"")) {
            ssid = ssid.substring(1, ssid.length - 1)
        }
        return WIFIState(ssid, wifiInfo.bssid.orEmpty())
    }

    override fun getInterfaces(): List<LibcoreNetworkInterface> {
        @Suppress("DEPRECATION") val networks = resolveAndroidRepository().connectivity.allNetworks
        val networkInterfaces = NetworkInterface.getNetworkInterfaces().toList()
        val interfaces = mutableListOf<LibcoreNetworkInterface>()
        for (network in networks) {
            val linkProperties = resolveAndroidRepository().connectivity.getLinkProperties(network) ?: continue
            val networkCapabilities =
                resolveAndroidRepository().connectivity.getNetworkCapabilities(network) ?: continue
            val interfaceName = linkProperties.interfaceName ?: continue
            val networkInterface = networkInterfaces.find { it.name == interfaceName } ?: continue
            val dnsServer = linkProperties.dnsServers.mapNotNull { it.hostAddress }
            // LinkProperties joins the search domains with spaces.
            val dnsSearchDomain = linkProperties.domains.orEmpty()
                .split(' ')
                .filter { it.isNotEmpty() }
            val type = when {
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> InterfaceTypeWIFI
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> InterfaceTypeCellular
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> InterfaceTypeEthernet
                else -> InterfaceTypeOther
            }
            val mtu = runCatching {
                networkInterface.mtu
            }.onFailure { e ->
                Logs.e("failed to get mtu for interface $interfaceName", e)
            }.getOrDefault(0)
            val addresses = networkInterface.interfaceAddresses.map {
                it.toPrefix()
            }
            var dumpFlags = 0
            if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                dumpFlags = OsConstants.IFF_UP or OsConstants.IFF_RUNNING
            }
            if (networkInterface.isLoopback) {
                dumpFlags = dumpFlags or OsConstants.IFF_LOOPBACK
            }
            if (networkInterface.isPointToPoint) {
                dumpFlags = dumpFlags or OsConstants.IFF_POINTOPOINT
            }
            if (networkInterface.supportsMulticast()) {
                dumpFlags = dumpFlags or OsConstants.IFF_MULTICAST
            }
            interfaces.add(
                LibcoreNetworkInterface(
                    index = networkInterface.index,
                    mtu = mtu,
                    name = interfaceName,
                    addresses = addresses,
                    flags = dumpFlags,
                    type = type,
                    dnsServer = dnsServer,
                    dnsSearchDomain = dnsSearchDomain,
                    metered = !networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                ),
            )
        }
        return interfaces
    }

    override fun localDNSTransport(): LocalDNSTransport = LocalResolver

    override fun tailscaleHostname(): String {
        return defaultOr(
            "",
            {
                if (SDK_INT >= Build.VERSION_CODES.N_MR1) {
                    Settings.Global.getString(
                        resolveAndroidRepository().context.contentResolver,
                        Settings.Global.DEVICE_NAME,
                    ).blankAsNull()
                } else {
                    null
                }
            },
            {
                val manu = Build.MANUFACTURER
                var model = Build.MODEL
                // Strip manufacturer from model.
                val index = model.lowercase(Locale.getDefault()).indexOf(manu.lowercase(Locale.getDefault()))
                if (index != -1) {
                    model = model.substring(index + manu.length).trim()
                }
                "$manu $model"
            },
        )
    }
}
