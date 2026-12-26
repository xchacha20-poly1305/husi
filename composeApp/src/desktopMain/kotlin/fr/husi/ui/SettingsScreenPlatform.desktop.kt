package fr.husi.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.AutoStartResult
import fr.husi.DesktopAutoStart
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.Preference
import fr.husi.compose.PreferenceGroup
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextButton
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.ValidatedTextField
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.compose.validateTunInterfaceName
import fr.husi.core.CoreClient
import fr.husi.database.DataStore
import fr.husi.ktx.Logs
import fr.husi.ktx.readableMessage
import fr.husi.ktx.runOnIoDispatcher
import fr.husi.platform.DesktopPackageEnvironment
import fr.husi.platform.PlatformInfo
import fr.husi.repository.DaemonInstallResult
import fr.husi.repository.DaemonOwner
import fr.husi.repository.installDaemon
import fr.husi.repository.resolveDesktopRepository
import fr.husi.resources.Res
import fr.husi.resources.arrow_and_edge
import fr.husi.resources.aspect_ratio
import fr.husi.resources.auto_connect_blocked_desktop
import fr.husi.resources.auto_connect_desktop
import fr.husi.resources.auto_connect_failed_desktop
import fr.husi.resources.auto_connect_summary_desktop
import fr.husi.resources.auto_connect_unsupported_desktop
import fr.husi.resources.daemon_in_use
import fr.husi.resources.daemon_in_use_summary
import fr.husi.resources.daemon_install_cancelled
import fr.husi.resources.daemon_install_failed
import fr.husi.resources.daemon_install_no_elevation
import fr.husi.resources.daemon_install_success
import fr.husi.resources.daemon_installed_summary
import fr.husi.resources.daemon_stay_read_only
import fr.husi.resources.daemon_takeover
import fr.husi.resources.daemon_takeover_message
import fr.husi.resources.daemon_takeover_title
import fr.husi.resources.flight_takeoff
import fr.husi.resources.forced_search_process
import fr.husi.resources.forced_search_process_summary
import fr.husi.resources.install_daemon
import fr.husi.resources.install_daemon_summary
import fr.husi.resources.manage_search
import fr.husi.resources.network_manager_tun
import fr.husi.resources.network_manager_tun_summary
import fr.husi.resources.phonelink_ring
import fr.husi.resources.remember_window_size
import fr.husi.resources.remember_window_size_summary
import fr.husi.resources.security
import fr.husi.resources.start_at_boot_daemon
import fr.husi.resources.start_at_boot_daemon_summary
import fr.husi.resources.tun_auto_redirect
import fr.husi.resources.tun_interface_name
import fr.husi.resources.tun_interface_name_summary
import fr.husi.resources.tun_strict_route
import fr.husi.resources.update
import fr.husi.resources.update_daemon
import fr.husi.resources.update_daemon_summary
import fr.husi.resources.warning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject

internal actual fun PreferenceGroupScope.autoConnectPreference(showMessage: (String) -> Unit) {
    item(DataStore.persistAcrossReboot.key, PreferenceType.SWITCH) {
        val value by DataStore.persistAcrossReboot.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        var updating by remember { mutableStateOf(false) }
        SwitchPreference(
            value = value,
            enabled = !updating,
            onValueChange = { enabled ->
                if (updating) return@SwitchPreference
                updating = true
                scope.launch {
                    try {
                        val failure = withContext(Dispatchers.IO) {
                            val result = DesktopAutoStart.setEnabled(enabled).failureString()
                            if (result == null) {
                                DataStore.persistAcrossReboot.set(enabled)
                            }
                            result
                        }
                        if (failure != null) {
                            showMessage(getString(failure))
                        }
                    } finally {
                        updating = false
                    }
                }
            },
            title = { Text(stringResource(Res.string.auto_connect_desktop)) },
            icon = {
                MaskedIcon(
                    Res.drawable.phonelink_ring,
                    color = IconMaskColors.IconLightPink,
                )
            },
            summary = { Text(stringResource(Res.string.auto_connect_summary_desktop)) },
        )
    }
}

/** The message explaining why the toggle did not take, or null when it did. */
private fun AutoStartResult.failureString(): StringResource? = when (this) {
    AutoStartResult.Applied -> null
    AutoStartResult.Unsupported -> Res.string.auto_connect_unsupported_desktop
    AutoStartResult.BlockedByUser -> Res.string.auto_connect_blocked_desktop
    AutoStartResult.Failed -> Res.string.auto_connect_failed_desktop
}

@Composable
internal actual fun PlatformDaemonSettingsGroup(showMessage: (String) -> Unit) {
    DaemonOptionsGroup(showMessage = showMessage)
}

internal actual fun LazyListScope.platformAppUpdateSettings() {
}

@Composable
private fun DaemonOptionsGroup(showMessage: (String) -> Unit) {
    val repository = resolveDesktopRepository()
    val hostState by repository.coreHostState.collectAsStateWithLifecycle()
    val coreClient = koinInject<CoreClient>()
    val scope = rememberCoroutineScope()
    var installing by remember { mutableStateOf(false) }
    var takingOver by remember { mutableStateOf(false) }
    var showTakeOverDialog by remember { mutableStateOf(false) }
    var startAtBoot by remember { mutableStateOf(false) }
    var startAtBootLoaded by remember { mutableStateOf(false) }
    val foreignOwner = hostState.foreignOwner

    val showStartAtBoot = hostState.isDaemon

    LaunchedEffect(hostState.isDaemon, hostState.apiVersionMismatch) {
        if (!showStartAtBoot) {
            startAtBootLoaded = false
            return@LaunchedEffect
        }
        startAtBootLoaded = false
        runCatching {
            coreClient.getDaemonInfo().start_at_boot
        }.onSuccess { enabled ->
            startAtBoot = enabled
            startAtBootLoaded = true
        }.onFailure {
            Logs.w("getDaemonInfo for start-at-boot failed: ${it.message}")
            startAtBootLoaded = false
        }
    }

    val needsUpdate = hostState.apiVersionMismatch
    PreferenceGroup(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        if (DesktopPackageEnvironment.current.canInstallSystemDaemon) {
            item(key = "install_or_update_daemon") {
                Preference(
                    title = {
                        Text(
                            stringResource(
                                if (needsUpdate) {
                                    Res.string.update_daemon
                                } else {
                                    Res.string.install_daemon
                                },
                            ),
                        )
                    },
                    icon = {
                        MaskedIcon(
                            if (needsUpdate) {
                                Res.drawable.update
                            } else {
                                Res.drawable.security
                            },
                            color = if (needsUpdate) {
                                IconMaskColors.IconCoral
                            } else {
                                IconMaskColors.IconCyan
                            },
                        )
                    },
                    summary = {
                        Text(
                            stringResource(
                                when {
                                    needsUpdate -> Res.string.update_daemon_summary
                                    hostState.isDaemon -> Res.string.daemon_installed_summary
                                    else -> Res.string.install_daemon_summary
                                },
                            ),
                        )
                    },
                    enabled = !installing && !takingOver,
                    onClick = {
                        if (installing) return@Preference
                        installing = true
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) { installDaemon() }
                                when (result) {
                                    DaemonInstallResult.Success -> {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                repository.reattachDaemon()
                                            }
                                        }.onFailure {
                                            Logs.w("reattach after daemon install failed", it)
                                            showMessage(it.readableMessage)
                                            return@launch
                                        }
                                        showMessage(getString(Res.string.daemon_install_success))
                                    }

                                    DaemonInstallResult.Cancelled -> {
                                        showMessage(getString(Res.string.daemon_install_cancelled))
                                    }

                                    is DaemonInstallResult.ElevationUnavailable -> {
                                        showMessage(
                                            getString(
                                                Res.string.daemon_install_no_elevation,
                                                result.program,
                                            ),
                                        )
                                    }

                                    is DaemonInstallResult.Failed -> {
                                        showMessage(
                                            getString(
                                                Res.string.daemon_install_failed,
                                                result.message,
                                            ),
                                        )
                                    }
                                }
                            } finally {
                                installing = false
                            }
                        }
                    },
                )
            }
        }

        if (foreignOwner != null) {
            item(key = "daemon_in_use") {
                Preference(
                    title = {
                        Text(
                            stringResource(
                                Res.string.daemon_in_use,
                                foreignOwner.name.ifBlank { foreignOwner.id },
                            ),
                        )
                    },
                    icon = {
                        MaskedIcon(
                            Res.drawable.warning,
                            color = IconMaskColors.IconCoral,
                            shape = IconMaskShapes.risk(),
                        )
                    },
                    summary = { Text(stringResource(Res.string.daemon_in_use_summary)) },
                    enabled = !installing && !takingOver,
                    onClick = { showTakeOverDialog = true },
                )
            }
        }

        if (showStartAtBoot) {
            item(key = "start_at_boot") {
                SwitchPreference(
                    value = startAtBoot,
                    onValueChange = { enabled ->
                        val previous = startAtBoot
                        startAtBoot = enabled
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    coreClient.setStartAtBoot(enabled)
                                }
                            }.onFailure {
                                startAtBoot = previous
                                Logs.w("setStartAtBoot failed", it)
                                showMessage(it.readableMessage)
                            }
                        }
                    },
                    title = { Text(stringResource(Res.string.start_at_boot_daemon)) },
                    icon = {
                        MaskedIcon(
                            Res.drawable.flight_takeoff,
                            color = IconMaskColors.IconLightGreen,
                        )
                    },
                    summary = { Text(stringResource(Res.string.start_at_boot_daemon_summary)) },
                    enabled = startAtBootLoaded && !installing && !takingOver,
                )
            }
        }
    }

    if (showTakeOverDialog) {
        val owner = hostState.foreignOwner
        if (owner != null) {
            DaemonTakeOverDialog(
                owner = owner,
                onTakeOver = {
                    showTakeOverDialog = false
                    takingOver = true
                    scope.launch {
                        try {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    repository.takeOverDaemon()
                                }
                            }.onFailure {
                                Logs.w("takeOverDaemon failed", it)
                                showMessage(it.readableMessage)
                                return@launch
                            }
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    repository.reattachDaemon()
                                }
                            }.onFailure {
                                Logs.w("reattach after takeover failed", it)
                                showMessage(it.readableMessage)
                            }
                        } finally {
                            takingOver = false
                        }
                    }
                },
                onStayReadOnly = { showTakeOverDialog = false },
            )
        }
    }
}

@Composable
private fun DaemonTakeOverDialog(
    owner: DaemonOwner,
    onTakeOver: () -> Unit,
    onStayReadOnly: () -> Unit,
) {
    val ownerLabel = owner.name.ifBlank { owner.id }
    AlertDialog(
        onDismissRequest = onStayReadOnly,
        confirmButton = {
            TextButton(stringResource(Res.string.daemon_takeover), onClick = onTakeOver)
        },
        dismissButton = {
            TextButton(stringResource(Res.string.daemon_stay_read_only), onClick = onStayReadOnly)
        },
        icon = {
            Icon(vectorResource(Res.drawable.warning), null)
        },
        title = { Text(stringResource(Res.string.daemon_takeover_title)) },
        text = { Text(stringResource(Res.string.daemon_takeover_message, ownerLabel)) },
    )
}

@Composable
internal actual fun rememberApplyNightMode(): (Int) -> Unit = {}

internal actual fun PreferenceGroupScope.platformGeneralOptions(needReload: () -> Unit) {
    item(DataStore.rememberWindowSize.key, PreferenceType.SWITCH) {
        val rememberWindowSizeValue by DataStore.rememberWindowSize.collectAsStateWithLifecycle()
        SwitchPreference(
            value = rememberWindowSizeValue,
            onValueChange = { runOnIoDispatcher { DataStore.rememberWindowSize.set(it) } },
            title = { Text(stringResource(Res.string.remember_window_size)) },
            icon = {
                MaskedIcon(
                    Res.drawable.aspect_ratio,
                    color = IconMaskColors.IconLightBlue,
                )
            },
            summary = { Text(stringResource(Res.string.remember_window_size_summary)) },
        )
    }
}

internal actual fun PreferenceGroupScope.platformRouteOptions(
    needReload: () -> Unit,
    isVpnMode: Boolean,
) {
    if (PlatformInfo.isLinux) {
        item(DataStore.networkManagerTun.key, PreferenceType.SWITCH) {
            val networkManagerValue by DataStore.networkManagerTun.collectAsStateWithLifecycle()
            SwitchPreference(
                value = networkManagerValue,
                onValueChange = {
                    runOnIoDispatcher {
                        DataStore.networkManagerTun.set(it)
                        needReload()
                    }
                },
                title = { Text(stringResource(Res.string.network_manager_tun)) },
                summary = { Text(stringResource(Res.string.network_manager_tun_summary)) },
                icon = { MaskedIcon(Res.drawable.arrow_and_edge, color = IconMaskColors.IconCyan) },
                enabled = isVpnMode,
            )
        }
    }

    item(DataStore.tunInterfaceName.key, PreferenceType.TEXT_FIELD) {
        val tunInterfaceNameValue by DataStore.tunInterfaceName.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = tunInterfaceNameValue,
            onValueChange = {
                runOnIoDispatcher {
                    DataStore.tunInterfaceName.set(it)
                    needReload()
                }
            },
            title = { Text(stringResource(Res.string.tun_interface_name)) },
            textToValue = { it },
            icon = {
                MaskedIcon(
                    Res.drawable.arrow_and_edge,
                    color = IconMaskColors.IconLightBlue,
                )
            },
            summary = {
                val text = tunInterfaceNameValue.ifBlank {
                    stringResource(Res.string.tun_interface_name_summary)
                }
                Text(text)
            },
            valueToText = { it },
            enabled = isVpnMode,
        ) { state, onOk ->
            ValidatedTextField(
                state = state,
                onOk = onOk,
                validator = ::validateTunInterfaceName,
            )
        }
    }

    item(DataStore.tunStrictRoute.key, PreferenceType.SWITCH) {
        val networkManagerValue by DataStore.networkManagerTun.collectAsStateWithLifecycle()
        val networkManager = PlatformInfo.isLinux && networkManagerValue
        val strictRouteValue by DataStore.tunStrictRoute.collectAsStateWithLifecycle()
        SwitchPreference(
            value = strictRouteValue,
            onValueChange = {
                runOnIoDispatcher {
                    DataStore.tunStrictRoute.set(it)
                    needReload()
                }
            },
            title = { Text(stringResource(Res.string.tun_strict_route)) },
            icon = {
                MaskedIcon(
                    Res.drawable.arrow_and_edge,
                    color = IconMaskColors.IconCyan,
                )
            },
            enabled = isVpnMode && !networkManager,
        )
    }

    if (PlatformInfo.isLinux) {
        item(DataStore.tunAutoRedirect.key, PreferenceType.SWITCH) {
            val networkManagerValue by DataStore.networkManagerTun.collectAsStateWithLifecycle()
            val autoRedirectValue by DataStore.tunAutoRedirect.collectAsStateWithLifecycle()
            SwitchPreference(
                value = autoRedirectValue,
                onValueChange = {
                    runOnIoDispatcher {
                        DataStore.tunAutoRedirect.set(it)
                        needReload()
                    }
                },
                title = { Text(stringResource(Res.string.tun_auto_redirect)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.arrow_and_edge,
                        color = IconMaskColors.IconLightGreen,
                    )
                },
                enabled = isVpnMode && !networkManagerValue,
            )
        }
    }

    item(DataStore.forcedSearchProcess.key, PreferenceType.SWITCH) {
        val forcedSearchProcessValue by DataStore.forcedSearchProcess.collectAsStateWithLifecycle()
        SwitchPreference(
            value = forcedSearchProcessValue,
            onValueChange = {
                runOnIoDispatcher {
                    DataStore.forcedSearchProcess.set(it)
                    needReload()
                }
            },
            title = { Text(stringResource(Res.string.forced_search_process)) },
            icon = {
                MaskedIcon(
                    Res.drawable.manage_search,
                    color = IconMaskColors.IconLavender,
                )
            },
            summary = { Text(stringResource(Res.string.forced_search_process_summary)) },
        )
    }
}

internal actual fun PreferenceGroupScope.proxyAppsPreferences(openAppManager: () -> Unit) {
}

internal actual fun PreferenceGroupScope.platformSecurityOptions() {
}

internal actual fun PreferenceGroupScope.meteredNetworkPreference(needReload: () -> Unit) {
}

internal actual fun PreferenceGroupScope.platformAppendHttpProxyPreferences(needReload: () -> Unit) {
}

internal actual fun PreferenceGroupScope.platformMiscOptions(needReload: () -> Unit) {
}

@Composable
internal actual fun rememberThemeExtraColors(): List<Color> = emptyList()

@Composable
internal actual fun rememberAppLanguageController(defaultTag: String): AppLanguageController {
    val state by DataStore.appLanguage.collectAsStateWithLifecycle()
    return object : AppLanguageController {
        override var value: String
            get() = state.ifBlank { defaultTag }
            set(value) {
                runOnIoDispatcher { DataStore.appLanguage.set(value) }
            }
        override val flow = DataStore.appLanguage.flow()
    }
}

internal actual fun PreferenceGroupScope.httpEngineSystemCertPreference() {
}

internal actual fun PreferenceGroupScope.disableProcessTextPreference() {
}

internal actual fun PreferenceGroupScope.enableTaskerPreference() {
}

internal actual fun PreferenceGroupScope.hideLauncherIconPreference() {
}
