package fr.husi.ui.profile

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.result.ResultEffect
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceType
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.ktx.contentOrUnset
import fr.husi.ktx.intListN
import fr.husi.resources.Res
import fr.husi.resources.bolt
import fr.husi.resources.border_inner
import fr.husi.resources.build
import fr.husi.resources.directions_boat
import fr.husi.resources.edit
import fr.husi.resources.emoji_symbols
import fr.husi.resources.enable_brutal
import fr.husi.resources.enable_mux
import fr.husi.resources.enc_method
import fr.husi.resources.enhanced_encryption
import fr.husi.resources.experimental_settings
import fr.husi.resources.multiple_stop
import fr.husi.resources.mux_number
import fr.husi.resources.mux_preference
import fr.husi.resources.mux_strategy
import fr.husi.resources.mux_sum
import fr.husi.resources.mux_type
import fr.husi.resources.numbers
import fr.husi.resources.padding
import fr.husi.resources.plugin
import fr.husi.resources.plugin_configure
import fr.husi.resources.profile_config
import fr.husi.resources.profile_name
import fr.husi.resources.proxy_cat
import fr.husi.resources.router
import fr.husi.resources.server_address
import fr.husi.resources.server_port
import fr.husi.resources.settings
import fr.husi.resources.type_specimen
import fr.husi.resources.udp_over_tcp
import fr.husi.resources.view_in_ar
import fr.husi.ui.NavRoutes
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import kotlin.random.Random

@Composable
fun ShadowsocksSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
    onOpenSIP003Editor: (NavRoutes.SIP003Editor) -> Unit,
) {
    val viewModel: ShadowsocksSettingsViewModel = profileEditorViewModel(
        profileId = profileId,
        isSubscription = isSubscription,
    ) {
        ShadowsocksSettingsViewModel()
    }

    val sip003ResultKey = rememberSaveable {
        val number = viewModel.editingId.takeIf { it >= 0 } ?: Random.nextLong()
        "sip003-editor-$number"
    }
    ResultEffect<String>(resultKey = sip003ResultKey) { result ->
        viewModel.setPluginConfig(result)
    }

    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, scrollTo ->
        shadowsocksSettings(
            uiState as ShadowsocksUiState,
            viewModel,
            scrollTo,
            sip003ResultKey,
            onOpenSIP003Editor,
        )
    }
}

private fun LazyListScope.shadowsocksSettings(
    uiState: ShadowsocksUiState,
    viewModel: ShadowsocksSettingsViewModel,
    scrollTo: (key: String) -> Unit,
    sip003ResultKey: String,
    onOpenSIP003Editor: (NavRoutes.SIP003Editor) -> Unit,
) {
    val encryptionMethods = listOf(
        "2022-blake3-aes-128-gcm",
        "2022-blake3-aes-256-gcm",
        "2022-blake3-chacha20-poly1305",
        "none",
        "aes-128-gcm",
        "aes-192-gcm",
        "aes-256-gcm",
        "chacha20-ietf-poly1305",
        "xchacha20-ietf-poly1305",
        "aes-128-ctr",
        "aes-192-ctr",
        "aes-256-ctr",
        "aes-128-cfb",
        "aes-192-cfb",
        "aes-256-cfb",
        "rc4-md5",
        "chacha20-ietf",
        "xchacha20",
    )
    val keyEnableMux = "enable_mux"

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
        item("address", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.address,
                onValueChange = { viewModel.setAddress(it) },
                title = { Text(stringResource(Res.string.server_address)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.router, color = IconMaskColors.IconCyan)
                },
                summary = { Text(contentOrUnset(uiState.address)) },
                valueToText = { it },
            )
        }
        item("port", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.port,
                onValueChange = { viewModel.setPort(it) },
                title = { Text(stringResource(Res.string.server_port)) },
                textToValue = { it.toIntOrNull() ?: 8388 },
                icon = {
                    MaskedIcon(
                        Res.drawable.directions_boat,
                        color = IconMaskColors.IconCyan,
                    )
                },
                summary = { Text(contentOrUnset(uiState.port)) },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("method", PreferenceType.LIST) {
            ListPreference(
                value = uiState.method,
                values = encryptionMethods,
                onValueChange = { viewModel.setMethod(it) },
                title = { Text(stringResource(Res.string.enc_method)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.enhanced_encryption,
                        color = IconMaskColors.IconCyan,
                    )
                },
                summary = { Text(contentOrUnset(uiState.method)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
            )
        }
        item("password", PreferenceType.TEXT_FIELD) {
            PasswordPreference(
                value = uiState.password,
                onValueChange = { viewModel.setPassword(it) },
            )
        }
    }

    item("category_mux", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.mux_preference)) })
    }
    preferenceGroup {
        item(keyEnableMux, PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.enableMux,
                onValueChange = {
                    viewModel.setEnableMux(it)
                    if (it) {
                        scrollTo(keyEnableMux)
                    }
                },
                title = { Text(stringResource(Res.string.enable_mux)) },
                summary = { Text(stringResource(Res.string.mux_sum)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.multiple_stop,
                        color = IconMaskColors.IconLightPink,
                    )
                },
            )
        }
        if (uiState.enableMux) {
            item("brutal", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = uiState.brutal,
                    onValueChange = { viewModel.setBrutal(it) },
                    title = { Text(stringResource(Res.string.enable_brutal)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.bolt,
                            color = IconMaskColors.IconCoral,
                            shape = IconMaskShapes.risk(),
                        )
                    },
                )
            }
            item("mux_type", PreferenceType.LIST) {
                ListPreference(
                    value = uiState.muxType,
                    values = intListN(muxTypes.size),
                    onValueChange = { viewModel.setMuxType(it) },
                    title = { Text(stringResource(Res.string.mux_type)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.type_specimen,
                            color = IconMaskColors.IconLightGreen,
                        )
                    },
                    summary = { Text(muxTypes[uiState.muxType]) },
                    type = ListPreferenceType.DROPDOWN_MENU,
                    valueToText = { AnnotatedString(muxTypes[it]) },
                )
            }
            item("mux_strategy", PreferenceType.LIST) {
                ListPreference(
                    value = uiState.muxStrategy,
                    values = intListN(muxStrategies.size),
                    onValueChange = { viewModel.setMuxStrategy(it) },
                    title = { Text(stringResource(Res.string.mux_strategy)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.view_in_ar,
                            color = IconMaskColors.IconWarmGray,
                        )
                    },
                    summary = { Text(stringResource(muxStrategies[uiState.muxStrategy])) },
                    type = ListPreferenceType.DROPDOWN_MENU,
                    valueToText = { AnnotatedString(stringResource(muxStrategies[it])) },
                    enabled = !uiState.brutal,
                )
            }
            item("mux_number", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.muxNumber,
                    onValueChange = { viewModel.setMuxNumber(it) },
                    title = { Text(stringResource(Res.string.mux_number)) },
                    textToValue = { it.toIntOrNull() ?: 0 },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.numbers,
                            color = IconMaskColors.IconLightYellow,
                            shape = IconMaskShapes.route(),
                        )
                    },
                    summary = { Text(uiState.muxNumber.toString()) },
                    valueToText = { it.toString() },
                    enabled = !uiState.brutal,
                )
            }
            item("mux_padding", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = uiState.muxPadding,
                    onValueChange = { viewModel.setMuxPadding(it) },
                    title = { Text(stringResource(Res.string.padding)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.border_inner,
                            color = IconMaskColors.IconLightBlue,
                        )
                    },
                )
            }
        }
    }

    item("category_plugin", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.plugin)) })
    }
    preferenceGroup {
        item("plugin_name", PreferenceType.LIST) {
            ListPreference(
                value = uiState.pluginName,
                values = listOf("", "obfs-local", "v2ray-plugin"),
                onValueChange = { viewModel.setPluginName(it) },
                title = { Text(stringResource(Res.string.plugin)) },
                icon = {
                    MaskedIcon(Res.drawable.build, IconMaskColors.IconLightBlue)
                },
                summary = { Text(contentOrUnset(uiState.pluginName)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
            )
        }
        item("plugin_config", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.pluginConfig,
                onValueChange = { viewModel.setPluginConfig(it) },
                title = { Text(stringResource(Res.string.plugin_configure)) },
                textToValue = { it },
                enabled = uiState.pluginName.isNotBlank(),
                icon = {
                    MaskedIcon(Res.drawable.settings, IconMaskColors.IconLightYellow)
                },
                summary = { Text(contentOrUnset(uiState.pluginConfig)) },
                valueToText = { it },
                textField = { state, onOk ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        MultilineTextField(
                            state = state,
                            onOk = onOk,
                            modifier = Modifier.weight(1f),
                        )
                        SimpleIconButton(
                            imageVector = vectorResource(Res.drawable.edit),
                            contentDescription = stringResource(Res.string.edit),
                            onClick = {
                                onOpenSIP003Editor(
                                    NavRoutes.SIP003Editor(
                                        pluginName = uiState.pluginName,
                                        initialOpts = state.text.toString(),
                                        resultKey = sip003ResultKey,
                                    ),
                                )
                            },
                        )
                    }
                },
            )
        }
    }

    item("category_experimental", PreferenceType.CATEGORY) {
        PreferenceCategory(
            text = { Text(stringResource(Res.string.experimental_settings)) },
        )
    }
    preferenceGroup {
        item("udp_over_tcp", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.udpOverTcp,
                onValueChange = { viewModel.setUdpOverTcp(it) },
                title = { Text(stringResource(Res.string.udp_over_tcp)) },
                enabled = !uiState.enableMux,
                icon = { Spacer(Modifier.size(24.dp)) },
            )
        }
    }
}
