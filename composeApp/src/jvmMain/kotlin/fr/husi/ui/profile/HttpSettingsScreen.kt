package fr.husi.ui.profile

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import fr.husi.compose.DurationTextField
import fr.husi.compose.IconMaskColors
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.fmt.HttpVersion
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.block
import fr.husi.resources.code
import fr.husi.resources.connection_rotation_interval
import fr.husi.resources.disable_version_fallback
import fr.husi.resources.http_headers
import fr.husi.resources.http_host
import fr.husi.resources.http_path
import fr.husi.resources.language
import fr.husi.resources.password
import fr.husi.resources.password_opt
import fr.husi.resources.person
import fr.husi.resources.profile_config
import fr.husi.resources.route
import fr.husi.resources.timelapse
import fr.husi.resources.username_opt
import fr.husi.ui.NavRoutes
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration

@Composable
fun HttpSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: HttpSettingsViewModel = profileEditorViewModel(
        profileId = profileId,
        isSubscription = isSubscription,
    ) {
        HttpSettingsViewModel()
    }

    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, scrollTo ->
        httpSettings(uiState as HttpUiState, viewModel, scrollTo)
    }
}

private fun LazyListScope.httpSettings(
    uiState: HttpUiState,
    viewModel: HttpSettingsViewModel,
    scrollTo: (String) -> Unit,
) {
    headSettings(uiState, viewModel)
    preferenceGroup {
        item("username", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.username,
                onValueChange = { viewModel.setUsername(it) },
                title = { Text(stringResource(Res.string.username_opt)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.person, color = IconMaskColors.IconCyan)
                },
                summary = { Text(contentOrUnset(uiState.username)) },
                valueToText = { it },
            )
        }
        item("password", PreferenceType.TEXT_FIELD) {
            PasswordPreference(
                value = uiState.password,
                onValueChange = { viewModel.setPassword(it) },
                title = { Text(stringResource(Res.string.password_opt)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.password,
                        color = IconMaskColors.IconWarmGray,
                    )
                },
            )
        }
    }
    val isHttp1 = uiState.httpVersion == HttpVersion.HTTP_1
    preferenceGroup {
        item("http_version", PreferenceType.LIST) {
            HttpVersionPreference(
                value = uiState.httpVersion,
                isTLS = uiState.isTLS,
                onValueChange = { viewModel.setHttpVersion(it) },
            )
        }
        if (isHttp1) {
            item("host", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.host,
                    onValueChange = { viewModel.setHost(it) },
                    title = { Text(stringResource(Res.string.http_host)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.language,
                            color = IconMaskColors.IconLightBlue,
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.host)) },
                    valueToText = { it },
                )
            }
            item("path", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.path,
                    onValueChange = { viewModel.setPath(it) },
                    title = { Text(stringResource(Res.string.http_path)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.route,
                            color = IconMaskColors.IconLightOrange,
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.path)) },
                    valueToText = { it },
                )
            }
        } else {
            item("disable_version_fallback", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = uiState.disableVersionFallback,
                    onValueChange = { viewModel.setDisableVersionFallback(it) },
                    enabled = uiState.isTLS,
                    title = { Text(stringResource(Res.string.disable_version_fallback)) },
                    icon = {
                        MaskedIcon(Res.drawable.block, IconMaskColors.IconCoral)
                    },
                )
            }
            item("connection_rotation_interval", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.connectionRotationInterval,
                    onValueChange = { viewModel.setConnectionRotationInterval(it) },
                    title = { Text(stringResource(Res.string.connection_rotation_interval)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.timelapse,
                            color = IconMaskColors.IconWarmGray,
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.connectionRotationInterval)) },
                    valueToText = { it },
                    textField = { state, onOk ->
                        DurationTextField(state, onOk, minimum = Duration.ZERO)
                    },
                )
            }
        }
        item("headers", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.headers,
                onValueChange = { viewModel.setHeaders(it) },
                title = { Text(stringResource(Res.string.http_headers)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.code, color = IconMaskColors.IconLavender)
                },
                summary = { Text(contentOrUnset(uiState.headers)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
    }

    tlsSettings(uiState, viewModel, scrollTo)
}
