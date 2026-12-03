package fr.husi.bg

import fr.husi.core.CoreClient
import fr.husi.ktx.Logs
import fr.husi.platform.PlatformInfo
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.taildrop_received_notification
import fr.husi.resources.tailscale
import fr.husi.resources.tailscale_state_needs_login
import fr.husi.resources.tailscale_with_tag
import fr.husi.tailscale.TAILSCALE_STATE_NEEDS_LOGIN
import fr.husi.tailscale.TailscaleNotice
import fr.husi.tailscale.TailscaleNoticeSnapshot
import fr.husi.tailscale.tailscaleNotices
import fr.husi.tailscale.toEndpointStates
import fr.husi.tailscale.toNoticeSnapshots
import fr.husi.ui.NavRoutes
import fr.husi.ui.PendingNavigation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

/**
 * Desktop half of the Tailscale notification watcher.
 * Compares each status update with [tailscaleNotices] and posts through [DesktopNotificationCenter].
 * Activating a notification opens the window and requests the inbox or endpoint route.
 */
internal object TailscaleNotificationWatcher {
    private val watcher = DesktopTailscaleNotificationWatcher()

    fun start() = watcher.start()

    fun stop() = watcher.stop()
}

internal class DesktopTailscaleNotificationWatcher(
    private val notificationSender: DesktopNotificationSender = DesktopNotificationCenter,
    private val isMacOs: Boolean = PlatformInfo.isMacOs,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val resolveCoreClient: () -> CoreClient = { GlobalContext.get().get() },
) {
    private enum class NoticeKind {
        FILES_RECEIVED,
        NEEDS_LOGIN,
    }

    private data class NoticeKey(
        val endpointTag: String,
        val kind: NoticeKind,
    )

    private data class NoticePayload(
        val kind: NoticeKind,
        val message: String,
        val options: DesktopNotificationOptions,
        val route: NavRoutes,
    )

    private val lock = Any()
    private var scope: CoroutineScope? = null
    private val activeNotifications = mutableMapOf<NoticeKey, DesktopNotificationHandle>()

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
                var previous = emptyMap<String, TailscaleNoticeSnapshot>()
                coreClient.subscribeTailscaleStatus().collect { update ->
                    val endpoints = update.toEndpointStates()
                    val notices = tailscaleNotices(previous, endpoints)
                    previous = endpoints.toNoticeSnapshots()
                    for (notice in notices) {
                        show(watchScope, notice)
                    }
                    val needsLoginTags = endpoints
                        .filter { it.backendState == TAILSCALE_STATE_NEEDS_LOGIN }
                        .mapTo(HashSet()) { it.endpointTag }
                    dismissClearedNeedsLogin(needsLoginTags)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w("tailscale notification watcher", e)
            }
        }
    }

    fun stop() {
        val activeScope: CoroutineScope?
        val handlesToDismiss: List<DesktopNotificationHandle>
        synchronized(lock) {
            activeScope = scope
            scope = null
            handlesToDismiss = activeNotifications.values.toList()
            activeNotifications.clear()
        }
        activeScope?.cancel()
        for (handle in handlesToDismiss) {
            handle.dismiss()
        }
    }

    private suspend fun show(watchScope: CoroutineScope, notice: TailscaleNotice) {
        val repository = resolveRepository()
        val title = if (isMacOs) {
            repository.getString(Res.string.tailscale)
        } else {
            repository.getString(Res.string.tailscale_with_tag, notice.endpointTag)
        }
        val payload = when (notice) {
            is TailscaleNotice.FilesReceived -> NoticePayload(
                kind = NoticeKind.FILES_RECEIVED,
                message = repository.getPluralString(
                    Res.plurals.taildrop_received_notification,
                    notice.count,
                    notice.count,
                ),
                options = DesktopNotificationOptions(
                    linuxCategory = LINUX_CATEGORY_TRANSFER_COMPLETE,
                    macSubtitle = notice.endpointTag,
                    macRelevanceScore = MAC_RELEVANCE_INFO,
                ),
                route = NavRoutes.Tailscale.TaildropInbox(notice.endpointTag),
            )

            is TailscaleNotice.NeedsLogin -> NoticePayload(
                kind = NoticeKind.NEEDS_LOGIN,
                message = repository.getString(Res.string.tailscale_state_needs_login),
                options = DesktopNotificationOptions(
                    linuxCategory = LINUX_CATEGORY_NETWORK,
                    macSubtitle = notice.endpointTag,
                    macRelevanceScore = MAC_RELEVANCE_ACTION_REQUIRED,
                    windowsLongDuration = true,
                ),
                route = NavRoutes.Tailscale.Endpoint(notice.endpointTag),
            )
        }

        val key = NoticeKey(notice.endpointTag, payload.kind)
        val previousHandle = synchronized(lock) {
            if (scope !== watchScope || !watchScope.isActive) {
                return
            }
            activeNotifications.remove(key)
        }
        previousHandle?.dismiss()

        val newHandle = notificationSender.show(
            title = title,
            message = payload.message,
            options = payload.options,
            onActivated = {
                PendingNavigation.request(payload.route)
            },
        ) ?: return

        val staleHandle = synchronized(lock) {
            if (scope !== watchScope || !watchScope.isActive) {
                newHandle
            } else {
                activeNotifications.put(key, newHandle)
            }
        }
        staleHandle?.dismiss()
    }

    private fun dismissClearedNeedsLogin(needsLoginTags: Set<String>) {
        val handlesToDismiss = mutableListOf<DesktopNotificationHandle>()
        synchronized(lock) {
            val iterator = activeNotifications.entries.iterator()
            while (iterator.hasNext()) {
                val [key, handle] = iterator.next()
                if (key.kind == NoticeKind.NEEDS_LOGIN && key.endpointTag !in needsLoginTags) {
                    iterator.remove()
                    handlesToDismiss += handle
                }
            }
        }
        for (handle in handlesToDismiss) {
            handle.dismiss()
        }
    }
}
