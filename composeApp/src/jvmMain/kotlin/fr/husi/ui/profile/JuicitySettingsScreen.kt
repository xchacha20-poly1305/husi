package fr.husi.ui.profile

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceType
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.allow_insecure
import fr.husi.resources.copyright
import fr.husi.resources.directions_boat
import fr.husi.resources.emoji_symbols
import fr.husi.resources.lock_open
import fr.husi.resources.password
import fr.husi.resources.person
import fr.husi.resources.pinned_peer_certificate_chain_sha256
import fr.husi.resources.profile_config
import fr.husi.resources.profile_name
import fr.husi.resources.proxy_cat
import fr.husi.resources.push_pin
import fr.husi.resources.router
import fr.husi.resources.security_settings
import fr.husi.resources.server_address
import fr.husi.resources.server_port
import fr.husi.resources.sni
import fr.husi.resources.uuid
import fr.husi.ui.NavRoutes
import org.jetbrains.compose.resources.stringResource

@Composable
fun JuicitySettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: JuicitySettingsViewModel = profileEditorViewModel(
        profileId = profileId,
        isSubscription = isSubscription,
    ) {
        JuicitySettingsViewModel()
    }

    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, _ ->
        juicitySettings(uiState as JuicityUiState, viewModel)
    }
}

private fun LazyListScope.juicitySettings(
    uiState: JuicityUiState,
    viewModel: JuicitySettingsViewModel,
) {
    preferenceGroup {
        item("name", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.name,
                onValueChange = { viewModel.setName(it) },
                title = { Text(stringResource(Res.string.profile_name)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.emoji_symbols,
                        color = IconMaskColors.IconCyan,
                    )
                },
                summary = { Text(contentOrUnset(uiState.name)) },
                valueToText = { it },
            )
        }
    }

    item("category_proxy", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.proxy_cat)) })
    }
    preferenceGroup {
        item("server_address", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.address,
                onValueChange = { viewModel.setAddress(it) },
                title = { Text(stringResource(Res.string.server_address)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.router,
                        color = IconMaskColors.IconLightBlue,
                    )
                },
                summary = { Text(contentOrUnset(uiState.address)) },
                valueToText = { it },
            )
        }
        item("server_port", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.port,
                onValueChange = { viewModel.setPort(it) },
                title = { Text(stringResource(Res.string.server_port)) },
                textToValue = { it.toIntOrNull() ?: 443 },
                icon = {
                    MaskedIcon(
                        Res.drawable.directions_boat,
                        color = IconMaskColors.IconLightOrange,
                    )
                },
                summary = { Text(contentOrUnset(uiState.port)) },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("uuid", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.uuid,
                onValueChange = { viewModel.setUuid(it) },
                title = { Text(stringResource(Res.string.uuid)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.person,
                        color = IconMaskColors.IconLavender,
                    )
                },
                summary = { Text(contentOrUnset(uiState.uuid)) },
                valueToText = { it },
            )
        }
        item("password", PreferenceType.TEXT_FIELD) {
            PasswordPreference(
                value = uiState.password,
                onValueChange = { viewModel.setPassword(it) },
                icon = {
                    MaskedIcon(
                        Res.drawable.password,
                        color = IconMaskColors.IconWarmGray,
                    )
                },
            )
        }
    }

    item("category_tls", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.security_settings)) })
    }
    preferenceGroup {
        item("sni", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.sni,
                onValueChange = { viewModel.setSni(it) },
                title = { Text(stringResource(Res.string.sni)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.copyright, color = IconMaskColors.IconCyan)
                },
                summary = { Text(contentOrUnset(uiState.sni)) },
                valueToText = { it },
            )
        }
        item("allow_insecure", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.allowInsecure,
                onValueChange = { viewModel.setAllowInsecure(it) },
                title = { Text(stringResource(Res.string.allow_insecure)) },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.lock_open,
                        color = IconMaskColors.IconCoral,
                        shape = IconMaskShapes.risk(),
                    )
                },
            )
        }
        item("pin_sha256", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.pinSha256,
                onValueChange = { viewModel.setPinSha256(it) },
                title = { Text(stringResource(Res.string.pinned_peer_certificate_chain_sha256)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.push_pin,
                        color = IconMaskColors.IconLightOrange,
                    )
                },
                summary = { Text(contentOrUnset(uiState.pinSha256)) },
                valueToText = { it },
            )
        }
    }
}
