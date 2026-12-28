@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.os.LocaleListCompat
import fr.husi.LauncherIcon
import fr.husi.compose.HostTextField
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextButton
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.TwoTargetSwitchPreference
import fr.husi.compose.ValidatedTextField
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.material3.Text
import fr.husi.database.DataStore
import fr.husi.database.preference.setBlocking
import fr.husi.ktx.findActivity
import fr.husi.ktx.getColour
import fr.husi.net.isHttpEngineSupported
import fr.husi.resources.Res
import fr.husi.resources.acquire_wake_lock
import fr.husi.resources.acquire_wake_lock_summary
import fr.husi.resources.app_registration
import fr.husi.resources.append_http_proxy
import fr.husi.resources.append_http_proxy_sum
import fr.husi.resources.apps
import fr.husi.resources.auto_connect
import fr.husi.resources.auto_connect_summary
import fr.husi.resources.bolt
import fr.husi.resources.cancel
import fr.husi.resources.data_usage
import fr.husi.resources.developer_board
import fr.husi.resources.disable_process_text
import fr.husi.resources.domain
import fr.husi.resources.enable_tasker
import fr.husi.resources.enable_tasker_summary
import fr.husi.resources.format_align_left
import fr.husi.resources.hide_launcher_icon
import fr.husi.resources.hide_launcher_icon_confirm
import fr.husi.resources.hide_launcher_icon_summary
import fr.husi.resources.http_engine_allow_system_cert
import fr.husi.resources.http_engine_allow_system_cert_summary
import fr.husi.resources.http_proxy_bypass
import fr.husi.resources.https
import fr.husi.resources.keyboard_tab
import fr.husi.resources.label
import fr.husi.resources.legend_toggle
import fr.husi.resources.metered
import fr.husi.resources.metered_summary
import fr.husi.resources.ok
import fr.husi.resources.phonelink_ring
import fr.husi.resources.privacy
import fr.husi.resources.privacy_mode
import fr.husi.resources.privacy_mode_summary
import fr.husi.resources.proxied_apps
import fr.husi.resources.proxied_apps_summary
import fr.husi.resources.route_opt_bypass_lan
import fr.husi.resources.show_group_in_notification
import fr.husi.resources.update_proxy_apps_when_install
import fr.husi.resources.visibility_off
import fr.husi.resources.use_zeptun
import fr.husi.resources.use_zeptun_summary
import fr.husi.resources.vpn_session_name
import fr.husi.resources.vpn_session_name_summary
import fr.husi.tasker.TaskerActivity
import fr.husi.tasker.TaskerReceiver
import fr.husi.ui.settings.appUpdateSettings
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.stringResource

internal actual fun PreferenceGroupScope.autoConnectPreference(showMessage: (String) -> Unit) {
    item(DataStore.persistAcrossReboot.key, PreferenceType.SWITCH) {
        val value by DataStore.persistAcrossReboot.collectAsStateWithLifecycle()
        SwitchPreference(
            value = value,
            onValueChange = { DataStore.persistAcrossReboot.setBlocking(it) },
            title = { Text(stringResource(Res.string.auto_connect)) },
            icon = {
                MaskedIcon(
                    Res.drawable.phonelink_ring,
                    color = IconMaskColors.IconLightPink,
                )
            },
            summary = { Text(stringResource(Res.string.auto_connect_summary)) },
        )
    }
}

@Composable
internal actual fun PlatformDaemonSettingsGroup(showMessage: (String) -> Unit) {
}

internal actual fun LazyListScope.platformAppUpdateSettings() {
    appUpdateSettings()
}

@Composable
internal actual fun rememberApplyNightMode(): (Int) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { selection ->
            AppCompatDelegate.setDefaultNightMode(
                when (selection) {
                    0 -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    1 -> AppCompatDelegate.MODE_NIGHT_YES
                    2 -> AppCompatDelegate.MODE_NIGHT_NO
                    else -> AppCompatDelegate.MODE_NIGHT_AUTO_BATTERY
                },
            )
            context.findActivity<Activity>()!!.recreate()
        }
    }
}

internal actual fun PreferenceGroupScope.platformGeneralOptions(needReload: () -> Unit) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        item(DataStore.useZeptun.key, PreferenceType.SWITCH) {
            val enabled by DataStore.useZeptun.collectAsStateWithLifecycle()
            SwitchPreference(
                value = enabled,
                onValueChange = {
                    DataStore.useZeptun.setBlocking(it)
                    needReload()
                },
                title = { Text(stringResource(Res.string.use_zeptun)) },
                summary = { Text(stringResource(Res.string.use_zeptun_summary)) },
                icon = { MaskedIcon(Res.drawable.label, IconMaskColors.IconLightBlue) },
            )
        }
    }

    item(DataStore.vpnSessionName.key, PreferenceType.TEXT_FIELD) {
        val value by DataStore.vpnSessionName.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = value,
            onValueChange = {
                DataStore.vpnSessionName.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.vpn_session_name)) },
            textToValue = { it },
            icon = {
                MaskedIcon(Res.drawable.label, IconMaskColors.IconLightBlue)
            },
            summary = {
                val text = value.ifBlank {
                    stringResource(Res.string.vpn_session_name_summary)
                }
                Text(text)
            },
            valueToText = { it },
        ) { state, onOk ->
            ValidatedTextField(
                state = state,
                onOk = onOk,
                validator = { text ->
                    ifOrNull(text.lines().size > 1) {
                        "Unexpected new line"
                    }
                },
            )
        }
    }

    item(DataStore.showGroupInNotification.key, PreferenceType.SWITCH) {
        val showGroupValue by DataStore.showGroupInNotification.collectAsStateWithLifecycle()
        SwitchPreference(
            value = showGroupValue,
            onValueChange = {
                DataStore.showGroupInNotification.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.show_group_in_notification)) },
            icon = {
                MaskedIcon(Res.drawable.label, color = IconMaskColors.IconLightPink)
            },
        )
    }
}

internal actual fun PreferenceGroupScope.platformRouteOptions(
    needReload: () -> Unit,
    isVpnMode: Boolean,
) {
    item(DataStore.bypassLan.key, PreferenceType.SWITCH) {
        val value by DataStore.bypassLan.collectAsStateWithLifecycle()
        SwitchPreference(
            value = value,
            onValueChange = {
                DataStore.bypassLan.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.route_opt_bypass_lan)) },
            icon = {
                MaskedIcon(
                    Res.drawable.legend_toggle,
                    color = IconMaskColors.IconLightGreen,
                )
            },
        )
    }
}

internal actual fun PreferenceGroupScope.proxyAppsPreferences(openAppManager: () -> Unit) {
    item(DataStore.proxyApps.key, PreferenceType.TWO_TARGET_SWITCH) {
        val value by DataStore.proxyApps.collectAsStateWithLifecycle()
        TwoTargetSwitchPreference(
            value = value,
            onValueChange = {
                DataStore.proxyApps.setBlocking(it)
                if (it) {
                    openAppManager()
                }
            },
            title = { Text(stringResource(Res.string.proxied_apps)) },
            icon = {
                MaskedIcon(Res.drawable.apps, color = IconMaskColors.IconCyan)
            },
            summary = { Text(stringResource(Res.string.proxied_apps_summary)) },
            onClick = {
                if (!value) {
                    DataStore.proxyApps.setBlocking(true)
                }
                openAppManager()
            },
        )
    }
    item(DataStore.updateProxyAppsWhenInstall.key, PreferenceType.SWITCH) {
        val updateValue by DataStore.updateProxyAppsWhenInstall.collectAsStateWithLifecycle()
        SwitchPreference(
            value = updateValue,
            onValueChange = { DataStore.updateProxyAppsWhenInstall.setBlocking(it) },
            title = { Text(stringResource(Res.string.update_proxy_apps_when_install)) },
            icon = {
                MaskedIcon(
                    Res.drawable.keyboard_tab,
                    color = IconMaskColors.IconLavender,
                )
            },
        )
    }
}

internal actual fun PreferenceGroupScope.platformSecurityOptions() {
    item(DataStore.privacyMode.key, PreferenceType.SWITCH) {
        val value by DataStore.privacyMode.collectAsStateWithLifecycle()
        SwitchPreference(
            value = value,
            onValueChange = { DataStore.privacyMode.setBlocking(it) },
            title = { Text(stringResource(Res.string.privacy_mode)) },
            icon = {
                MaskedIcon(Res.drawable.privacy, color = IconMaskColors.IconCoral)
            },
            summary = { Text(stringResource(Res.string.privacy_mode_summary)) },
        )
    }
}

internal actual fun PreferenceGroupScope.meteredNetworkPreference(needReload: () -> Unit) {
    item(DataStore.meteredNetwork.key, PreferenceType.SWITCH) {
        val value by DataStore.meteredNetwork.collectAsStateWithLifecycle()
        SwitchPreference(
            value = value,
            onValueChange = {
                DataStore.meteredNetwork.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.metered)) },
            icon = {
                MaskedIcon(
                    Res.drawable.data_usage,
                    color = IconMaskColors.IconLightBlue,
                )
            },
            summary = { Text(stringResource(Res.string.metered_summary)) },
        )
    }
}

internal actual fun PreferenceGroupScope.platformAppendHttpProxyPreferences(needReload: () -> Unit) {
    item(DataStore.appendHttpProxy.key, PreferenceType.SWITCH) {
        val appendHttpProxyValue by DataStore.appendHttpProxy.collectAsStateWithLifecycle()
        SwitchPreference(
            value = appendHttpProxyValue,
            onValueChange = {
                DataStore.appendHttpProxy.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.append_http_proxy)) },
            icon = {
                MaskedIcon(
                    Res.drawable.app_registration,
                    color = IconMaskColors.IconLightGreen,
                )
            },
            summary = {
                Text(stringResource(Res.string.append_http_proxy_sum))
            },
        )
    }

    item(DataStore.httpProxyBypass.key, PreferenceType.TEXT_FIELD) {
        val appendHttpProxyValue by DataStore.appendHttpProxy.collectAsStateWithLifecycle()
        val value by DataStore.httpProxyBypass.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = value,
            onValueChange = {
                DataStore.httpProxyBypass.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.http_proxy_bypass)) },
            textToValue = { it },
            icon = {
                MaskedIcon(Res.drawable.domain, color = IconMaskColors.IconCyan)
            },
            valueToText = { it },
            enabled = appendHttpProxyValue,
        ) { state, onOk ->
            HostTextField(state, onOk)
        }
    }
}

internal actual fun PreferenceGroupScope.platformMiscOptions(needReload: () -> Unit) {
    item(DataStore.acquireWakeLock.key, PreferenceType.SWITCH) {
        val value by DataStore.acquireWakeLock.collectAsStateWithLifecycle()
        SwitchPreference(
            value = value,
            onValueChange = {
                DataStore.acquireWakeLock.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.acquire_wake_lock)) },
            icon = {
                MaskedIcon(
                    Res.drawable.developer_board,
                    color = IconMaskColors.IconLightGreen,
                )
            },
            summary = { Text(stringResource(Res.string.acquire_wake_lock_summary)) },
        )
    }
}

@Composable
internal actual fun rememberThemeExtraColors(): List<Color> {
    val context = LocalContext.current
    return remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Color(context.getColour(android.R.color.system_accent1_600)))
        } else {
            emptyList()
        }
    }
}

@Composable
internal actual fun rememberAppLanguageController(defaultTag: String): AppLanguageController {
    val initialValue = remember(defaultTag) {
        AppCompatDelegate.getApplicationLocales().toLanguageTags().ifBlank { defaultTag }
    }
    return remember {
        object : AppLanguageController {
            override var value: String = initialValue
                set(value) {
                    field = value
                    AppCompatDelegate.setApplicationLocales(
                        LocaleListCompat.forLanguageTags(value),
                    )
                }
            override val flow = flowOf(initialValue)
        }
    }
}

private const val PROCESS_TEXT_ALIAS = "fr.husi.ui.ProcessTextActivityAlias"

private fun Context.setComponentEnabled(component: ComponentName, enabled: Boolean) {
    packageManager.setComponentEnabledSetting(
        component,
        if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        },
        PackageManager.DONT_KILL_APP,
    )
}

internal actual fun PreferenceGroupScope.httpEngineSystemCertPreference() {
    if (!isHttpEngineSupported()) return
    item(DataStore.httpEngineAllowSystemCert.key, PreferenceType.SWITCH) {
        val value by DataStore.httpEngineAllowSystemCert.collectAsStateWithLifecycle()
        SwitchPreference(
            value = value,
            onValueChange = { DataStore.httpEngineAllowSystemCert.setBlocking(it) },
            title = { Text(stringResource(Res.string.http_engine_allow_system_cert)) },
            icon = {
                MaskedIcon(
                    Res.drawable.https,
                    color = IconMaskColors.IconCoral,
                    shape = IconMaskShapes.credential(),
                )
            },
            summary = { Text(stringResource(Res.string.http_engine_allow_system_cert_summary)) },
        )
    }
}

internal actual fun PreferenceGroupScope.disableProcessTextPreference() {
    item(DataStore.disableProcessText.key, PreferenceType.SWITCH) {
        val value by DataStore.disableProcessText.collectAsStateWithLifecycle()
        val context = LocalContext.current
        SwitchPreference(
            value = value,
            onValueChange = { disabled ->
                DataStore.disableProcessText.setBlocking(disabled)
                context.setComponentEnabled(
                    ComponentName(context, PROCESS_TEXT_ALIAS),
                    !disabled,
                )
            },
            title = { Text(stringResource(Res.string.disable_process_text)) },
            icon = {
                MaskedIcon(
                    Res.drawable.format_align_left,
                    color = IconMaskColors.IconWarmGray,
                )
            },
        )
    }
}

internal actual fun PreferenceGroupScope.enableTaskerPreference() {
    item(DataStore.enableTasker.key, PreferenceType.SWITCH) {
        val value by DataStore.enableTasker.collectAsStateWithLifecycle()
        val context = LocalContext.current
        SwitchPreference(
            value = value,
            onValueChange = { enabled ->
                DataStore.enableTasker.setBlocking(enabled)
                context.setComponentEnabled(
                    ComponentName(context, TaskerReceiver::class.java),
                    enabled,
                )
                context.setComponentEnabled(
                    ComponentName(context, TaskerActivity::class.java),
                    enabled,
                )
            },
            title = { Text(stringResource(Res.string.enable_tasker)) },
            icon = {
                MaskedIcon(
                    Res.drawable.bolt,
                    color = IconMaskColors.IconLavender,
                    shape = IconMaskShapes.risk(),
                )
            },
            summary = { Text(stringResource(Res.string.enable_tasker_summary)) },
        )
    }
}

internal actual fun PreferenceGroupScope.hideLauncherIconPreference() {
    item(DataStore.hideLauncherIcon.key, PreferenceType.SWITCH) {
        val value by DataStore.hideLauncherIcon.collectAsStateWithLifecycle()
        var showConfirm by rememberSaveable { mutableStateOf(false) }

        fun setHidden(hidden: Boolean) {
            DataStore.hideLauncherIcon.setBlocking(hidden)
            LauncherIcon.hidden = hidden
        }

        SwitchPreference(
            value = value,
            onValueChange = { hide ->
                if (hide) {
                    showConfirm = true
                } else {
                    setHidden(false)
                }
            },
            title = { Text(stringResource(Res.string.hide_launcher_icon)) },
            icon = {
                MaskedIcon(
                    Res.drawable.visibility_off,
                    color = IconMaskColors.IconLavender,
                )
            },
            summary = {
                Text(stringResource(Res.string.hide_launcher_icon_summary, LauncherIcon.DIAL_CODE))
            },
        )

        if (showConfirm) {
            AlertDialog(
                onDismissRequest = { showConfirm = false },
                title = { Text(stringResource(Res.string.hide_launcher_icon)) },
                text = {
                    Text(
                        stringResource(
                            Res.string.hide_launcher_icon_confirm,
                            LauncherIcon.DIAL_CODE,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(stringResource(Res.string.ok)) {
                        showConfirm = false
                        setHidden(true)
                    }
                },
                dismissButton = {
                    TextButton(stringResource(Res.string.cancel)) {
                        showConfirm = false
                    }
                },
            )
        }
    }
}
