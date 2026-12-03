@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.bg

import dev.nucleusframework.notification.common.NotificationManager
import dev.nucleusframework.notification.common.NotificationResult
import dev.nucleusframework.notification.common.notification
import dev.nucleusframework.notification.windows.ToastDuration
import fr.husi.ktx.Logs
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

internal const val LINUX_CATEGORY_NETWORK = "network"
internal const val LINUX_CATEGORY_TRANSFER_COMPLETE = "transfer.complete"
internal const val MAC_RELEVANCE_ACTION_REQUIRED = 0.8
internal const val MAC_RELEVANCE_INFO = 0.5
private const val LINUX_EXPIRE_NEVER = 0

internal fun interface DesktopNotificationHandle {
    fun dismiss()
}

internal data class DesktopNotificationOptions(
    val linuxCategory: String? = null,
    val linuxNeverExpire: Boolean = false,
    val macSubtitle: String? = null,
    val macRelevanceScore: Double? = null,
    val windowsLongDuration: Boolean = false,
)

internal fun interface DesktopNotificationSender {
    fun show(
        title: String,
        message: String,
        options: DesktopNotificationOptions,
        onActivated: () -> Unit,
    ): DesktopNotificationHandle?
}

internal object DesktopNotificationCenter : DesktopNotificationSender {

    val activations: SharedFlow<Unit>
        field = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    override fun show(
        title: String,
        message: String,
        options: DesktopNotificationOptions,
        onActivated: () -> Unit,
    ): DesktopNotificationHandle? {
        return runCatching {
            val built = notification(
                title = title,
                message = message,
                onActivated = {
                    activations.tryEmit(Unit)
                    onActivated()
                },
            ) {
                linux {
                    options.linuxCategory?.let {
                        category = it
                    }
                    options.linuxNeverExpire.onTrue {
                        expireTimeout = LINUX_EXPIRE_NEVER
                    }
                }
                macos {
                    options.macSubtitle?.let {
                        subtitle = it
                    }
                    options.macRelevanceScore?.let {
                        relevanceScore = it
                    }
                }
                windows {
                    options.windowsLongDuration.onTrue {
                        duration = ToastDuration.LONG
                    }
                }
            }
            when (val result = built.send()) {
                is NotificationResult.Success -> {
                    val handle = result.handle
                    DesktopNotificationHandle {
                        runCatching {
                            handle.dismiss()
                        }.onFailure {
                            Logs.w("dismiss desktop notification", it)
                        }
                    }
                }

                is NotificationResult.Failure -> {
                    Logs.w("show desktop notification: ${result.reason}")
                    null
                }
            }
        }.onFailure {
            Logs.w("show desktop notification", it)
        }.getOrNull()
    }

    /** Eagerly sets up the OS notification backend (Start Menu shortcut/AUMID on Windows). */
    fun initialize() {
        runCatching {
            NotificationManager.initialize()
        }.onFailure {
            Logs.w("initialize desktop notification center", it)
        }
    }
}
