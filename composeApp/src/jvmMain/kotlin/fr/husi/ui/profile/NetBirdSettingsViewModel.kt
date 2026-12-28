package fr.husi.ui.profile

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import fr.husi.fmt.netbird.NetBirdBean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

@Immutable
internal data class NetBirdUiState(
    override val customConfig: String = "",
    override val customOutbound: String = "",
    val name: String = "",
    val congestionControl: String = "",
    val managementUrl: String = "",
    val setupKey: String = "",
    val hostname: String = "",
    val stateDirectory: String = "",
    val exitNode: String = "",
) : ProfileEditorUiState

@Stable
internal class NetBirdSettingsViewModel : ProfileEditorViewModel<NetBirdBean>() {
    override val uiState: StateFlow<NetBirdUiState>
        field = MutableStateFlow(NetBirdUiState())

    override fun createBean() = NetBirdBean()

    override suspend fun NetBirdBean.writeToUiState() {
        uiState.value = NetBirdUiState(
            customConfig = customConfigJson,
            customOutbound = customOutboundJson,
            name = name,
            congestionControl = congestionControl,
            managementUrl = managementUrl,
            setupKey = setupKey,
            hostname = hostname,
            stateDirectory = stateDirectory,
            exitNode = exitNode,
        )
    }

    override fun NetBirdBean.loadFromUiState() {
        val state = uiState.value
        customConfigJson = state.customConfig
        customOutboundJson = state.customOutbound
        name = state.name
        congestionControl = state.congestionControl
        managementUrl = state.managementUrl.trim()
        setupKey = state.setupKey.trim()
        hostname = state.hostname.trim()
        stateDirectory = state.stateDirectory.trim()
        exitNode = state.exitNode.trim()
    }

    fun update(change: (NetBirdUiState) -> NetBirdUiState) {
        uiState.update(change)
    }

    override fun setCustomConfig(config: String) = update {
        it.copy(customConfig = config)
    }

    override fun setCustomOutbound(outbound: String) = update {
        it.copy(customOutbound = outbound)
    }
}
