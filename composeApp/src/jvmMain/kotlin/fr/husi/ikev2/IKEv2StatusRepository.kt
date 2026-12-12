package fr.husi.ikev2

import fr.husi.core.remote.CoreTarget
import fr.husi.vpn.IKEv2EndpointState
import fr.husi.vpn.toState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class IKEv2StatusRepository(
    targets: StateFlow<CoreTarget?>,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private companion object {
        const val SUBSCRIPTION_STOP_TIMEOUT_MILLIS = 5_000L
    }

    val endpoints: StateFlow<List<IKEv2EndpointState>> = targets
        .flatMapLatest { target ->
            target?.client?.subscribeIKEv2Status()?.map { update ->
                update.endpoints.map {
                    it.toState()
                }
            }?.catch { cause ->
                if (cause is CancellationException) {
                    throw cause
                }
                emit(emptyList())
            } ?: flowOf(emptyList())
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_STOP_TIMEOUT_MILLIS),
            initialValue = emptyList(),
        )
}
