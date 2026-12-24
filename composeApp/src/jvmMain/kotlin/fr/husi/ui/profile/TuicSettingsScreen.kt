package fr.husi.ui.profile

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import fr.husi.compose.DurationTextField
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
import fr.husi.resources.add_road
import fr.husi.resources.allow_insecure
import fr.husi.resources.alpn
import fr.husi.resources.block
import fr.husi.resources.cert_public_key_sha256
import fr.husi.resources.certificate_sha256
import fr.husi.resources.certificates
import fr.husi.resources.client_certificate
import fr.husi.resources.client_key
import fr.husi.resources.compare_arrows
import fr.husi.resources.copyright
import fr.husi.resources.directions_boat
import fr.husi.resources.ech
import fr.husi.resources.ech_config
import fr.husi.resources.ech_query_server_name
import fr.husi.resources.emoji_symbols
import fr.husi.resources.enable
import fr.husi.resources.encrypted
import fr.husi.resources.flight_takeoff
import fr.husi.resources.lock
import fr.husi.resources.lock_open
import fr.husi.resources.multiple_stop
import fr.husi.resources.mutual_tls
import fr.husi.resources.nfc
import fr.husi.resources.not_set
import fr.husi.resources.person
import fr.husi.resources.profile_config
import fr.husi.resources.profile_name
import fr.husi.resources.proxy_cat
import fr.husi.resources.quic
import fr.husi.resources.quic_connection_receive_window
import fr.husi.resources.quic_disable_path_mtu_discovery
import fr.husi.resources.quic_idle_timeout
import fr.husi.resources.quic_initial_packet_size
import fr.husi.resources.quic_keep_alive_period
import fr.husi.resources.quic_max_concurrent_streams
import fr.husi.resources.quic_stream_receive_window
import fr.husi.resources.router
import fr.husi.resources.search
import fr.husi.resources.security
import fr.husi.resources.server_address
import fr.husi.resources.server_port
import fr.husi.resources.sni
import fr.husi.resources.texture
import fr.husi.resources.timelapse
import fr.husi.resources.toc
import fr.husi.resources.transform
import fr.husi.resources.tuic_congestion_controller
import fr.husi.resources.tuic_disable_sni
import fr.husi.resources.tuic_reduce_rtt
import fr.husi.resources.tuic_udp_relay_mode
import fr.husi.resources.uuid
import fr.husi.resources.vpn_key
import fr.husi.resources.wb_sunny
import fr.husi.ui.NavRoutes
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource

@Composable
fun TuicSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: TuicSettingsViewModel = profileEditorViewModel(
        profileId = profileId,
        isSubscription = isSubscription,
    ) {
        TuicSettingsViewModel()
    }

    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, _ ->
        tuicSettings(uiState as TuicUiState, viewModel)
    }
}

private fun LazyListScope.tuicSettings(
    uiState: TuicUiState,
    viewModel: TuicSettingsViewModel,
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
        item("uuid", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.uuid,
                onValueChange = { viewModel.setUuid(it) },
                title = { Text(stringResource(Res.string.uuid)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.person, color = IconMaskColors.IconCyan)
                },
                summary = { Text(contentOrUnset(uiState.uuid)) },
                valueToText = { it },
            )
        }
        item("token", PreferenceType.TEXT_FIELD) {
            PasswordPreference(
                value = uiState.token,
                onValueChange = { viewModel.setToken(it) },
            )
        }
        item("alpn", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.alpn,
                onValueChange = { viewModel.setAlpn(it) },
                title = { Text(stringResource(Res.string.alpn)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.toc, color = IconMaskColors.IconLightBlue)
                },
                summary = { Text(contentOrUnset(uiState.alpn)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("certificates", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.certificates,
                onValueChange = { viewModel.setCertificates(it) },
                title = { Text(stringResource(Res.string.certificates)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.vpn_key,
                        color = IconMaskColors.IconLightOrange,
                        shape = IconMaskShapes.credential(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.certificates)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("certificate_sha256", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.certificateSha256,
                onValueChange = { viewModel.setCertificateSha256(it) },
                title = { Text(stringResource(Res.string.certificate_sha256)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.encrypted,
                        color = IconMaskColors.IconLightGreen,
                        shape = IconMaskShapes.credential(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.certificateSha256)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("cert_public_key_sha256", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.certPublicKeySha256,
                onValueChange = { viewModel.setCertPublicKeySha256(it) },
                title = { Text(stringResource(Res.string.cert_public_key_sha256)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.wb_sunny, IconMaskColors.IconLightYellow)
                },
                summary = { Text(contentOrUnset(uiState.certPublicKeySha256)) },
                valueToText = { it },
            )
        }
        item("udp_relay_mode", PreferenceType.LIST) {
            ListPreference(
                value = uiState.udpRelayMode,
                values = listOf("native", "quic", "UDP over Stream"),
                onValueChange = { viewModel.setUdpRelayMode(it) },
                title = { Text(stringResource(Res.string.tuic_udp_relay_mode)) },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.add_road,
                        color = IconMaskColors.IconLightGreen,
                        shape = IconMaskShapes.route(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.udpRelayMode)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
            )
        }
        item("congestion_controller", PreferenceType.LIST) {
            ListPreference(
                value = uiState.congestionController,
                values = congestionControls,
                onValueChange = { viewModel.setCongestionController(it) },
                title = { Text(stringResource(Res.string.tuic_congestion_controller)) },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.compare_arrows,
                        color = IconMaskColors.IconLightGreen,
                    )
                },
                summary = { Text(contentOrUnset(uiState.congestionController)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
            )
        }
        item("disable_sni", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.disableSNI,
                onValueChange = { viewModel.setDisableSNI(it) },
                title = { Text(stringResource(Res.string.tuic_disable_sni)) },
                icon = {
                    MaskedIcon(Res.drawable.block, color = IconMaskColors.IconWarmGray)
                },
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
        item("zero_rtt", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.zeroRTT,
                onValueChange = { viewModel.setZeroRTT(it) },
                title = { Text(stringResource(Res.string.tuic_reduce_rtt)) },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.flight_takeoff,
                        color = IconMaskColors.IconCoral,
                    )
                },
            )
        }
        item("allow_insecure", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.allowInsecure,
                onValueChange = { viewModel.setAllowInsecure(it) },
                title = { Text(stringResource(Res.string.allow_insecure)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.lock_open,
                        color = IconMaskColors.IconCoral,
                        shape = IconMaskShapes.risk(),
                    )
                },
            )
        }
    }

    item("category_quic", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.quic)) })
    }
    preferenceGroup {
        item("stream_receive_window", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.streamReceiveWindow,
                onValueChange = { viewModel.setStreamReceiveWindow(it) },
                title = { Text(stringResource(Res.string.quic_stream_receive_window)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.texture, IconMaskColors.IconWarmGray)
                },
                summary = {
                    val text = if (uiState.streamReceiveWindow == 0) {
                        stringResource(Res.string.not_set)
                    } else {
                        uiState.streamReceiveWindow.toString()
                    }
                    Text(text)
                },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("connection_receive_window", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.connectionReceiveWindow,
                onValueChange = { viewModel.setConnectionReceiveWindow(it) },
                title = { Text(stringResource(Res.string.quic_connection_receive_window)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.transform, IconMaskColors.IconWarmGray)
                },
                summary = {
                    val text = if (uiState.connectionReceiveWindow == 0) {
                        stringResource(Res.string.not_set)
                    } else {
                        uiState.connectionReceiveWindow.toString()
                    }
                    Text(text)
                },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("disable_path_mtu_discovery", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.disablePathMtuDiscovery,
                onValueChange = { viewModel.setDisablePathMtuDiscovery(it) },
                title = { Text(stringResource(Res.string.quic_disable_path_mtu_discovery)) },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.multiple_stop,
                        color = IconMaskColors.IconLightYellow,
                        shape = IconMaskShapes.route(),
                    )
                },
            )
        }
        item("idle_timeout", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.idleTimeout,
                onValueChange = { viewModel.setIdleTimeout(it) },
                title = { Text(stringResource(Res.string.quic_idle_timeout)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.timelapse, IconMaskColors.IconWarmGray)
                },
                summary = { Text(contentOrUnset(uiState.idleTimeout)) },
                valueToText = { it },
                textField = { state, onOk ->
                    DurationTextField(state, onOk)
                },
            )
        }
        item("keep_alive_period", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.keepAlivePeriod,
                onValueChange = { viewModel.setKeepAlivePeriod(it) },
                title = { Text(stringResource(Res.string.quic_keep_alive_period)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.timelapse, IconMaskColors.IconWarmGray)
                },
                summary = { Text(contentOrUnset(uiState.keepAlivePeriod)) },
                valueToText = { it },
                textField = { state, onOk ->
                    DurationTextField(state, onOk)
                },
            )
        }
        item("max_concurrent_streams", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.maxConcurrentStreams,
                onValueChange = { viewModel.setMaxConcurrentStreams(it) },
                title = { Text(stringResource(Res.string.quic_max_concurrent_streams)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.transform, IconMaskColors.IconWarmGray)
                },
                summary = {
                    val text = if (uiState.maxConcurrentStreams == 0) {
                        stringResource(Res.string.not_set)
                    } else {
                        uiState.maxConcurrentStreams.toString()
                    }
                    Text(text)
                },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("initial_packet_size", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.initialPacketSize,
                onValueChange = { viewModel.setInitialPacketSize(it) },
                title = { Text(stringResource(Res.string.quic_initial_packet_size)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.texture, IconMaskColors.IconWarmGray)
                },
                summary = {
                    val text = if (uiState.initialPacketSize == 0) {
                        stringResource(Res.string.not_set)
                    } else {
                        uiState.initialPacketSize.toString()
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

    item("category_ech", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.ech)) })
    }
    preferenceGroup {
        item("ech", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.ech,
                onValueChange = { viewModel.setEch(it) },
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
                    MaskedIcon(Res.drawable.nfc, IconMaskColors.IconCoral, IconMaskShapes.risk())
                },
                enabled = uiState.ech,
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
                    MaskedIcon(
                        resource = Res.drawable.search,
                        color = IconMaskColors.IconLightYellow,
                        shape = IconMaskShapes.credential(),
                    )
                },
                enabled = uiState.ech,
                summary = { Text(contentOrUnset(uiState.echQueryServerName)) },
                valueToText = { it },
            )
        }
    }

    item("category_mtls", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.mutual_tls)) })
    }
    preferenceGroup {
        item("client_cert", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.clientCert,
                onValueChange = { viewModel.setClientCert(it) },
                title = { Text(stringResource(Res.string.client_certificate)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.lock,
                        color = IconMaskColors.IconCyan,
                        shape = IconMaskShapes.credential(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.clientCert)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("client_key", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.clientKey,
                onValueChange = { viewModel.setClientKey(it) },
                title = { Text(stringResource(Res.string.client_key)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.vpn_key,
                        color = IconMaskColors.IconCyan,
                        shape = IconMaskShapes.credential(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.clientKey)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
    }
}
