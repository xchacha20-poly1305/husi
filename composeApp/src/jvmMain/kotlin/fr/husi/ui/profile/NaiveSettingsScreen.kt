package fr.husi.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import fr.husi.compose.HostTextField
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.code
import fr.husi.resources.copyright
import fr.husi.resources.directions_boat
import fr.husi.resources.disable_post_quantum
import fr.husi.resources.ech
import fr.husi.resources.ech_config
import fr.husi.resources.ech_query_server_name
import fr.husi.resources.emoji_symbols
import fr.husi.resources.enable
import fr.husi.resources.experimental_settings
import fr.husi.resources.extra_headers
import fr.husi.resources.grain
import fr.husi.resources.https
import fr.husi.resources.naive_idle_timeout
import fr.husi.resources.naive_insecure_concurrency
import fr.husi.resources.naive_insecure_concurrency_summary
import fr.husi.resources.naive_tunnel_timeout
import fr.husi.resources.nfc
import fr.husi.resources.not_set
import fr.husi.resources.password_opt
import fr.husi.resources.person
import fr.husi.resources.profile_config
import fr.husi.resources.profile_name
import fr.husi.resources.protocol
import fr.husi.resources.proxy_cat
import fr.husi.resources.router
import fr.husi.resources.search
import fr.husi.resources.security
import fr.husi.resources.server_address
import fr.husi.resources.server_port
import fr.husi.resources.sni
import fr.husi.resources.speed
import fr.husi.resources.timelapse
import fr.husi.resources.traffic
import fr.husi.resources.tuic_congestion_controller
import fr.husi.resources.udp_over_tcp
import fr.husi.resources.username_opt
import fr.husi.ui.NavRoutes
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource

@Composable
fun NaiveSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: NaiveSettingsViewModel = profileEditorViewModel(
        profileId = profileId,
        isSubscription = isSubscription,
    ) {
        NaiveSettingsViewModel()
    }

    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, _ ->
        naiveSettings(uiState as NaiveUiState, viewModel)
    }
}

private fun LazyListScope.naiveSettings(
    uiState: NaiveUiState,
    viewModel: NaiveSettingsViewModel,
) {
    val protos = listOf("https", "quic")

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
                    MaskedIcon(Res.drawable.router, color = IconMaskColors.IconCyan)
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
            )
        }
        item("protocol", PreferenceType.LIST) {
            ListPreference(
                value = uiState.proto,
                values = protos,
                onValueChange = { viewModel.setProto(it) },
                title = { Text(stringResource(Res.string.protocol)) },
                icon = {
                    MaskedIcon(Res.drawable.https, IconMaskColors.IconLightGreen)
                },
                summary = { Text(contentOrUnset(uiState.proto)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
            )
        }
        item("quic_congestion_control", PreferenceType.LIST) {
            ListPreference(
                value = uiState.quicCongestionControl,
                values = congestionControlsWithEmpty,
                onValueChange = { viewModel.setQuicCongestionControl(it) },
                title = { Text(stringResource(Res.string.tuic_congestion_controller)) },
                enabled = uiState.proto == "quic",
                icon = {
                    MaskedIcon(Res.drawable.traffic, IconMaskColors.IconLavender)
                },
                summary = { Text(contentOrUnset(uiState.quicCongestionControl)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
            )
        }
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
        item("extra_headers", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.extraHeaders,
                onValueChange = { viewModel.setExtraHeaders(it) },
                title = { Text(stringResource(Res.string.extra_headers)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.code, IconMaskColors.IconLightYellow)
                },
                summary = { Text(contentOrUnset(uiState.extraHeaders)) },
                valueToText = { it },
                textField = { state, onOk ->
                    HostTextField(state, onOk)
                },
            )
        }
        item("insecure_concurrency", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.insecureConcurrency,
                onValueChange = { viewModel.setInsecureConcurrency(it) },
                title = { Text(stringResource(Res.string.naive_insecure_concurrency)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.speed, IconMaskColors.IconCoral, IconMaskShapes.risk())
                },
                summary = {
                    val text = if (uiState.insecureConcurrency == 0) {
                        stringResource(Res.string.not_set)
                    } else {
                        uiState.insecureConcurrency.toString()
                    }
                    Text(text)
                },
                textField = { state, onOk ->
                    Column {
                        Text(
                            text = stringResource(Res.string.naive_insecure_concurrency_summary),
                            modifier = Modifier.padding(16.dp),
                        )

                        UIntegerTextField(state, onOk)
                    }
                },
            )
        }
        item("tunnel_timeout", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.tunnelTimeout,
                onValueChange = { viewModel.setTunnelTimeout(it) },
                title = { Text(stringResource(Res.string.naive_tunnel_timeout)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.timelapse, IconMaskColors.IconWarmGray)
                },
                summary = {
                    val text = if (uiState.tunnelTimeout == 0) {
                        stringResource(Res.string.not_set)
                    } else {
                        uiState.tunnelTimeout.toString()
                    }
                    Text(text)
                },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("idle_timeout", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.idleTimeout,
                onValueChange = { viewModel.setIdleTimeout(it) },
                title = { Text(stringResource(Res.string.naive_idle_timeout)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.timelapse, IconMaskColors.IconWarmGray)
                },
                summary = {
                    val text = if (uiState.idleTimeout == 0) {
                        stringResource(Res.string.not_set)
                    } else {
                        uiState.idleTimeout.toString()
                    }
                    Text(text)
                },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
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
                icon = { Spacer(Modifier.size(24.dp)) },
            )
        }
        item("disable_post_quantum", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.noPostQuantum,
                onValueChange = { viewModel.setNoPostQuantum(it) },
                title = { Text(stringResource(Res.string.disable_post_quantum)) },
                icon = {
                    MaskedIcon(Res.drawable.grain, IconMaskColors.IconWarmGray)
                },
            )
        }
    }

    item("category_ech", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.ech)) })
    }
    preferenceGroup {
        item("ech", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.enableEch,
                onValueChange = { viewModel.setEnableEch(it) },
                title = { Text(stringResource(Res.string.enable)) },
                icon = {
                    MaskedIcon(Res.drawable.security, IconMaskColors.IconCoral, IconMaskShapes.risk())
                },
            )
        }
        item("ech_config", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.echConfig,
                onValueChange = { viewModel.setEchConfig(it) },
                title = { Text(stringResource(Res.string.ech_config)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.nfc, IconMaskColors.IconCyan, IconMaskShapes.credential())
                },
                enabled = uiState.enableEch,
                summary = { Text(contentOrUnset(uiState.echConfig)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("ech_query_server_name", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.echQueryServerName,
                onValueChange = { viewModel.setEchQueryServerName(it) },
                title = { Text(stringResource(Res.string.ech_query_server_name)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.search, IconMaskColors.IconLightPink)
                },
                enabled = uiState.enableEch,
                summary = { Text(contentOrUnset(uiState.echQueryServerName)) },
                valueToText = { it },
            )
        }
    }
}
