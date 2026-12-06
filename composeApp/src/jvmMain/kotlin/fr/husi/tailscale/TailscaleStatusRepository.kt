package fr.husi.tailscale

import fr.husi.core.remote.CoreTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class TailscaleSnapshot(
    val target: CoreTarget? = null,
    val endpoints: List<TailscaleEndpointState> = emptyList(),
    val supportsReauthenticate: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TailscaleStatusRepository(
    targets: StateFlow<CoreTarget?>,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private companion object {
        const val SUBSCRIPTION_STOP_TIMEOUT_MILLIS = 5_000L
    }

    val snapshot: StateFlow<TailscaleSnapshot> = targets
        .flatMapLatest { target ->
            if (target == null) {
                flowOf(TailscaleSnapshot())
            } else {
                flow {
                    val supportsReauthenticate = try {
                        target.client.getDaemonVersion().apiVersion >= TAILSCALE_MIN_API_VERSION_REAUTHENTICATE
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                    emitAll(
                        target.client.subscribeTailscaleStatus().map { update ->
                            TailscaleSnapshot(
                                target = target,
                                endpoints = update.toEndpointStates(),
                                supportsReauthenticate = supportsReauthenticate,
                            )
                        },
                    )
                }
            }
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_STOP_TIMEOUT_MILLIS),
            initialValue = TailscaleSnapshot(),
        )
}
