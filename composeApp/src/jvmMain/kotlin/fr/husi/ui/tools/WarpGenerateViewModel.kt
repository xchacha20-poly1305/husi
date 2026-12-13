package fr.husi.ui.tools

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.husi.database.DataStore
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.fmt.AbstractBean
import fr.husi.ktx.Logs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
internal data class WarpImportedResult(
    val profileId: Long,
    val profileType: Int,
    val profileName: String,
    val protocol: WarpProtocol,
    val deviceId: String,
    val accountType: WarpAccountType,
    val selectedEndpoint: String,
    val alternateEndpoints: List<WarpAlternateEndpoint>,
    val fallbackTipEndpoint: String? = null,
)

@Immutable
internal data class WarpGenerateUiState(
    val protocol: WarpProtocol = WarpProtocol.MASQUE,
    val useIpv6: Boolean = true,
    val license: String = "",
    val jwt: String = "",
    val acceptTos: Boolean = false,
    val isGenerating: Boolean = false,
    val result: WarpImportedResult? = null,
    val alert: Throwable? = null,
) {
    val hasConflictingCredentials: Boolean
        get() = license.isNotBlank() && jwt.isNotBlank()

    val canGenerate: Boolean
        get() = !isGenerating && acceptTos && !hasConflictingCredentials
}

internal sealed interface WarpGenerateUiEvent {
    data object Imported : WarpGenerateUiEvent
}

@Stable
internal class WarpGenerateViewModel(
    private val generator: WarpGenerator = WarpGenerator(),
    private val importProfile: suspend (AbstractBean) -> ProxyEntity = { bean ->
        val targetGroup = DataStore.selectedGroupForImport()
        ProfileManager.createProfile(targetGroup, bean)
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    val uiState: StateFlow<WarpGenerateUiState>
        field = MutableStateFlow(WarpGenerateUiState())

    val uiEvent: SharedFlow<WarpGenerateUiEvent>
        field = MutableSharedFlow<WarpGenerateUiEvent>()

    fun setProtocol(protocol: WarpProtocol) {
        uiState.update { it.copy(protocol = protocol) }
    }

    fun setUseIpv6(useIpv6: Boolean) {
        uiState.update { it.copy(useIpv6 = useIpv6) }
    }

    fun setLicense(license: String) {
        uiState.update { it.copy(license = license) }
    }

    fun setJwt(jwt: String) {
        uiState.update { it.copy(jwt = jwt) }
    }

    fun setAcceptTos(accept: Boolean) {
        uiState.update { it.copy(acceptTos = accept) }
    }

    fun dismissAlert() {
        uiState.update { it.copy(alert = null) }
    }

    fun generate() {
        val snapshot = uiState.value
        if (!snapshot.canGenerate) return

        viewModelScope.launch(ioDispatcher) {
            uiState.update {
                it.copy(
                    isGenerating = true,
                    alert = null,
                )
            }
            try {
                val generated = generator.generate(
                    WarpGenerateParams(
                        protocol = snapshot.protocol,
                        useIpv6 = snapshot.useIpv6,
                        license = snapshot.license,
                        jwt = snapshot.jwt,
                    ),
                )
                val entity = importProfile(generated.bean)
                val profileType = when (generated.protocol) {
                    WarpProtocol.MASQUE -> ProxyEntity.TYPE_MASQUE
                    WarpProtocol.WireGuard -> ProxyEntity.TYPE_WG
                }
                uiState.update {
                    it.copy(
                        result = WarpImportedResult(
                            profileId = entity.id,
                            profileType = profileType,
                            profileName = generated.bean.displayName(),
                            protocol = generated.protocol,
                            deviceId = generated.deviceId,
                            accountType = generated.accountType,
                            selectedEndpoint = generated.selectedEndpoint,
                            alternateEndpoints = generated.alternateEndpoints,
                            fallbackTipEndpoint = generated.fallbackTipEndpoint,
                        ),
                    )
                }
                uiEvent.emit(WarpGenerateUiEvent.Imported)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logs.e(e)
                uiState.update { it.copy(alert = e) }
            } finally {
                uiState.update { it.copy(isGenerating = false) }
            }
        }
    }
}
