package fr.husi.bg

import fr.husi.core.CoreClient
import fr.husi.ktx.Logs
import fr.husi.platform.PlatformInfo
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.auth_required
import fr.husi.resources.vpn_authentication
import fr.husi.resources.vpn_authentication_protocol
import fr.husi.vpn.VpnAuthPendingNotice
import fr.husi.vpn.firstVpnAuthPending
import fr.husi.vpn.toEndpointStates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

internal class DesktopVpnAuthWatcher(
    private val logLabel: String,
    private val pending: CoreClient.() -> Flow<VpnAuthPendingNotice?>,
    private val notificationSender: DesktopNotificationSender = DesktopNotificationCenter,
    private val isMacOs: Boolean = PlatformInfo.isMacOs,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val resolveCoreClient: () -> CoreClient = { GlobalContext.get().get() },
) {
    private val lock = Any()
    private var scope: CoroutineScope? = null
    private var pendingAuth: VpnAuthPendingNotice? = null
    private var activeNotification: DesktopNotificationHandle? = null

    fun start() {
        val watchScope = synchronized(lock) {
            if (scope != null) return
            CoroutineScope(SupervisorJob() + dispatcher).also {
                scope = it
            }
        }
        val coreClient = resolveCoreClient()
        watchScope.launch {
            try {
                coreClient.pending().collect { pending ->
                    if (pending == pendingAuth) return@collect
                    pendingAuth = pending
                    dismissActiveNotification()
                    if (pending != null) {
                        val repository = resolveRepository()
                        val titleText = if (pending.protocolName.isNotEmpty()) {
                            repository.getString(
                                Res.string.vpn_authentication_protocol,
                                pending.protocolName,
                            )
                        } else {
                            repository.getString(Res.string.vpn_authentication)
                        }
                        val authRequired = repository.getString(Res.string.auth_required)
                        val messageText = if (isMacOs) {
                            authRequired
                        } else {
                            "$authRequired: ${pending.endpointTag}"
                        }
                        val options = DesktopNotificationOptions(
                            linuxCategory = LINUX_CATEGORY_NETWORK,
                            linuxNeverExpire = true,
                            macSubtitle = pending.endpointTag,
                            macRelevanceScore = MAC_RELEVANCE_ACTION_REQUIRED,
                            windowsLongDuration = true,
                        )
                        showNotification(watchScope, titleText, messageText, options)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w(logLabel, e)
            }
        }
    }

    fun stop() {
        val activeScope: CoroutineScope?
        val handle: DesktopNotificationHandle?
        synchronized(lock) {
            activeScope = scope
            scope = null
            pendingAuth = null
            handle = activeNotification
            activeNotification = null
        }
        activeScope?.cancel()
        handle?.dismiss()
    }

    private fun dismissActiveNotification() {
        val handle = synchronized(lock) {
            activeNotification.also {
                activeNotification = null
            }
        }
        handle?.dismiss()
    }

    private fun showNotification(
        watchScope: CoroutineScope,
        titleText: String,
        messageText: String,
        options: DesktopNotificationOptions,
    ) {
        val previousHandle = synchronized(lock) {
            if (scope !== watchScope || !watchScope.isActive) return
            activeNotification.also {
                activeNotification = null
            }
        }
        previousHandle?.dismiss()
        val newHandle = notificationSender.show(
            title = titleText,
            message = messageText,
            options = options,
            onActivated = {},
        ) ?: return
        val staleHandle = synchronized(lock) {
            if (scope !== watchScope || !watchScope.isActive) {
                newHandle
            } else {
                val existing = activeNotification
                activeNotification = newHandle
                existing
            }
        }
        staleHandle?.dismiss()
    }
}

internal object VpnAuthWatcher {
    private val watcher = DesktopVpnAuthWatcher(
        logLabel = "vpn auth watcher",
        pending = {
            subscribeVPNStatus().map { update ->
                firstVpnAuthPending(update.toEndpointStates())
            }
        },
    )

    fun start() = watcher.start()

    fun stop() = watcher.stop()
}
