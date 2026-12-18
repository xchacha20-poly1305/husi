package fr.husi.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.husi.RuleProvider
import fr.husi.bg.NoUpdateException
import fr.husi.bg.RouteAssetUpdater
import fr.husi.bg.currentEpochSeconds
import fr.husi.bg.routeAssetVersionFile
import fr.husi.bg.updateManagedRouteAssets
import fr.husi.bg.updateSingleRouteAsset
import fr.husi.database.AssetEntity
import fr.husi.database.DataStore
import fr.husi.database.SagerDatabase
import fr.husi.ktx.Logs
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.deleteBlocking
import fr.husi.ktx.readText
import fr.husi.ktx.readableMessage
import fr.husi.ktx.runOnDefaultDispatcher
import fr.husi.resources.Res
import fr.husi.resources.route_asset_no_update
import fr.husi.utils.installBundledRuleSets
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.resolve
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

@Immutable
internal data class AssetsUiState(
    val process: Float? = null,
    val assets: List<AssetItem> = emptyList(),
    val pendingDeleteCount: Int = 0,
)

@Immutable
internal data class AssetItem(
    val file: PlatformFile,
    val version: String,
    val builtIn: Boolean,
    val autoUpdateDelay: Int = 0,
    val isUpdating: Boolean = false,
)

@Immutable
internal sealed interface AssetsScreenUiEvent {
    class Snackbar(val message: StringOrRes) : AssetsScreenUiEvent
}

@Stable
internal class AssetsScreenViewModel(
    assetsDir: PlatformFile,
    customGeoDir: PlatformFile,
) : ViewModel() {

    companion object {
        fun isBuiltIn(index: Int): Boolean = index < 2
    }

    val uiState: StateFlow<AssetsUiState>
        field = MutableStateFlow(AssetsUiState())

    val uiEvent: SharedFlow<AssetsScreenUiEvent>
        field = MutableSharedFlow<AssetsScreenUiEvent>()

    private lateinit var assetsDir: PlatformFile
    private lateinit var customGeoDir: PlatformFile

    private val firstDownloadStarted = mutableSetOf<String>()
    private var initializedFor: Pair<String, String>? = null
    private var assetsObserveJob: Job? = null

    private var deleteTimer: Job? = null
    private val hiddenAssetsAccess = Mutex()
    private val hiddenAssets = mutableSetOf<String>()

    init {
        initialize(assetsDir, customGeoDir)
    }

    fun initialize(assetsDir: PlatformFile, customGeoDir: PlatformFile) {
        val args = assetsDir.absolutePath() to customGeoDir.absolutePath()
        if (initializedFor == args && assetsObserveJob?.isActive == true) return
        initializedFor = args
        assetsObserveJob?.cancel()
        firstDownloadStarted.clear()
        this.assetsDir = assetsDir
        this.customGeoDir = customGeoDir

        assetsObserveJob = viewModelScope.launch {
            SagerDatabase.assetDao.getAll().collectLatest { assets ->
                for (asset in assets) {
                    if (needsFirstDownload(asset) && firstDownloadStarted.add(asset.name)) {
                        updateSingleAsset(customGeoDir.resolve(asset.name))
                    }
                }
                refreshAssets0(assets)
            }
        }
    }

    private fun needsFirstDownload(asset: AssetEntity): Boolean {
        return asset.lastUpdated == 0L && !customGeoDir.resolve(asset.name).isRegularFile()
    }

    fun refreshAssets() {
        viewModelScope.launch {
            val assets = SagerDatabase.assetDao.getAll().first()
            refreshAssets0(assets)
        }
    }

    private suspend fun refreshAssets0(dbAssets: List<AssetEntity>) {
        val assetsByName = dbAssets.associateBy(AssetEntity::name)
        val files = buildList {
            add(assetsDir.resolve("geoip.version.txt"))
            add(assetsDir.resolve("geosite.version.txt"))
            dbAssets.forEach { add(customGeoDir.resolve(it.name)) }
        }

        hiddenAssetsAccess.withLock {
            uiState.update { state ->
                state.copy(
                    assets = files.mapIndexed { index, file ->
                        buildAssetItem(index, file, assetsByName[file.name])
                    }.filterNot { hiddenAssets.contains(it.file.name) },
                    pendingDeleteCount = hiddenAssets.size,
                    process = null,
                )
            }
        }
    }

    private fun buildAssetItem(index: Int, file: PlatformFile, entity: AssetEntity?): AssetItem {
        val builtIn = isBuiltIn(index)
        val version = if (builtIn) {
            file.takeIf(PlatformFile::isRegularFile)
                ?.readText()
                ?.trim()
                .blankAsNull()
                ?: "Unknown"
        } else {
            entity?.version.blankAsNull()
                ?: routeAssetVersionFile(assetsDir, file.name).takeIf(PlatformFile::isRegularFile)
                    ?.readText()
                    ?.trim()
                    .blankAsNull()
                ?: "Unknown"
        }
        return AssetItem(
            file = file,
            version = version,
            builtIn = builtIn,
            autoUpdateDelay = entity?.autoUpdateDelay ?: 0,
            isUpdating = false,
        )
    }

    suspend fun deleteAssets(files: List<PlatformFile>) {
        for (file in files) {
            val _ = file.deleteBlocking()
            val versionFile = routeAssetVersionFile(assetsDir, file.name)
            if (versionFile.isRegularFile()) {
                val _ = versionFile.deleteBlocking()
            }
            val _ = SagerDatabase.assetDao.delete(file.name)
        }
        RouteAssetUpdater.reconfigureUpdater()
    }

    fun updateAsset(cacheDir: PlatformFile) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                updateAsset0(cacheDir)
            } catch (_: NoUpdateException) {
                uiEvent.emit(AssetsScreenUiEvent.Snackbar(StringOrRes.Res(Res.string.route_asset_no_update)))
            } catch (e: Exception) {
                Logs.e(e)
                uiEvent.emit(AssetsScreenUiEvent.Snackbar(StringOrRes.Direct(e.readableMessage)))
            }
            RouteAssetUpdater.reconfigureUpdater()
            val assets = SagerDatabase.assetDao.getAll().first()
            refreshAssets0(assets)
        }
    }

    private suspend fun updateAsset0(cacheDir: PlatformFile) {
        uiState.update { it.copy(process = 0f) }

        var process = 0f
        updateManagedRouteAssets(
            externalAssetsDir = assetsDir,
            cacheDir = cacheDir,
        ) { progressDelta ->
            process += progressDelta
            uiState.update { it.copy(process = process) }
        }
    }

    fun resetRuleSet() {
        viewModelScope.launch(Dispatchers.IO) {
            if (DataStore.rulesProvider.get() != RuleProvider.OFFICIAL) return@launch
            uiState.update { it.copy(process = 0f) }
            try {
                val _ = assetsDir.resolve("geoip.version.txt").deleteBlocking()
                val _ = assetsDir.resolve("geosite.version.txt").deleteBlocking()
                installBundledRuleSets()
                DataStore.routeAssetsLastUpdated.set(currentEpochSeconds())
                RouteAssetUpdater.reconfigureUpdater()
            } catch (e: Exception) {
                Logs.e(e)
                uiEvent.emit(AssetsScreenUiEvent.Snackbar(StringOrRes.Direct(e.readableMessage)))
            }
            val assets = SagerDatabase.assetDao.getAll().first()
            refreshAssets0(assets)
        }
    }

    fun updateSingleAsset(asset: PlatformFile) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                updateSingleAsset0(asset)
            } catch (e: Exception) {
                Logs.e(e)
                uiEvent.emit(AssetsScreenUiEvent.Snackbar(StringOrRes.Direct(e.readableMessage)))
            }
            RouteAssetUpdater.reconfigureUpdater()
            val assets = SagerDatabase.assetDao.getAll().first()
            refreshAssets0(assets)
        }
    }

    private suspend fun updateSingleAsset0(asset: PlatformFile) {
        val entity = SagerDatabase.assetDao.get(asset.name) ?: return

        setUpdating(asset, isUpdating = true)
        try {
            entity.version = updateSingleRouteAsset(entity, assetsDir)
        } finally {
            setUpdating(asset, isUpdating = false)
        }
        entity.lastUpdated = currentEpochSeconds()
        SagerDatabase.assetDao.update(entity)
    }

    private fun setUpdating(asset: PlatformFile, isUpdating: Boolean) {
        uiState.update { state ->
            state.copy(
                assets = state.assets.map {
                    if (it.file == asset) {
                        it.copy(isUpdating = isUpdating)
                    } else {
                        it
                    }
                },
            )
        }
    }

    fun undoableRemove(fileName: String) {
        viewModelScope.launch {
            hiddenAssetsAccess.withLock {
                uiState.update { state ->
                    val assets = state.assets.toMutableList()
                    val assetIndex = assets.indexOfFirst { it.file.name == fileName }
                    if (assetIndex >= 0) {
                        val asset = assets.removeAt(assetIndex)
                        hiddenAssets.add(asset.file.name)
                    }
                    state.copy(
                        assets = assets,
                        pendingDeleteCount = hiddenAssets.size,
                    )
                }
            }
            startDeleteTimer()
        }
    }

    private fun startDeleteTimer() {
        deleteTimer?.cancel()
        deleteTimer = viewModelScope.launch {
            delay(5000.milliseconds)
            commit()
        }
    }

    fun undo() {
        viewModelScope.launch {
            deleteTimer?.cancel()
            deleteTimer = null
            hiddenAssetsAccess.withLock {
                hiddenAssets.clear()
            }
            refreshAssets()
        }
    }

    fun commit() {
        runOnDefaultDispatcher {
            deleteTimer?.cancel()
            deleteTimer = null
            val toDelete = hiddenAssetsAccess.withLock {
                val pending = hiddenAssets.toList()
                hiddenAssets.clear()
                pending
            }
            withContext(Dispatchers.IO) {
                for (fileName in toDelete) {
                    val file = if (fileName.endsWith(".version.txt")) {
                        assetsDir.resolve(fileName)
                    } else {
                        customGeoDir.resolve(fileName)
                    }
                    val _ = file.deleteBlocking()
                    if (!fileName.endsWith(".version.txt")) {
                        val versionFile = routeAssetVersionFile(assetsDir, fileName)
                        if (versionFile.isRegularFile()) {
                            versionFile.delete()
                        }
                        val _ = SagerDatabase.assetDao.delete(fileName)
                    }
                }
                RouteAssetUpdater.reconfigureUpdater()
            }
        }
    }
}
