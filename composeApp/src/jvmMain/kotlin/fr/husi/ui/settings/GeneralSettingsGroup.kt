package fr.husi.ui.settings

import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import fr.husi.Key
import fr.husi.bg.BackendState
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.SliderPreference
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.material3.Text
import fr.husi.database.DataStore
import fr.husi.ktx.contentOrUnset
import fr.husi.ktx.intListN
import fr.husi.ktx.runOnIoDispatcher
import fr.husi.logLevelString
import fr.husi.repository.LocalRepository
import fr.husi.resources.Res
import fr.husi.resources.allow_apps_bypass_vpn
import fr.husi.resources.always_show_address
import fr.husi.resources.always_show_address_sum
import fr.husi.resources.blurred_address
import fr.husi.resources.bug_report
import fr.husi.resources.center_focus_weak
import fr.husi.resources.description
import fr.husi.resources.developer_board
import fr.husi.resources.developer_mode
import fr.husi.resources.insecure_warn
import fr.husi.resources.log_level
import fr.husi.resources.max_log_line
import fr.husi.resources.mtu
import fr.husi.resources.profile_traffic_statistics
import fr.husi.resources.profile_traffic_statistics_summary
import fr.husi.resources.public_icon
import fr.husi.resources.security
import fr.husi.resources.service_mode
import fr.husi.resources.service_mode_proxy
import fr.husi.resources.service_mode_vpn
import fr.husi.resources.show_direct_speed
import fr.husi.resources.show_direct_speed_sum
import fr.husi.resources.speed
import fr.husi.resources.traffic
import fr.husi.resources.transform
import fr.husi.resources.transgender
import fr.husi.ui.autoConnectPreference
import fr.husi.ui.meteredNetworkPreference
import fr.husi.ui.platformGeneralOptions
import fr.husi.ui.platformSecurityOptions
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal fun PreferenceGroupScope.generalSettingsGroup(
    repository: LocalRepository,
    appTheme: Int,
    nightTheme: Int,
    appLanguage: String,
    extraColors: List<Color>,
    applyNightMode: (Int) -> Unit,
    onAppLanguageChange: (String) -> Unit,
    debugListenEnabled: Boolean,
    needReload: () -> Unit,
    needRestart: () -> Unit,
    showMessage: (String) -> Unit,
) {
    autoConnectPreference(showMessage = showMessage)

    appearanceSettingsGroup(
        appTheme = appTheme,
        onAppThemeChange = { runOnIoDispatcher { DataStore.appTheme.set(it) } },
        extraColors = extraColors,
        nightTheme = nightTheme,
        onNightThemeChange = {
            runOnIoDispatcher { DataStore.nightTheme.set(it) }
            applyNightMode(it)
        },
        appLanguage = appLanguage,
        onAppLanguageChange = onAppLanguageChange,
    )

    fun serviceModeText(mode: String): StringResource = when (mode) {
        Key.MODE_VPN -> Res.string.service_mode_vpn
        Key.MODE_PROXY -> Res.string.service_mode_proxy
        else -> Res.string.service_mode_vpn
    }

    item(DataStore.serviceMode.key, PreferenceType.LIST) {
        val serviceModeValue by DataStore.serviceMode.collectAsStateWithLifecycle()
        ListPreference(
            value = serviceModeValue,
            onValueChange = { mode ->
                runOnIoDispatcher {
                    if (DataStore.serviceMode.get() == mode) return@runOnIoDispatcher
                    DataStore.serviceMode.set(mode)
                    if (BackendState.status.value.state.canStop) {
                        repository.reloadService()
                    }
                }
            },
            values = listOf(Key.MODE_VPN, Key.MODE_PROXY),
            title = { Text(stringResource(Res.string.service_mode)) },
            icon = {
                MaskedIcon(
                    Res.drawable.developer_mode,
                    color = IconMaskColors.IconLightBlue,
                )
            },
            summary = { Text(stringResource(serviceModeText(serviceModeValue))) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(stringResource(serviceModeText(it))) },
        )
    }

    item(DataStore.mtu.key, PreferenceType.TEXT_FIELD) {
        val mtuValue by DataStore.mtu.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = mtuValue,
            onValueChange = {
                runOnIoDispatcher {
                    DataStore.mtu.set(it)
                    needReload()
                }
            },
            title = { Text(stringResource(Res.string.mtu)) },
            textToValue = { it.toIntOrNull() ?: 9000 },
            icon = {
                MaskedIcon(
                    Res.drawable.public_icon,
                    color = IconMaskColors.IconLightYellow,
                )
            },
            summary = { Text(mtuValue.toString()) },
            valueToText = { it.toString() },
        )
    }

    item(DataStore.allowAppsBypassVpn.key, PreferenceType.SWITCH) {
        val bypassValue by DataStore.allowAppsBypassVpn.collectAsStateWithLifecycle()
        SwitchPreference(
            value = bypassValue,
            onValueChange = {
                runOnIoDispatcher {
                    DataStore.allowAppsBypassVpn.set(it)
                    needReload()
                }
            },
            title = { Text(stringResource(Res.string.allow_apps_bypass_vpn)) },
            icon = {
                MaskedIcon(Res.drawable.transform, color = IconMaskColors.IconCyan)
            },
        )
    }

    platformGeneralOptions(needReload)

    item(DataStore.speedInterval.key, PreferenceType.LIST) {
        val speedIntervalValue by DataStore.speedInterval.collectAsStateWithLifecycle()
        SpeedIntervalPreference(
            value = speedIntervalValue,
            onValueChange = { runOnIoDispatcher { DataStore.speedInterval.set(it) } },
        )
    }

    item(DataStore.profileTrafficStatistics.key, PreferenceType.SWITCH) {
        val speedIntervalValue by DataStore.speedInterval.collectAsStateWithLifecycle()
        val profileTrafficStatisticsValue by DataStore.profileTrafficStatistics.collectAsStateWithLifecycle()
        SwitchPreference(
            value = profileTrafficStatisticsValue,
            onValueChange = { runOnIoDispatcher { DataStore.profileTrafficStatistics.set(it) } },
            title = { Text(stringResource(Res.string.profile_traffic_statistics)) },
            icon = {
                MaskedIcon(
                    Res.drawable.traffic,
                    color = IconMaskColors.IconLightYellow,
                )
            },
            summary = { Text(stringResource(Res.string.profile_traffic_statistics_summary)) },
            enabled = speedIntervalValue != 0,
        )
    }

    item(DataStore.showDirectSpeed.key, PreferenceType.SWITCH) {
        val speedIntervalValue by DataStore.speedInterval.collectAsStateWithLifecycle()
        val showDirectSpeedValue by DataStore.showDirectSpeed.collectAsStateWithLifecycle()
        SwitchPreference(
            value = showDirectSpeedValue,
            onValueChange = { runOnIoDispatcher { DataStore.showDirectSpeed.set(it) } },
            title = { Text(stringResource(Res.string.show_direct_speed)) },
            icon = {
                MaskedIcon(Res.drawable.speed, color = IconMaskColors.IconLightPink)
            },
            summary = { Text(stringResource(Res.string.show_direct_speed_sum)) },
            enabled = speedIntervalValue != 0,
        )
    }

    item(DataStore.alwaysShowAddress.key, PreferenceType.SWITCH) {
        val alwaysShowAddressValue by DataStore.alwaysShowAddress.collectAsStateWithLifecycle()
        SwitchPreference(
            value = alwaysShowAddressValue,
            onValueChange = { runOnIoDispatcher { DataStore.alwaysShowAddress.set(it) } },
            title = { Text(stringResource(Res.string.always_show_address)) },
            icon = {
                MaskedIcon(
                    Res.drawable.center_focus_weak,
                    color = IconMaskColors.IconCoral,
                )
            },
            summary = { Text(stringResource(Res.string.always_show_address_sum)) },
        )
    }

    item(DataStore.blurredAddress.key, PreferenceType.SWITCH) {
        val alwaysShowAddressValue by DataStore.alwaysShowAddress.collectAsStateWithLifecycle()
        val blurredAddressValue by DataStore.blurredAddress.collectAsStateWithLifecycle()
        SwitchPreference(
            value = blurredAddressValue,
            onValueChange = { runOnIoDispatcher { DataStore.blurredAddress.set(it) } },
            title = { Text(stringResource(Res.string.blurred_address)) },
            icon = {
                MaskedIcon(
                    Res.drawable.transgender,
                    color = IconMaskColors.IconLavender,
                )
            },
            enabled = alwaysShowAddressValue,
        )
    }

    item(DataStore.securityAdvisory.key, PreferenceType.SWITCH) {
        val securityAdvisoryValue by DataStore.securityAdvisory.collectAsStateWithLifecycle()
        SwitchPreference(
            value = securityAdvisoryValue,
            onValueChange = { runOnIoDispatcher { DataStore.securityAdvisory.set(it) } },
            title = { Text(stringResource(Res.string.insecure_warn)) },
            icon = {
                MaskedIcon(
                    Res.drawable.security,
                    color = IconMaskColors.IconCoral,
                    shape = IconMaskShapes.risk(),
                )
            },
        )
    }

    platformSecurityOptions()
    meteredNetworkPreference(needReload)

    item(DataStore.logLevel.key, PreferenceType.LIST) {
        val logLevelValue by DataStore.logLevel.collectAsStateWithLifecycle()
        ListPreference(
            value = logLevelValue,
            onValueChange = {
                runOnIoDispatcher {
                    DataStore.logLevel.set(it)
                    needRestart()
                }
            },
            values = intListN(7),
            title = { Text(stringResource(Res.string.log_level)) },
            icon = {
                MaskedIcon(
                    Res.drawable.bug_report,
                    color = IconMaskColors.IconLightYellow,
                )
            },
            summary = { Text(logLevelString(logLevelValue)) },
            type = ListPreferenceType.ALERT_DIALOG,
            valueToText = { AnnotatedString(logLevelString(it)) },
        )
    }

    item(DataStore.logMaxLine.key, PreferenceType.SLIDER) {
        val maxLogLineValue by DataStore.logMaxLine.collectAsStateWithLifecycle()
        val sliderState = rememberSliderState(
            value = maxLogLineValue.toFloat(),
            steps = 128,
            1024f..1024f * 64f,
        )
        SliderPreference(
            value = maxLogLineValue.toFloat(),
            onValueChange = { runOnIoDispatcher { DataStore.logMaxLine.set(it.toInt()) } },
            title = { Text(stringResource(Res.string.max_log_line)) },
            icon = {
                MaskedIcon(
                    Res.drawable.description,
                    color = IconMaskColors.IconWarmGray,
                )
            },
            valueText = { Text(sliderState.value.toInt().toString()) },
            sliderState = sliderState,
        )
    }

    item(DataStore.logTerminalMode.key, PreferenceType.SWITCH) {
        val logTerminalModeValue by DataStore.logTerminalMode.collectAsStateWithLifecycle()
        LogTerminalModePreference(
            value = logTerminalModeValue,
            onValueChange = { runOnIoDispatcher { DataStore.logTerminalMode.set(it) } },
        )
    }

    if (debugListenEnabled) {
        item(DataStore.debugListen.key, PreferenceType.TEXT_FIELD) {
            val debugListenValue by DataStore.debugListen.collectAsStateWithLifecycle()
            TextFieldPreference(
                value = debugListenValue,
                onValueChange = {
                    runOnIoDispatcher {
                        DataStore.debugListen.set(it)
                        needReload()
                    }
                },
                title = { Text("pprof listen") },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.developer_board,
                        color = IconMaskColors.IconCoral,
                        shape = IconMaskShapes.risk(),
                    )
                },
                summary = { Text(contentOrUnset(debugListenValue)) },
                valueToText = { it },
            )
        }
    }
}
