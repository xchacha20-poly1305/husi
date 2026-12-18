package fr.husi.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.husi.GroupOrder
import fr.husi.GroupType
import fr.husi.SubscriptionType
import fr.husi.database.GroupManager
import fr.husi.database.ProxyGroup
import fr.husi.database.SagerDatabase
import fr.husi.database.SubscriptionBean
import fr.husi.ktx.applyDefaultValues
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.runOnIoDispatcher
import fr.husi.net.buildUserAgent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
internal data class GroupSettingsUiState(
    val name: String = "",
    val type: Int = GroupType.BASIC,
    val order: Int = GroupOrder.ORIGIN,
    val outboundDns: String = "",

    val subscriptionType: Int = SubscriptionType.RAW,
    val subscriptionToken: String = "",
    val subscriptionLink: String = "",
    val subscriptionForceResolve: Boolean = false,
    val subscriptionDeduplication: Boolean = false,
    val subscriptionFilterNotRegex: String = "",
    val subscriptionUpdateWhenConnectedOnly: Boolean = false,
    val subscriptionUserAgent: String = "",
    val subscriptionAutoUpdate: Boolean = false,
    val subscriptionUpdateDelay: Int = 1440,
    val subscriptionAgeIdentity: String = "",
)

@Stable
internal class GroupSettingsViewModel(
    groupId: Long,
) : ViewModel() {

    val uiState: StateFlow<GroupSettingsUiState>
        field = MutableStateFlow(GroupSettingsUiState())

    /** Shown in place of a blank custom User-Agent. */
    val defaultUserAgent: StateFlow<String>
        field = MutableStateFlow("")

    private var editingID: Long = 0L
    val isNew get() = editingID == 0L

    private val initialState = MutableStateFlow<GroupSettingsUiState?>(null)
    val isDirty = combine(uiState, initialState) { currentState, initialState ->
        initialState?.let {
            it != currentState
        } ?: false
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false,
    )

    init {
        initialize(groupId)
        viewModelScope.launch {
            defaultUserAgent.value = buildUserAgent()
        }
    }

    fun initialize(id: Long) {
        viewModelScope.launch {
            editingID = id
            initialState.value = null
            val group = if (isNew) {
                ProxyGroup()
            } else {
                SagerDatabase.groupDao.getById(id).first()!!
            }
            uiState.update { state ->
                val subscription = group.subscription ?: SubscriptionBean().applyDefaultValues()
                state.copy(
                    name = group.name ?: "",
                    type = group.type,
                    order = group.order,
                    outboundDns = group.outboundDns ?: "",

                    subscriptionType = subscription.type,
                    subscriptionToken = subscription.token,
                    subscriptionLink = subscription.link,
                    subscriptionForceResolve = subscription.forceResolve,
                    subscriptionDeduplication = subscription.deduplication,
                    subscriptionFilterNotRegex = subscription.filterNotRegex,
                    subscriptionUpdateWhenConnectedOnly = subscription.updateWhenConnectedOnly,
                    subscriptionUserAgent = subscription.customUserAgent,
                    subscriptionAutoUpdate = subscription.autoUpdate,
                    subscriptionUpdateDelay = subscription.autoUpdateDelay,
                    subscriptionAgeIdentity = subscription.ageIdentity,
                ).also {
                    initialState.value = it
                }
            }
        }
    }

    fun delete() {
        runOnIoDispatcher {
            GroupManager.deleteGroup(editingID)
        }
    }

    fun save() {
        runOnIoDispatcher {
            if (isNew) {
                val _ = GroupManager.createGroup(ProxyGroup().apply { loadFromUiState(uiState.value) })
                return@runOnIoDispatcher
            }
            if (!isDirty.value) return@runOnIoDispatcher
            val entity =
                SagerDatabase.groupDao.getById(editingID).firstOrNull() ?: return@runOnIoDispatcher
            val state = uiState.value
            val keepUserInfo = entity.type == GroupType.SUBSCRIPTION
                    && initialState.value?.type == GroupType.SUBSCRIPTION
                    && entity.subscription?.link == state.subscriptionLink
                    && entity.subscription?.ageIdentity == state.subscriptionAgeIdentity
            if (!keepUserInfo) entity.subscription?.apply {
                bytesUsed = -1L
                bytesRemaining = -1L
                expiryDate = -1L
            }
            entity.loadFromUiState(state)
            GroupManager.updateGroup(entity)
        }
    }

    private fun ProxyGroup.loadFromUiState(state: GroupSettingsUiState) {
        name = state.name.blankAsNull() ?: "My Group"
        type = state.type
        order = state.order
        outboundDns = state.outboundDns.blankAsNull()

        if (type == GroupType.SUBSCRIPTION) {
            subscription = (subscription ?: SubscriptionBean().applyDefaultValues()).apply {
                type = state.subscriptionType
                token = state.subscriptionToken
                link = state.subscriptionLink
                forceResolve = state.subscriptionForceResolve
                deduplication = state.subscriptionDeduplication
                filterNotRegex = state.subscriptionFilterNotRegex
                updateWhenConnectedOnly = state.subscriptionUpdateWhenConnectedOnly
                customUserAgent = state.subscriptionUserAgent
                autoUpdate = state.subscriptionAutoUpdate
                autoUpdateDelay = state.subscriptionUpdateDelay
                ageIdentity = if (type == SubscriptionType.RAW) {
                    state.subscriptionAgeIdentity
                } else {
                    ""
                }
            }
        }
    }

    fun setName(name: String) {
        viewModelScope.launch {
            uiState.update {
                it.copy(name = name)
            }
        }
    }

    fun setType(type: Int) {
        viewModelScope.launch {
            uiState.update {
                it.copy(type = type)
            }
        }
    }

    fun setOrder(order: Int) {
        viewModelScope.launch {
            uiState.update {
                it.copy(order = order)
            }
        }
    }

    fun setOutboundDns(outboundDns: String) {
        viewModelScope.launch {
            uiState.update {
                it.copy(outboundDns = outboundDns)
            }
        }
    }

    fun setSubscriptionType(subscriptionType: Int) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionType = subscriptionType)
            }
        }
    }

    fun setSubscriptionToken(subscriptionToken: String) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionToken = subscriptionToken)
            }
        }
    }

    fun setSubscriptionLink(subscriptionLink: String) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionLink = subscriptionLink)
            }
        }
    }

    fun setSubscriptionForceResolve(subscriptionForceResolve: Boolean) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionForceResolve = subscriptionForceResolve)
            }
        }
    }

    fun setSubscriptionDeduplication(subscriptionDeduplication: Boolean) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionDeduplication = subscriptionDeduplication)
            }
        }
    }

    fun setSubscriptionFilterNotRegex(subscriptionFilterNotRegex: String) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionFilterNotRegex = subscriptionFilterNotRegex)
            }
        }
    }

    fun setSubscriptionUpdateWhenConnectedOnly(subscriptionUpdateWhenConnectedOnly: Boolean) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionUpdateWhenConnectedOnly = subscriptionUpdateWhenConnectedOnly)
            }
        }
    }

    fun setSubscriptionUserAgent(subscriptionUserAgent: String) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionUserAgent = subscriptionUserAgent)
            }
        }
    }

    fun setSubscriptionAutoUpdate(subscriptionAutoUpdate: Boolean) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionAutoUpdate = subscriptionAutoUpdate)
            }
        }
    }

    fun setSubscriptionUpdateDelay(subscriptionUpdateDelay: Int) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionUpdateDelay = subscriptionUpdateDelay)
            }
        }
    }

    fun setSubscriptionAgeIdentity(subscriptionAgeIdentity: String) {
        viewModelScope.launch {
            uiState.update {
                it.copy(subscriptionAgeIdentity = subscriptionAgeIdentity)
            }
        }
    }

}
