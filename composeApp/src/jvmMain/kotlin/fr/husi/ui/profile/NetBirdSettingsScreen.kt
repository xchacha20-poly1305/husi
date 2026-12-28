package fr.husi.ui.profile

import androidx.compose.runtime.Composable
import fr.husi.compose.IconMaskColors
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceType
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.domain
import fr.husi.resources.emoji_symbols
import fr.husi.resources.folder_open
import fr.husi.resources.link
import fr.husi.resources.netbird_management_url
import fr.husi.resources.netbird_setup_key
import fr.husi.resources.profile_config
import fr.husi.resources.profile_name
import fr.husi.resources.tailscale_exit_node
import fr.husi.resources.tailscale_hostname
import fr.husi.resources.tailscale_state_directory
import fr.husi.ui.NavRoutes
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun NetBirdSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel = profileEditorViewModel(profileId, isSubscription) { NetBirdSettingsViewModel() }
    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { state, _ ->
        val model = state as NetBirdUiState
        preferenceGroup {
            item("name", PreferenceType.TEXT_FIELD) {
                NetBirdTextField(Res.string.profile_name, Res.drawable.emoji_symbols, model.name) { value ->
                    viewModel.update { it.copy(name = value) }
                }
            }
            item("management_url", PreferenceType.TEXT_FIELD) {
                NetBirdTextField(Res.string.netbird_management_url, Res.drawable.link, model.managementUrl) { value ->
                    viewModel.update { it.copy(managementUrl = value) }
                }
            }
            item("setup_key", PreferenceType.TEXT_FIELD) {
                PasswordPreference(
                    value = model.setupKey,
                    onValueChange = { value -> viewModel.update { it.copy(setupKey = value) } },
                    title = { Text(stringResource(Res.string.netbird_setup_key)) },
                )
            }
            item("hostname", PreferenceType.TEXT_FIELD) {
                NetBirdTextField(Res.string.tailscale_hostname, Res.drawable.domain, model.hostname) { value ->
                    viewModel.update { it.copy(hostname = value) }
                }
            }
            item("state_directory", PreferenceType.TEXT_FIELD) {
                NetBirdTextField(Res.string.tailscale_state_directory, Res.drawable.folder_open, model.stateDirectory) { value ->
                    viewModel.update { it.copy(stateDirectory = value) }
                }
            }
            endpointCongestionControlPreference(
                value = model.congestionControl,
                onValueChange = { value ->
                    viewModel.update { it.copy(congestionControl = value) }
                },
            )
            item("exit_node", PreferenceType.TEXT_FIELD) {
                NetBirdTextField(Res.string.tailscale_exit_node, Res.drawable.domain, model.exitNode) { value ->
                    viewModel.update { it.copy(exitNode = value) }
                }
            }
        }
    }
}

@Composable
private fun NetBirdTextField(
    title: StringResource,
    icon: DrawableResource,
    value: String,
    onChange: (String) -> Unit,
) {
    TextFieldPreference(
        value = value,
        onValueChange = onChange,
        title = { Text(stringResource(title)) },
        summary = { Text(contentOrUnset(value)) },
        icon = { MaskedIcon(icon, color = IconMaskColors.IconCyan) },
        textToValue = { it },
        valueToText = { it },
    )
}
