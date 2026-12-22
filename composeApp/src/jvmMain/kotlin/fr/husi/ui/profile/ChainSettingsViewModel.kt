package fr.husi.ui.profile

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import com.ernestoyaquello.dragdropswipelazycolumn.OrderedItem
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.fmt.internal.ChainBean
import fr.husi.resources.Res
import fr.husi.resources.chain_first_hop_only
import fr.husi.resources.circular_reference
import fr.husi.resources.circular_reference_sum
import fr.husi.resources.duplicate_name
import fr.husi.ui.StringOrRes
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
internal data class ChainHopUiItem(
    val key: Long,
    val entity: ProxyEntity,
    val outboundParameters: OutboundRefParameters = OutboundRefParameters.EMPTY,
)

@Immutable
internal data class ChainUiState(
    override val customConfig: String = "",
    override val customOutbound: String = "",

    val name: String = "",
    val hops: ImmutableList<ChainHopUiItem> = persistentListOf(),
) : ProfileEditorUiState {
    val profiles: List<ProxyEntity>
        get() = hops.map { it.entity }
}

@Stable
internal class ChainSettingsViewModel : ProfileEditorViewModel<ChainBean>() {
    override val uiState: StateFlow<ChainUiState>
        field = MutableStateFlow(ChainUiState())

    override fun createBean() = ChainBean()

    override suspend fun validateBeforeSave(): Boolean {
        val invalid = uiState.value.profiles.drop(1).firstOrNull { it.containsFirstHopOnlyProfile() }
            ?: return true
        emitAlert(
            title = StringOrRes.Direct(invalid.displayName()),
            message = StringOrRes.Res(Res.string.chain_first_hop_only),
        )
        return false
    }

    private var nextHopKey = 0L

    private fun newHopKey() = nextHopKey++

    override suspend fun ChainBean.writeToUiState() {
        uiState.update {
            it.copy(
                name = name,
                customConfig = customConfigJson,
                customOutbound = customOutboundJson,
            )
        }
        load(this)
    }

    override fun ChainBean.loadFromUiState() {
        val state = uiState.value

        name = state.name
        customConfigJson = state.customConfig
        customOutboundJson = state.customOutbound

        proxies = state.hops.map { it.entity.id }
        hopParameters = state.hops.map { it.outboundParameters.effectiveFor(it.entity) }
    }

    private suspend fun load(bean: ChainBean) {
        val ids = bean.proxies
        val profiles = ProfileManager.getProfiles(ids).associateBy { it.id }
        val hops = withContext(Dispatchers.Default) {
            buildList(ids.size) {
                for ([index, id] in ids.withIndex()) {
                    val entity = profiles[id] ?: continue
                    add(
                        ChainHopUiItem(
                            key = newHopKey(),
                            entity = entity,
                            outboundParameters = bean.hopParametersAt(index).effectiveFor(entity),
                        ),
                    )
                }
            }
        }
        uiState.update { state ->
            state.copy(hops = hops.toImmutableList())
        }
    }

    fun submitReorder(changes: List<OrderedItem<ChainHopUiItem>>) {
        invalidateProfileSelection()

        uiState.update { state ->
            val currentHops = state.hops
            val changesMap = changes.associate { it.value.key to it.newIndex }
            val reordered = currentHops.sortedBy { hop ->
                changesMap[hop.key] ?: currentHops.indexOf(hop)
            }
            state.copy(hops = reordered.toImmutableList())
        }
    }

    fun remove(index: Int) {
        invalidateProfileSelection()
        uiState.update { state ->
            if (index !in state.hops.indices) return@update state
            val hops = state.hops.toMutableList()
            hops.removeAt(index)
            state.copy(hops = hops.toImmutableList())
        }
    }

    /** The profile index that is being replacing */
    var replacing = -1

    private var profileSelectionJob: Job? = null
    private var profileMutationVersion = 0L

    private fun invalidateProfileSelection() {
        profileMutationVersion++
        profileSelectionJob?.cancel()
        profileSelectionJob = null
    }

    fun onSelectProfile(
        id: Long,
        parameters: OutboundRefParameters = OutboundRefParameters.EMPTY,
    ) {
        val replacingIndex = replacing
        replacing = -1
        val version = ++profileMutationVersion
        profileSelectionJob?.cancel()
        profileSelectionJob = viewModelScope.launch(Dispatchers.Default) {
            val profile = withContext(Dispatchers.IO) {
                ProfileManager.getProfile(id)!!
            }
            if (version != profileMutationVersion) return@launch
            val normalizedParameters = parameters.effectiveFor(profile)
            uiState.update { state ->
                val hops = state.hops.toMutableList()
                if (replacingIndex >= hops.size) return@launch
                val otherProfiles = hops.filterIndexed { index, _ ->
                    index != replacingIndex
                }.map { it.entity }
                if (otherProfiles.any { it.id == profile.id }) {
                    emitAlert(
                        title = StringOrRes.Res(Res.string.duplicate_name),
                        message = StringOrRes.Direct(profile.displayName()),
                    )
                    return@launch
                }
                if (!profile.canAdd(otherProfiles)) {
                    if (version != profileMutationVersion) return@launch
                    emitAlert(
                        title = StringOrRes.Res(Res.string.circular_reference),
                        message = StringOrRes.Res(Res.string.circular_reference_sum),
                    )
                    return@launch
                }
                if (version != profileMutationVersion) return@launch
                if (replacingIndex < 0) {
                    hops.add(
                        ChainHopUiItem(
                            key = newHopKey(),
                            entity = profile,
                            outboundParameters = normalizedParameters,
                        ),
                    )
                } else {
                    hops[replacingIndex] = ChainHopUiItem(
                        key = hops[replacingIndex].key,
                        entity = profile,
                        outboundParameters = normalizedParameters,
                    )
                }
                state.copy(hops = hops.toImmutableList())
            }
        }
    }

    fun setHopParameters(index: Int, parameters: OutboundRefParameters) {
        invalidateProfileSelection()
        uiState.update { state ->
            val existing = state.hops.getOrNull(index) ?: return@update state
            val updated = state.hops.toMutableList()
            updated[index] = existing.copy(
                outboundParameters = parameters.effectiveFor(existing.entity),
            )
            state.copy(hops = updated.toImmutableList())
        }
    }

    private suspend fun ProxyEntity.canAdd(otherProfiles: List<ProxyEntity>): Boolean {
        if (containsProfileReference(editingId)) return false
        for (existingProfile in otherProfiles) {
            if (existingProfile.containsProfileReference(id)) {
                return false
            }
        }
        return true
    }

    override fun setCustomConfig(config: String) {
        uiState.update { it.copy(customConfig = config) }
    }

    override fun setCustomOutbound(outbound: String) {
        uiState.update { it.copy(customOutbound = outbound) }
    }

    fun setName(name: String) {
        uiState.update { it.copy(name = name) }
    }
}
