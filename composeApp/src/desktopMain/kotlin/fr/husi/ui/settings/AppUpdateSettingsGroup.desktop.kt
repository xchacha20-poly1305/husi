package fr.husi.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.LifecycleResumeEffect
import fr.husi.HUSI_REPOSITORY
import fr.husi.bg.AppUpdateChecker
import fr.husi.bg.AppUpdateInfo
import fr.husi.bg.AppUpdateSourceResolution
import fr.husi.bg.GITHUB_NEW_TOKEN_URL
import fr.husi.bg.UPDATE_PROVIDER_GENERIC
import fr.husi.bg.UPDATE_PROVIDER_GITHUB
import fr.husi.bg.loadAppUpdateSourceConfig
import fr.husi.bg.todayEpochDay
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PasswordPreference
import fr.husi.compose.Preference
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextButton
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.database.DataStore
import fr.husi.database.preference.setBlocking
import fr.husi.ktx.Logs
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.readableMessage
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.app_update_auto_check
import fr.husi.resources.app_update_auto_check_sum
import fr.husi.resources.app_update_check_now
import fr.husi.resources.app_update_checking
import fr.husi.resources.app_update_last_check
import fr.husi.resources.app_update_never_checked
import fr.husi.resources.app_update_only_when_connected
import fr.husi.resources.app_update_only_when_connected_sum
import fr.husi.resources.app_update_pre_release
import fr.husi.resources.app_update_pre_release_sum
import fr.husi.resources.app_update_source
import fr.husi.resources.app_update_source_custom_generic
import fr.husi.resources.app_update_source_custom_github
import fr.husi.resources.app_update_source_default
import fr.husi.resources.app_update_source_invalid
import fr.husi.resources.app_update_source_open_dir_failed
import fr.husi.resources.app_update_token
import fr.husi.resources.app_update_token_create
import fr.husi.resources.app_update_up_to_date
import fr.husi.resources.cached
import fr.husi.resources.fiber_smart_record
import fr.husi.resources.link
import fr.husi.resources.password
import fr.husi.resources.public_icon
import fr.husi.resources.update
import fr.husi.tailscale.TaildropPlatform
import fr.husi.ui.AppUpdateDialog
import fr.husi.ui.StringOrRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

internal fun LazyListScope.appUpdateSettings() {
    preferenceGroup {
        AppUpdateSettingsGroup()
    }
}

@Composable
private fun AppUpdateSettingsGroup() {
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarEmitter.current
    val uriHandler = LocalUriHandler.current
    val repository = resolveRepository()

    val autoCheck by DataStore.appUpdateAutoCheck.collectAsStateWithLifecycle()
    val preRelease by DataStore.appUpdatePreRelease.collectAsStateWithLifecycle()
    val onlyWhenConnected by DataStore.appUpdateOnlyWhenConnected.collectAsStateWithLifecycle()
    val token by DataStore.appUpdateToken.collectAsStateWithLifecycle()
    val lastCheckEpochDay by DataStore.appUpdateLastCheckEpochDay.collectAsStateWithLifecycle()

    var sourceResolution by remember {
        mutableStateOf<AppUpdateSourceResolution>(AppUpdateSourceResolution.Default)
    }

    suspend fun refreshSourceConfig() {
        sourceResolution = withContext(Dispatchers.IO) {
            loadAppUpdateSourceConfig(repository.configDir)
        }
    }

    LaunchedEffect(repository) {
        refreshSourceConfig()
    }

    LifecycleResumeEffect(repository) {
        scope.launch { refreshSourceConfig() }
        onPauseOrDispose {}
    }

    var checking by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<AppUpdateInfo?>(null) }

    fun checkNow() {
        checking = true
        scope.launch {
            try {
                refreshSourceConfig()
                val update = withContext(Dispatchers.IO) {
                    AppUpdateChecker().check()
                }
                DataStore.appUpdateLastCheckEpochDay.set(todayEpochDay())
                if (update == null) {
                    snackbar.show(StringOrRes.Res(Res.string.app_update_up_to_date))
                } else {
                    found = update
                }
            } catch (e: Exception) {
                Logs.e("check app update", e)
                snackbar.show(StringOrRes.Direct(e.readableMessage))
            } finally {
                checking = false
            }
        }
    }

    val customConfig = (sourceResolution as? AppUpdateSourceResolution.Custom)?.config
    val isGenericSource = customConfig?.normalizedProvider == UPDATE_PROVIDER_GENERIC
    val isCustomGitHubPreReleaseOverridden = customConfig?.normalizedProvider == UPDATE_PROVIDER_GITHUB
        && customConfig.allowPrerelease != null
    val isCustomGitHubTokenOverridden = customConfig?.normalizedProvider == UPDATE_PROVIDER_GITHUB
        && customConfig.token?.blankAsNull() != null

    SwitchPreference(
        value = autoCheck,
        onValueChange = { DataStore.appUpdateAutoCheck.setBlocking(it) },
        title = { Text(stringResource(Res.string.app_update_auto_check)) },
        icon = { MaskedIcon(Res.drawable.update, color = IconMaskColors.IconLightGreen) },
        summary = { Text(stringResource(Res.string.app_update_auto_check_sum)) },
    )

    AnimatedVisibility(visible = autoCheck) {
        SwitchPreference(
            value = onlyWhenConnected,
            onValueChange = { DataStore.appUpdateOnlyWhenConnected.setBlocking(it) },
            title = { Text(stringResource(Res.string.app_update_only_when_connected)) },
            icon = { MaskedIcon(Res.drawable.public_icon, color = IconMaskColors.IconLightBlue) },
            summary = { Text(stringResource(Res.string.app_update_only_when_connected_sum)) },
        )
    }

    if (!isGenericSource) {
        SwitchPreference(
            value = customConfig?.allowPrerelease ?: preRelease,
            onValueChange = { DataStore.appUpdatePreRelease.setBlocking(it) },
            enabled = !isCustomGitHubPreReleaseOverridden,
            title = { Text(stringResource(Res.string.app_update_pre_release)) },
            icon = {
                MaskedIcon(
                    Res.drawable.fiber_smart_record,
                    color = IconMaskColors.IconLightYellow,
                    shape = IconMaskShapes.risk(),
                )
            },
            summary = { Text(stringResource(Res.string.app_update_pre_release_sum)) },
        )

        if (!isCustomGitHubTokenOverridden) {
            PasswordPreference(
                value = token,
                onValueChange = { DataStore.appUpdateToken.setBlocking(it) },
                title = { Text(stringResource(Res.string.app_update_token)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.password,
                        color = IconMaskColors.IconCoral,
                        shape = IconMaskShapes.credential(),
                    )
                },
                dialogFooter = {
                    TextButton(
                        text = stringResource(Res.string.app_update_token_create),
                        onClick = { uriHandler.openUri(GITHUB_NEW_TOKEN_URL) },
                    )
                },
            )
        }
    }

    Preference(
        title = { Text(stringResource(Res.string.app_update_source)) },
        icon = { MaskedIcon(Res.drawable.link, color = IconMaskColors.IconLavender) },
        summary = { Text(sourceSummary(sourceResolution)) },
        onClick = {
            scope.launch {
                val opened = withContext(Dispatchers.IO) {
                    TaildropPlatform.openDirectory(repository.configDir)
                }
                if (!opened) {
                    snackbar.show(StringOrRes.Res(Res.string.app_update_source_open_dir_failed))
                }
                refreshSourceConfig()
            }
        },
    )

    Preference(
        title = { Text(stringResource(Res.string.app_update_check_now)) },
        enabled = !checking,
        icon = { MaskedIcon(Res.drawable.cached, color = IconMaskColors.IconCyan) },
        summary = {
            Text(
                if (checking) {
                    stringResource(Res.string.app_update_checking)
                } else {
                    lastCheckSummary(lastCheckEpochDay)
                },
            )
        },
        onClick = { checkNow() },
    )

    found?.let { info ->
        AppUpdateDialog(
            info = info,
            onDismissRequest = { found = null },
            onSkipVersion = {
                DataStore.appUpdateSkippedVersion.setBlocking(info.version)
                found = null
            },
        )
    }
}

@Composable
private fun sourceSummary(resolution: AppUpdateSourceResolution): String {
    return when (resolution) {
        AppUpdateSourceResolution.Default -> stringResource(
            Res.string.app_update_source_default,
            HUSI_REPOSITORY,
        )

        is AppUpdateSourceResolution.Invalid -> stringResource(
            Res.string.app_update_source_invalid,
            resolution.error,
        )

        is AppUpdateSourceResolution.Custom -> {
            val config = resolution.config
            when (config.normalizedProvider) {
                UPDATE_PROVIDER_GITHUB -> {
                    val repo = config.effectiveRepository(HUSI_REPOSITORY)
                    val label = config.apiBaseUrl?.blankAsNull()?.let { "$repo @ $it" } ?: repo
                    stringResource(Res.string.app_update_source_custom_github, label)
                }

                UPDATE_PROVIDER_GENERIC -> {
                    val label = "${config.url.orEmpty()} (${config.effectiveChannel()})"
                    stringResource(Res.string.app_update_source_custom_generic, label)
                }

                else -> config.provider
            }
        }
    }
}

@Composable
private fun lastCheckSummary(lastCheckEpochDay: Long): String {
    if (lastCheckEpochDay <= 0L) {
        return stringResource(Res.string.app_update_never_checked)
    }
    val date = remember(lastCheckEpochDay) { LocalDate.fromEpochDays(lastCheckEpochDay) }
    return stringResource(Res.string.app_update_last_check, date.toString())
}
