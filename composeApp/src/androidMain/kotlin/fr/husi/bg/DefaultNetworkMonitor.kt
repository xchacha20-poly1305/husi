package fr.husi.bg

import android.annotation.SuppressLint
import android.net.Network
import android.net.NetworkCapabilities
import fr.husi.libcore.InterfaceUpdateListenerRef
import fr.husi.repository.resolveAndroidRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.NetworkInterface
import kotlin.time.Duration.Companion.milliseconds

@SuppressLint("MissingPermission")
object DefaultNetworkMonitor {
    @Volatile
    var defaultNetwork: Network? = null

    private val listenerLock = Any()

    @Volatile
    private var listener: CloseableLease<InterfaceUpdateListenerRef>? = null
    private val access = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var retryJob: Job? = null
    private var refCount = 0

    suspend fun start() {
        access.withLock {
            if (refCount++ > 0) return
            val connectivity = resolveAndroidRepository().connectivity
            defaultNetwork = connectivity.activeNetwork?.takeIf { network ->
                val capabilities = connectivity.getNetworkCapabilities(network) ?: return@takeIf false
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
            AndroidDefaultNetworkListener.start(this) {
                defaultNetwork = it
                checkDefaultInterfaceUpdate(it)
            }
        }
    }

    suspend fun stop() {
        access.withLock {
            if (refCount == 0) return
            if (--refCount > 0) return
            synchronized(listenerLock) {
                retryJob?.cancel()
                retryJob = null
            }
            AndroidDefaultNetworkListener.stop(this)
        }
    }

    suspend fun <T> withDefaultNetwork(block: suspend (Network) -> T): T {
        start()
        try {
            return block(require())
        } finally {
            stop()
        }
    }

    suspend fun require(): Network {
        val network = defaultNetwork
        if (network != null) {
            return network
        }
        return AndroidDefaultNetworkListener.get()
    }

    fun setListener(listener: InterfaceUpdateListenerRef?) {
        val previous: CloseableLease<InterfaceUpdateListenerRef>?
        val current: CloseableLease<InterfaceUpdateListenerRef>?
        synchronized(listenerLock) {
            previous = this.listener
            if (previous != null && previous.value === listener) {
                return
            }
            current = listener?.let(::CloseableLease)
            this.listener = current
            retryJob?.cancel()
            retryJob = null
        }
        previous?.close()
        if (current == null) return
        val network = defaultNetwork
        if (tryUpdateDefaultInterface(current, network)) return
        synchronized(listenerLock) {
            if (this.listener !== current) return
            retryJob = scope.launch {
                retryDefaultInterfaceUpdate(current, network)
            }
        }
    }

    fun clearListener(listener: InterfaceUpdateListenerRef?) {
        val previous: CloseableLease<InterfaceUpdateListenerRef>?
        synchronized(listenerLock) {
            previous = this.listener
            this.listener = null
            retryJob?.cancel()
            retryJob = null
        }
        previous?.close()
        if (listener != null && listener !== previous?.value) {
            listener.close()
        }
    }

    private suspend fun checkDefaultInterfaceUpdate(newNetwork: Network?) {
        val lease = synchronized(listenerLock) {
            retryJob?.cancel()
            retryJob = null
            listener
        } ?: return
        if (tryUpdateDefaultInterface(lease, newNetwork)) return
        retryDefaultInterfaceUpdate(lease, newNetwork)
    }

    private suspend fun retryDefaultInterfaceUpdate(
        lease: CloseableLease<InterfaceUpdateListenerRef>,
        newNetwork: Network?,
    ) {
        for (attempt in 1 until 10) {
            delay(100.milliseconds)
            if (lease.isClosed || this.listener !== lease || defaultNetwork != newNetwork) return
            if (tryUpdateDefaultInterface(lease, newNetwork)) return
        }
    }

    private fun tryUpdateDefaultInterface(
        lease: CloseableLease<InterfaceUpdateListenerRef>,
        newNetwork: Network?,
    ): Boolean {
        if (lease.isClosed) return true
        if (newNetwork == null) {
            val _ = lease.use {
                val _ = runCatching {
                    it.updateDefaultInterface("", -1)
                }
            }
            return true
        }
        val repo = resolveAndroidRepository()
        val linkProperties = repo.connectivity.getLinkProperties(newNetwork) ?: return false
        val interfaceName = linkProperties.interfaceName ?: return false
        val interfaceIndex = try {
            NetworkInterface.getByName(interfaceName).index
        } catch (_: Exception) {
            return false
        }
        val _ = lease.use {
            val _ = runCatching {
                it.updateDefaultInterface(interfaceName, interfaceIndex)
            }
        }
        return true
    }
}

internal class CloseableLease<T : AutoCloseable>(val value: T) {
    private var active = 1

    @Volatile
    var isClosed = false
        private set

    fun <R> use(block: (T) -> R): R? {
        synchronized(this) {
            if (isClosed) return null
            active++
        }
        return try {
            block(value)
        } finally {
            val shouldClose = synchronized(this) {
                --active == 0
            }
            if (shouldClose) {
                value.close()
            }
        }
    }

    fun close() {
        val shouldClose = synchronized(this) {
            if (isClosed) return
            isClosed = true
            --active == 0
        }
        if (shouldClose) {
            value.close()
        }
    }
}
