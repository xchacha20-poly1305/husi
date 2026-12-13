package fr.husi.bg.proto

import fr.husi.Key
import fr.husi.bg.BaseService
import fr.husi.bg.ServiceEventPublisher
import fr.husi.core.CoreClient
import fr.husi.database.DataStore
import fr.husi.database.ProxyEntity
import fr.husi.fmt.ConfigBuildResult
import fr.husi.ktx.Logs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

class ProxyInstance(profile: ProxyEntity, var service: BaseService.Interface? = null) :
    BoxInstance(profile) {

    var displayProfileName = profile.displayNameForService()

    var trafficLooper: TrafficLooper? = null

    /** Owns the traffic looper, cancelled in [close] so nothing outlives this instance. */
    private val looperScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    override suspend fun buildConfig(): ConfigBuildResult = super.buildConfig().also {
        Logs.d(it.configJson)
        if (DataStore.advancedFeature(Key.ADVANCED_DEBUG) != null) {
            Logs.d("trafficProfiles: " + it.metadata.trafficProfiles.toString())
        }
    }

    override suspend fun init() {
        super.init()
        pluginConfigs.forEach { [_, plugin] ->
            (val content) = plugin
            Logs.d(content)
        }
    }

    override suspend fun launch() {
        super.launch() // start box
        looperScope.launch {
            val data = service?.data ?: return@launch
            trafficLooper = TrafficLooper(
                coreClient = GlobalContext.get().get<CoreClient>(),
                metadata = metadata,
                scope = looperScope,
                onSpeedUpdate = { stats ->
                    ServiceEventPublisher.publishSpeed(stats)
                    data.notification.apply {
                        if (canPostSpeed()) onSpeed(stats)
                    }
                },
            )
            trafficLooper?.start()
        }
    }

    suspend fun shutdown() {
        super.close()
        try {
            trafficLooper?.stop()
        } finally {
            trafficLooper = null
            looperScope.cancel()
        }
    }

    override fun close() {
        super.close()
        trafficLooper = null
        looperScope.cancel()
    }
}
