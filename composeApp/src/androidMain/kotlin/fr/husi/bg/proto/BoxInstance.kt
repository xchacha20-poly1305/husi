package fr.husi.bg.proto

import fr.husi.bg.AbstractInstance
import fr.husi.database.DataStore
import fr.husi.database.ProxyEntity
import fr.husi.fmt.ConfigBuildResult
import fr.husi.fmt.ConfigMetadata
import fr.husi.fmt.buildConfig
import fr.husi.ktx.Logs
import fr.husi.proto.v1.ClientMetadata
import fr.husi.proto.v1.StartServiceRequest
import fr.husi.repository.resolveAndroidRepository
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.resolve

abstract class BoxInstance(
    val profile: ProxyEntity,
) : AbstractInstance {

    lateinit var metadata: ConfigMetadata

    private var pendingConfigJson: String? = null

    /**
     * Config has been built. The box instance itself is only created at
     * [launch] via [startService], so call sites that only need the config
     * must not wait for [hasInstance].
     */
    fun isInitialized(): Boolean {
        return ::metadata.isInitialized
    }

    protected open suspend fun buildConfig(): ConfigBuildResult {
        val useZeptun = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q &&
                DataStore.useZeptun.get()
        return buildConfig(profile, useZeptun = useZeptun)
    }

    open suspend fun init() {
        val result = buildConfig()
        metadata = result.metadata
        pendingConfigJson = result.configJson
    }

    override suspend fun launch() {
        val configJson = checkNotNull(pendingConfigJson) { "instance already launched" }
        pendingConfigJson = null
        val request = StartServiceRequest(
            config = configJson,
            plugin_runtime = metadata.pluginRuntime,
            client_metadata = ClientMetadata(
                profile_id = profile.id,
                profile_name = profile.displayNameForService(),
            ),
        )
        // Keep plugin files out of backup.
        val pluginDir = resolveAndroidRepository().noBackupFilesDir.resolve("plugin")
        pluginDir.createDirectories()
        resolveAndroidRepository().boxService!!.startService(
            request.encode(),
            pluginDir.absolutePath(),
        )
    }

    override fun close() {
        runCatching {
            resolveAndroidRepository().boxService?.stopService()
        }.onFailure {
            Logs.w(it)
        }
    }

}
