@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtLeast
import fr.husi.compose.DurationTextField
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.SliderPreference
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.ValidatedTextField
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.fmt.shadowquic.ShadowQUICBean
import fr.husi.fmt.shadowquic.ShadowQUICFecDirection
import fr.husi.fmt.shadowquic.ShadowQUICFecMode
import fr.husi.fmt.shadowquic.findInvalidSunnyQUICExtraPathLine
import fr.husi.fmt.shadowquic.parseSunnyQUICExtraPaths
import fr.husi.ktx.contentOrUnset
import fr.husi.ktx.parseGoDuration
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.action_shadowquic
import fr.husi.resources.action_sunnyquic
import fr.husi.resources.alpn
import fr.husi.resources.blackhole_detection
import fr.husi.resources.brightness_4
import fr.husi.resources.bug_report
import fr.husi.resources.certificates
import fr.husi.resources.compare_arrows
import fr.husi.resources.copyright
import fr.husi.resources.developer_board
import fr.husi.resources.directions_boat
import fr.husi.resources.disabled
import fr.husi.resources.download
import fr.husi.resources.emoji_symbols
import fr.husi.resources.extra_paths
import fr.husi.resources.extra_paths_hint
import fr.husi.resources.extra_paths_invalid
import fr.husi.resources.extra_paths_max
import fr.husi.resources.file_upload
import fr.husi.resources.flight_takeoff
import fr.husi.resources.grid_on
import fr.husi.resources.gso
import fr.husi.resources.initial_mtu
import fr.husi.resources.minimum_mtu
import fr.husi.resources.mtu_discovery
import fr.husi.resources.multiple_stop
import fr.husi.resources.nat
import fr.husi.resources.outbound_default
import fr.husi.resources.persistent_keepalive_interval
import fr.husi.resources.profile_config
import fr.husi.resources.profile_name
import fr.husi.resources.protocol
import fr.husi.resources.proxy_cat
import fr.husi.resources.public_icon
import fr.husi.resources.router
import fr.husi.resources.search
import fr.husi.resources.segment
import fr.husi.resources.server_address
import fr.husi.resources.server_port
import fr.husi.resources.settings
import fr.husi.resources.shadowquic_fec
import fr.husi.resources.shadowquic_fec_adaptive
import fr.husi.resources.shadowquic_fec_dimension_invalid
import fr.husi.resources.shadowquic_fec_explicit
import fr.husi.resources.shadowquic_fec_flush_timeout
import fr.husi.resources.shadowquic_fec_initial
import fr.husi.resources.shadowquic_fec_initial_summary
import fr.husi.resources.shadowquic_fec_k
import fr.husi.resources.shadowquic_fec_mode
import fr.husi.resources.shadowquic_fec_n
import fr.husi.resources.shadowquic_fec_redundancy
import fr.husi.resources.shadowquic_fec_timeout_invalid
import fr.husi.resources.shadowquic_hop_interval
import fr.husi.resources.shadowquic_hop_interval_jitter
import fr.husi.resources.sni
import fr.husi.resources.texture
import fr.husi.resources.timelapse
import fr.husi.resources.timer
import fr.husi.resources.toc
import fr.husi.resources.tuic_congestion_controller
import fr.husi.resources.tuic_reduce_rtt
import fr.husi.resources.udp_over_stream
import fr.husi.resources.upload
import fr.husi.resources.username
import fr.husi.resources.wb_sunny
import fr.husi.ui.NavRoutes
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val MIN_HOP_INTERVAL = 1.seconds
private const val DEFAULT_HOP_INTERVAL_JITTER = "30s"

@Composable
fun ShadowQUICSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: ShadowQUICSettingsViewModel = profileEditorViewModel(
        profileId = profileId,
        isSubscription = isSubscription,
    ) {
        ShadowQUICSettingsViewModel()
    }

    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, _ ->
        shadowQuicSettings(uiState as ShadowQUICUiState, viewModel)
    }
}

private fun LazyListScope.shadowQuicSettings(
    uiState: ShadowQUICUiState,
    viewModel: ShadowQUICSettingsViewModel,
) {
    val congestionControls = listOf(
        "bbr",
        "cubic",
        "new-reno",
        ShadowQUICBean.CONGESTION_CONTROL_BRUTAL,
    )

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
        fun subProtocolText(subProtocol: Int) = when (subProtocol) {
            ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC -> Res.string.action_shadowquic
            ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC -> Res.string.action_sunnyquic
            else -> error("impossible")
        }
        item("sub_protocol", PreferenceType.LIST) {
            ListPreference(
                value = uiState.subProtocol,
                values = listOf(
                    ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC,
                    ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC,
                ),
                onValueChange = { viewModel.setSubProtocol(it) },
                title = { Text(stringResource(Res.string.protocol)) },
                icon = {
                    MaskedIcon(
                        if (uiState.subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC) {
                            Res.drawable.brightness_4
                        } else {
                            Res.drawable.wb_sunny
                        },
                    )
                },
                summary = { Text(stringResource(subProtocolText(uiState.subProtocol))) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(stringResource(subProtocolText(it))) },
            )
        }
        if (uiState.subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC) {
            item("hop_interval", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.hopInterval,
                    onValueChange = { viewModel.setHopInterval(it) },
                    title = { Text(stringResource(Res.string.shadowquic_hop_interval)) },
                    textToValue = { parseOptionalHopDuration(it, MIN_HOP_INTERVAL) },
                    icon = {
                        MaskedIcon(Res.drawable.timelapse, IconMaskColors.IconLightOrange)
                    },
                    summary = {
                        Text(uiState.hopInterval.ifBlank { stringResource(Res.string.disabled) })
                    },
                    textField = { state, onOk ->
                        DurationTextField(state, onOk, minimum = MIN_HOP_INTERVAL)
                    },
                )
            }
            item("hop_interval_jitter", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.hopIntervalJitter,
                    onValueChange = { viewModel.setHopIntervalJitter(it) },
                    title = { Text(stringResource(Res.string.shadowquic_hop_interval_jitter)) },
                    textToValue = { parseOptionalHopDuration(it, Duration.ZERO) },
                    enabled = uiState.hopInterval.isNotBlank(),
                    icon = {
                        MaskedIcon(Res.drawable.timer, IconMaskColors.IconLightOrange)
                    },
                    summary = { Text(uiState.hopIntervalJitter.ifBlank { DEFAULT_HOP_INTERVAL_JITTER }) },
                    textField = { state, onOk ->
                        DurationTextField(state, onOk, minimum = Duration.ZERO)
                    },
                )
            }
        }
        item("username", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.username,
                onValueChange = { viewModel.setUsername(it) },
                title = { Text(stringResource(Res.string.username)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.texture, color = IconMaskColors.IconCyan)
                },
                summary = { Text(contentOrUnset(uiState.username)) },
                valueToText = { it },
            )
        }
        item("password", PreferenceType.TEXT_FIELD) {
            PasswordPreference(
                value = uiState.password,
                onValueChange = { viewModel.setPassword(it) },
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
            )
        }
        item("congestion_control", PreferenceType.LIST) {
            ListPreference(
                value = uiState.congestionControl,
                values = congestionControls,
                onValueChange = { viewModel.setCongestionControl(it) },
                title = { Text(stringResource(Res.string.tuic_congestion_controller)) },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.compare_arrows,
                        color = IconMaskColors.IconLightGreen,
                    )
                },
                summary = { Text(uiState.congestionControl) },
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
        item("zero_rtt", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.zeroRTT,
                onValueChange = { viewModel.setZeroRTT(it) },
                title = { Text(stringResource(Res.string.tuic_reduce_rtt)) },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.flight_takeoff,
                        color = IconMaskColors.IconCoral,
                        shape = IconMaskShapes.risk(),
                    )
                },
            )
        }
        item("initial_mtu", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.initialMtu,
                onValueChange = { viewModel.setInitialMtu(it) },
                title = { Text(stringResource(Res.string.initial_mtu)) },
                textToValue = { it.toIntOrNull() ?: 1300 },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.public_icon,
                        color = IconMaskColors.IconWarmGray,
                    )
                },
                summary = { Text(contentOrUnset(uiState.initialMtu)) },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("min_mtu", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.minMtu,
                onValueChange = { viewModel.setMinMtu(it) },
                title = { Text(stringResource(Res.string.minimum_mtu)) },
                textToValue = { it.toIntOrNull() ?: 1290 },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.developer_board,
                        color = IconMaskColors.IconLightBlue,
                    )
                },
                summary = { Text(contentOrUnset(uiState.minMtu)) },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("udp_over_stream", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.udpOverStream,
                onValueChange = { viewModel.setUdpOverStream(it) },
                title = { Text(stringResource(Res.string.udp_over_stream)) },
                icon = {
                    MaskedIcon(Res.drawable.nat, IconMaskColors.IconLightPink, IconMaskShapes.route())
                },
            )
        }
        item("gso", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.gso,
                onValueChange = { viewModel.setGso(it) },
                title = { Text(stringResource(Res.string.gso)) },
                icon = {
                    MaskedIcon(Res.drawable.segment, IconMaskColors.IconWarmGray)
                },
            )
        }
        item("keep_alive_interval", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.keepAliveInterval,
                onValueChange = { viewModel.setKeepAliveInterval(it) },
                title = { Text(stringResource(Res.string.persistent_keepalive_interval)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.timer, IconMaskColors.IconLightPink)
                },
                summary = { Text(contentOrUnset(uiState.keepAliveInterval)) },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("mtu_discovery", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.mtuDiscovery,
                onValueChange = { viewModel.setMtuDiscovery(it) },
                title = { Text(stringResource(Res.string.mtu_discovery)) },
                icon = {
                    MaskedIcon(Res.drawable.search, IconMaskColors.IconLightBlue)
                },
            )
        }
        if (uiState.subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC) {
            item("blackhole_detection", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = uiState.blackholeDetection,
                    onValueChange = { viewModel.setBlackholeDetection(it) },
                    title = { Text(stringResource(Res.string.blackhole_detection)) },
                    enabled = uiState.mtuDiscovery,
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.bug_report,
                            color = IconMaskColors.IconLavender,
                            shape = IconMaskShapes.route(),
                        )
                    },
                )
            }
        }
    }

    if (uiState.subProtocol == ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC) {
        item("category_fec", PreferenceType.CATEGORY) {
            PreferenceCategory(text = { Text(stringResource(Res.string.shadowquic_fec)) })
        }
        preferenceGroup {
            fecGroup(FecSide.TX, uiState.fecTx, viewModel)
        }
        preferenceGroup {
            fecGroup(FecSide.RX, uiState.fecRx, viewModel)
        }
    }

    if (uiState.subProtocol == ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC) {
        preferenceGroup {
            item("extra_paths", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.extraPaths,
                    onValueChange = { viewModel.setExtraPaths(it) },
                    title = { Text(stringResource(Res.string.extra_paths)) },
                    textToValue = ::parseOptionalExtraPaths,
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.grid_on,
                            color = IconMaskColors.IconLightYellow,
                            shape = IconMaskShapes.risk(),
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.extraPaths)) },
                    valueToText = { it },
                    textField = { state, onOk ->
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = stringResource(Res.string.extra_paths_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            ValidatedTextField(
                                state = state,
                                onOk = onOk,
                                singleLine = false,
                                validator = { text ->
                                    findInvalidSunnyQUICExtraPathLine(text)?.let { line ->
                                        resolveRepository().getString(Res.string.extra_paths_invalid, line)
                                    }
                                },
                            )
                        }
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
                            resource = Res.drawable.copyright,
                            color = IconMaskColors.IconCyan,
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
            item("max_paths", PreferenceType.SLIDER) {
                val maxPathsFloat = uiState.maxPaths.toFloat()
                val currentPathCount = parseSunnyQUICExtraPaths(uiState.extraPaths).size
                val sliderState = rememberSliderState(
                    value = maxPathsFloat,
                    steps = currentPathCount.fastCoerceAtLeast(1) - 1,
                    0f..currentPathCount.toFloat(),
                )
                SliderPreference(
                    value = maxPathsFloat,
                    onValueChange = { viewModel.setMaxPaths(it.roundToInt()) },
                    sliderState = sliderState,
                    title = { Text(stringResource(Res.string.extra_paths_max)) },
                    enabled = currentPathCount > 0,
                    icon = {
                        MaskedIcon(
                            Res.drawable.multiple_stop,
                            color = IconMaskColors.IconCyan,
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.maxPaths)) },
                    valueText = { Text(sliderState.value.roundToInt().toString()) },
                )
            }
        }
    }
}

private fun parseOptionalHopDuration(text: String, minimum: Duration): String? {
    if (text.isBlank()) return ""
    val duration = runCatching { parseGoDuration(text) }.getOrNull() ?: return null
    return text.takeIf { duration >= minimum }
}

private fun parseOptionalExtraPaths(text: String): String? {
    if (text.isBlank()) return ""
    if (findInvalidSunnyQUICExtraPathLine(text) != null) {
        return null
    }
    return text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
}

private fun PreferenceGroupScope.fecGroup(
    side: FecSide,
    direction: ShadowQUICFecDirection?,
    viewModel: ShadowQUICSettingsViewModel,
) {
    val upload = side == FecSide.TX
    val prefix = if (upload) "fec_tx" else "fec_rx"
    item("${prefix}_enabled", PreferenceType.SWITCH) {
        SwitchPreference(
            value = direction != null,
            onValueChange = { viewModel.setFecEnabled(side, it) },
            title = { Text(stringResource(if (upload) Res.string.upload else Res.string.download)) },
            icon = {
                MaskedIcon(
                    if (upload) Res.drawable.file_upload else Res.drawable.download,
                    color = IconMaskColors.IconCyan,
                )
            },
        )
    }
    if (direction != null) {
        item("${prefix}_initial", PreferenceType.SWITCH) {
            SwitchPreference(
                value = direction.initial,
                onValueChange = { viewModel.setFecInitial(side, it) },
                title = { Text(stringResource(Res.string.shadowquic_fec_initial)) },
                summary = { Text(stringResource(Res.string.shadowquic_fec_initial_summary)) },
                icon = { MaskedIcon(Res.drawable.flight_takeoff, IconMaskColors.IconLightBlue) },
            )
        }
        item("${prefix}_adaptive", PreferenceType.SWITCH) {
            SwitchPreference(
                value = direction.adaptive,
                onValueChange = { viewModel.setFecAdaptive(side, it) },
                title = { Text(stringResource(Res.string.shadowquic_fec_adaptive)) },
                icon = { MaskedIcon(Res.drawable.compare_arrows, IconMaskColors.IconLightGreen) },
            )
        }
        item("${prefix}_mode", PreferenceType.LIST) {
            fun label(mode: ShadowQUICFecMode) = when (mode) {
                ShadowQUICFecMode.DEFAULT -> Res.string.outbound_default
                ShadowQUICFecMode.REDUNDANCY -> Res.string.shadowquic_fec_redundancy
                ShadowQUICFecMode.EXPLICIT -> Res.string.shadowquic_fec_explicit
            }
            ListPreference(
                value = direction.mode,
                values = if (direction.initial) {
                    listOf(ShadowQUICFecMode.REDUNDANCY, ShadowQUICFecMode.EXPLICIT)
                } else {
                    ShadowQUICFecMode.entries
                },
                onValueChange = { viewModel.setFecMode(side, it) },
                title = { Text(stringResource(Res.string.shadowquic_fec_mode)) },
                icon = { MaskedIcon(Res.drawable.settings, IconMaskColors.IconLavender) },
                summary = { Text(stringResource(label(direction.mode))) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(stringResource(label(it))) },
            )
        }
        if (direction.mode == ShadowQUICFecMode.REDUNDANCY) {
            item("${prefix}_redundancy", PreferenceType.SLIDER) {
                val percent = (direction.redundancy * 100).roundToInt()
                val slider = rememberSliderState(value = percent.toFloat(), steps = 0, 1f..99f)
                SliderPreference(
                    value = percent.toFloat(),
                    onValueChange = { viewModel.setFecRedundancy(side, it.roundToInt()) },
                    sliderState = slider,
                    title = { Text(stringResource(Res.string.shadowquic_fec_redundancy)) },
                    icon = { MaskedIcon(Res.drawable.segment, IconMaskColors.IconLightGreen) },
                    summary = { Text("$percent%") },
                    valueText = { Text("${slider.value.roundToInt()}%") },
                )
            }
        }
        if (direction.mode != ShadowQUICFecMode.DEFAULT) {
            item("${prefix}_n", PreferenceType.TEXT_FIELD) {
                FecDimensionPreference(
                    title = stringResource(Res.string.shadowquic_fec_n),
                    value = direction.n,
                    range = 2..255,
                    optional = !direction.initial && direction.mode == ShadowQUICFecMode.REDUNDANCY,
                    onValueChange = { viewModel.setFecN(side, it) },
                )
            }
        }
        if (direction.mode == ShadowQUICFecMode.EXPLICIT) {
            item("${prefix}_k", PreferenceType.TEXT_FIELD) {
                FecDimensionPreference(
                    title = stringResource(Res.string.shadowquic_fec_k),
                    value = direction.k,
                    range = 1 until direction.n,
                    onValueChange = { viewModel.setFecK(side, it) },
                )
            }
        }
        item("${prefix}_flush_timeout", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = direction.flushTimeout,
                onValueChange = { viewModel.setFecFlushTimeout(side, it) },
                title = { Text(stringResource(Res.string.shadowquic_fec_flush_timeout)) },
                textToValue = ::parseFecFlushTimeout,
                icon = { MaskedIcon(Res.drawable.timer, IconMaskColors.IconLightOrange) },
                summary = { Text(direction.flushTimeout.ifBlank { "10ms" }) },
                textField = { state, onOk ->
                    ValidatedTextField(state, onOk) { text ->
                        ifOrNull(parseFecFlushTimeout(text) == null) {
                            resolveRepository().getString(Res.string.shadowquic_fec_timeout_invalid)
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun FecDimensionPreference(
    title: String,
    value: Int,
    range: IntRange,
    optional: Boolean = false,
    onValueChange: (Int) -> Unit,
) {
    fun parse(text: String): Int? {
        if (optional && text.isBlank()) return 0
        return text.toIntOrNull()?.takeIf { it in range }
    }

    val unset = optional && value == 0
    TextFieldPreference(
        value = value,
        onValueChange = onValueChange,
        title = { Text(title) },
        textToValue = ::parse,
        valueToText = { if (optional && it == 0) "" else it.toString() },
        icon = { MaskedIcon(Res.drawable.grid_on, IconMaskColors.IconWarmGray) },
        summary = { Text(if (unset) ShadowQUICFecDirection.DEFAULT_N.toString() else value.toString()) },
        textField = { state, onOk ->
            ValidatedTextField(state, onOk) { text ->
                ifOrNull(parse(text) == null) {
                    resolveRepository().getString(
                        Res.string.shadowquic_fec_dimension_invalid,
                        range.first,
                        range.last,
                    )
                }
            }
        },
    )
}
