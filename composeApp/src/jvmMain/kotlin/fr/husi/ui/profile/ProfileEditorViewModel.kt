@file:Suppress("UNCHECKED_CAST")

package fr.husi.ui.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.husi.GroupType
import fr.husi.database.DataStore
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.database.ProxyGroup
import fr.husi.database.SagerDatabase
import fr.husi.fmt.AbstractBean
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.ktx.applyDefaultValues
import fr.husi.ktx.runOnIoDispatcher
import fr.husi.resources.Res
import fr.husi.resources.mux_max_connections
import fr.husi.resources.mux_max_streams
import fr.husi.resources.mux_min_streams
import fr.husi.resources.not_set
import fr.husi.resources.tls_fragment_disorder
import fr.husi.resources.tls_fragment_segment
import fr.husi.resources.tls_record_fragment
import org.jetbrains.compose.resources.stringResource
import fr.husi.ui.StringOrRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.reflect.KClass

@Immutable
internal sealed interface ProfileEditorUiEvent {
    data class Alert(val title: StringOrRes, val message: StringOrRes) : ProfileEditorUiEvent
}

@Immutable
internal sealed interface ProfileEditorUiState {
    val customConfig: String
    val customOutbound: String
}

@Stable
internal abstract class ProfileEditorViewModel<T : AbstractBean> : ViewModel() {

    abstract val uiState: StateFlow<ProfileEditorUiState>

    private val uiEventChannel = Channel<ProfileEditorUiEvent>(Channel.BUFFERED)
    val uiEvent: Flow<ProfileEditorUiEvent> = uiEventChannel.receiveAsFlow()

    protected suspend fun emitAlert(title: StringOrRes, message: StringOrRes) {
        uiEventChannel.send(ProfileEditorUiEvent.Alert(title, message))
    }

    private val initialState = MutableStateFlow<ProfileEditorUiState?>(null)
    val isDirty by lazy(LazyThreadSafetyMode.NONE) {
        combine(uiState, initialState) { currentState, initialState ->
            initialState?.let {
                it != currentState
            } ?: false
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )
    }

    protected abstract fun createBean(): T
    protected abstract suspend fun T.writeToUiState()
    protected abstract fun T.loadFromUiState()

    var editingId = -1L
        private set
    val isNew get() = editingId < 0L
    lateinit var proxyEntity: ProxyEntity
    lateinit var bean: T
    var isSubscription = false

    fun initialize(editingId: Long, isSubscription: Boolean) {
        this@ProfileEditorViewModel.editingId = editingId
        this@ProfileEditorViewModel.isSubscription = isSubscription
        viewModelScope.launch {
            initialState.value = null
            bean = if (isNew) {
                createBean().applyDefaultValues()
            } else {
                proxyEntity = withContext(Dispatchers.IO) { SagerDatabase.proxyDao.getById(editingId)!! }
                (proxyEntity.requireBean() as T)
            }
            bean.writeToUiState()
            initialState.value = uiState.value
        }
    }

    fun delete() {
        runOnIoDispatcher {
            ProfileManager.deleteProfile(proxyEntity.groupId, editingId)
        }
    }

    open suspend fun validateBeforeSave(): Boolean = true

    suspend fun trySave(): Boolean {
        val state = uiState.value
        if (!validateBeforeSave() || state != uiState.value) return false
        save()
        return true
    }

    @IgnorableReturnValue
    fun save() = runOnIoDispatcher {
        if (isNew) {
            val editingGroup = DataStore.selectedGroupForImport()
            DataStore.selectedGroup.set(editingGroup)
            val bean = createBean()
            bean.loadFromUiState()
            val _ = ProfileManager.createProfile(editingGroup, bean)
            return@runOnIoDispatcher
        }
        bean.loadFromUiState()
        val _ = proxyEntity.putBean(bean)
        ProfileManager.updateProfile(proxyEntity)
    }

    suspend fun groupsForMove(): List<ProxyGroup> = withContext(Dispatchers.IO) {
        SagerDatabase.groupDao.allGroups()
            .first()
            .filter {
                it.type == GroupType.BASIC && it.id != proxyEntity.groupId
            }
    }

    fun move(to: Long) {
        runOnIoDispatcher {
            val from = proxyEntity.groupId
            proxyEntity.groupId = to
            ProfileManager.updateProfile(proxyEntity)
            DataStore.selectedGroup.set(to)
        }
    }

    abstract fun setCustomConfig(config: String)
    abstract fun setCustomOutbound(outbound: String)

}

@Composable
internal inline fun <reified VM : ProfileEditorViewModel<*>> profileEditorViewModel(
    profileId: Long,
    isSubscription: Boolean,
    noinline create: () -> VM,
): VM = viewModel(
    factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(
            modelClass: KClass<T>,
            extras: CreationExtras,
        ): T {
            return create().also {
                it.initialize(profileId, isSubscription)
            } as T
        }
    },
)

internal val fingerprints
    get() = listOf(
        "",
        SingBoxConstants.FINGERPRINT_CHROME,
        SingBoxConstants.FINGERPRINT_FIREFOX,
        SingBoxConstants.FINGERPRINT_EDGE,
        SingBoxConstants.FINGERPRINT_SAFARI,
        SingBoxConstants.FINGERPRINT_360,
        SingBoxConstants.FINGERPRINT_QQ,
        SingBoxConstants.FINGERPRINT_IOS,
        SingBoxConstants.FINGERPRINT_ANDROID,
        SingBoxConstants.FINGERPRINT_RANDOM,
        SingBoxConstants.FINGERPRINT_RANDOMIZED,
    )

internal val congestionControls
    get() = listOf(
        "bbr",
        "cubic",
        "new_reno",
    )

internal val endpointCongestionControlsWithEmpty = listOf(
    "",
    "bbr",
    "cubic",
    "reno",
)

internal val congestionControlsWithEmpty: List<String>
    get() {
        val congestionControls = congestionControls
        return buildList(1 + congestionControls.size) {
            add("")
            addAll(congestionControls)
        }
    }

internal val muxTypes = listOf("h2mux", "smux", "yamux")

internal val muxStrategies = listOf(
    Res.string.mux_max_connections,
    Res.string.mux_min_streams,
    Res.string.mux_max_streams,
)

val tlsFragmentMethods = listOf(
    "",
    SingBoxConstants.TLS_FRAGMENT_SEGMENT,
    SingBoxConstants.TLS_FRAGMENT_DISORDER,
    SingBoxConstants.TLS_FRAGMENT_RECORD,
)

@Composable
fun tlsFragmentMethodLabel(method: String): String = when (method) {
    SingBoxConstants.TLS_FRAGMENT_SEGMENT -> stringResource(Res.string.tls_fragment_segment)
    SingBoxConstants.TLS_FRAGMENT_DISORDER -> stringResource(Res.string.tls_fragment_disorder)
    SingBoxConstants.TLS_FRAGMENT_RECORD -> stringResource(Res.string.tls_record_fragment)
    else -> stringResource(Res.string.not_set)
}

val tlsSpoofMethod = listOf(
    "",
    SingBoxConstants.TLS_SPOOF_WRONG_SEQUENCE,
    SingBoxConstants.TLS_SPOOF_WRONG_CHECKSUM,
    SingBoxConstants.TLS_SPOOF_WRONG_ACK,
    SingBoxConstants.TLS_SPOOF_WRONG_MD5,
    SingBoxConstants.TLS_SPOOF_WRONG_TIMESTAMP,
    SingBoxConstants.TLS_SPOOF_WRONG_TTL,
)
