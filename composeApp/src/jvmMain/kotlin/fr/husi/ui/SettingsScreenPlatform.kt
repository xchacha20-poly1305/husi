package fr.husi.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import fr.husi.compose.PreferenceGroupScope
import kotlinx.coroutines.flow.Flow

internal interface AppLanguageController {
    var value: String
    val flow: Flow<String>
}

@Composable
internal expect fun rememberApplyNightMode(): (Int) -> Unit

@Composable
internal expect fun rememberThemeExtraColors(): List<Color>

@Composable
internal expect fun rememberAppLanguageController(defaultTag: String): AppLanguageController

internal expect fun PreferenceGroupScope.autoConnectPreference(showMessage: (String) -> Unit)

/**
 * Desktop-only system-daemon rows (install / update / start-at-boot).
 * Android renders nothing; the Daemon settings page is only reachable on desktop.
 */
@Composable
internal expect fun PlatformDaemonSettingsGroup(showMessage: (String) -> Unit)

internal expect fun LazyListScope.platformAppUpdateSettings()

internal expect fun PreferenceGroupScope.platformGeneralOptions(needReload: () -> Unit)

internal expect fun PreferenceGroupScope.platformRouteOptions(needReload: () -> Unit, isVpnMode: Boolean)

internal expect fun PreferenceGroupScope.proxyAppsPreferences(openAppManager: () -> Unit)

internal expect fun PreferenceGroupScope.platformSecurityOptions()

internal expect fun PreferenceGroupScope.meteredNetworkPreference(needReload: () -> Unit)

internal expect fun PreferenceGroupScope.platformAppendHttpProxyPreferences(needReload: () -> Unit)

internal expect fun PreferenceGroupScope.platformMiscOptions(needReload: () -> Unit)

internal expect fun PreferenceGroupScope.httpEngineSystemCertPreference()

internal expect fun PreferenceGroupScope.disableProcessTextPreference()

internal expect fun PreferenceGroupScope.enableTaskerPreference()

internal expect fun PreferenceGroupScope.hideLauncherIconPreference()
