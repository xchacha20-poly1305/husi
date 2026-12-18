package fr.husi.bg.proto

import fr.husi.bg.AbstractInstance
import fr.husi.bg.PluginConfig
import fr.husi.bg.buildPluginSpecs
import fr.husi.bg.initPlugins
import fr.husi.database.ProxyEntity
import fr.husi.fmt.ConfigBuildResult
import fr.husi.fmt.ConfigMetadata
import fr.husi.fmt.buildConfig
import fr.husi.ktx.Logs
import fr.husi.ktx.deleteBlocking
import fr.husi.proto.v1.ClientMetadata
import fr.husi.proto.v1.StartServiceRequest
import fr.husi.repository.resolveAndroidRepository
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.resolve

abstract class BoxInstance(
    val profile: ProxyEntity,
) : AbstractInstance {

    lateinit var metadata: ConfigMetadata

    private var pendingConfigJson: String? = null

    val pluginConfigs = hashMapOf<Int, PluginConfig>()
    private val externalInstances = hashMapOf<Int, AbstractInstance>()
    private var cacheFiles = ArrayList<PlatformFile>()

    /**
     * Config has been built. The box instance itself is only created at
     * [launch] via [startService], so call sites that only need the config
     * must not wait for [hasInstance].
     */
    fun isInitialized(): Boolean {
        return ::metadata.isInitialized
    }

    protected open suspend fun buildConfig(): ConfigBuildResult {
        return buildConfig(profile)
    }

    open suspend fun init() {
        val result = buildConfig()
        metadata = result.metadata
        pendingConfigJson = result.configJson
        // Fail fast on missing plugins before the foreground service escalates.
        pluginConfigs.putAll(initPlugins(metadata, cacheFiles))
    }

    override suspend fun launch() {
        for ((chain) in metadata.externalIndex) {
            chain.entries.forEach { [port, _] ->
                if (externalInstances.containsKey(port)) {
                    externalInstances[port]!!.launch()
                }
            }
        }
        val specs = buildPluginSpecs(metadata, pluginConfigs)
        val configJson = checkNotNull(pendingConfigJson) { "instance already launched" }
        pendingConfigJson = null
        val request = StartServiceRequest(
            config = configJson,
            plugins = specs,
            client_metadata = ClientMetadata(
                profile_id = profile.id,
                profile_name = profile.displayNameForService(),
            ),
        )
        // Match the Kotlin pool's working dir: keep plugin files out of backup.
        val pluginDir = resolveAndroidRepository().noBackupFilesDir.resolve("plugin")
        pluginDir.createDirectories()
        resolveAndroidRepository().boxService!!.startService(
            request.encode(),
            pluginDir.absolutePath(),
        )
    }

    override fun close() {
        for (instance in externalInstances.values) {
            val _ = runCatching {
                instance.close()
            }
        }

        cacheFiles.removeAll {
            val _ = it.deleteBlocking()
            true
        }

        // Unconditional: stopService also tears down the Go plugin pool, and the
        // plugin processes must not outlive an instance that already went away.
        // A core that cannot close ends this process itself, so there is nothing
        // to recover from here.
        runCatching {
            resolveAndroidRepository().boxService?.stopService()
        }.onFailure {
            Logs.w(it)
        }
    }

}
