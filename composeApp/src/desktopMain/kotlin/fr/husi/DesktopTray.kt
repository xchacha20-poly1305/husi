package fr.husi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import dev.nucleusframework.tray.Tray
import fr.husi.bg.BackendState
import fr.husi.bg.ServiceState
import fr.husi.bg.ServiceStatus
import fr.husi.compose.setSystemClipboardPlainText
import fr.husi.database.DataStore
import fr.husi.repository.DesktopRepository
import fr.husi.resources.Res
import fr.husi.resources.app_name
import fr.husi.resources.close
import fr.husi.resources.content_copy
import fr.husi.resources.copy_terminal_proxy
import fr.husi.resources.exit
import fr.husi.resources.ic_service_active
import fr.husi.resources.service_mode
import fr.husi.resources.service_mode_proxy
import fr.husi.resources.service_mode_vpn
import fr.husi.resources.start
import fr.husi.resources.stop
import fr.husi.resources.system_proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal data class TrayServiceSummary(
    val state: ServiceState,
    val profileName: String?,
)

internal fun Flow<ServiceStatus>.traySummary(): Flow<TrayServiceSummary> =
    map { TrayServiceSummary(state = it.state, profileName = it.profileName) }
        .distinctUntilChanged()

/** The tray icon and its menu, the app's only handle once the window is hidden. */
@Composable
internal fun HusiTray(
    repository: DesktopRepository,
    onOpenWindow: () -> Unit,
    onExit: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    val serviceSummary by remember {
        BackendState.status.traySummary()
    }.collectAsState(
        TrayServiceSummary(
            state = BackendState.status.value.state,
            profileName = BackendState.status.value.profileName,
        ),
    )
    val serviceMode by DataStore.serviceMode.flow()
        .collectAsState(Key.MODE_VPN)
    val systemProxyEnabled by DataStore.systemProxy.flow()
        .collectAsState(false)
    val hasInboundAuth by DataStore.hasInboundAuthFlow()
        .collectAsState(false)

    fun setServiceMode(mode: String) {
        scope.launch(Dispatchers.IO) {
            if (DataStore.serviceMode.get() == mode) return@launch
            DataStore.serviceMode.set(mode)
            if (BackendState.status.value.state.canStop) {
                repository.reloadService()
            }
        }
    }

    Tray(
        icon = painterResource(Res.drawable.ic_service_active),
        tooltip = stringResource(Res.string.app_name),
        primaryAction = onOpenWindow,
        menuContent = {
            Item(
                label = serviceSummary.profileName ?: stringResource(Res.string.app_name),
                onClick = onOpenWindow,
            )
            Item(
                label = stringResource(
                    if (serviceSummary.state == ServiceState.Connected) {
                        Res.string.stop
                    } else {
                        Res.string.start
                    },
                ),
            ) {
                when (serviceSummary.state) {
                    ServiceState.Stopped -> repository.startService()
                    ServiceState.Idle, ServiceState.Connected -> repository.stopService()
                    else -> {}
                }
            }
            SubMenu(label = stringResource(Res.string.service_mode)) {
                CheckableItem(
                    label = stringResource(Res.string.service_mode_proxy),
                    checked = serviceMode == Key.MODE_PROXY,
                    onCheckedChange = { isSelected ->
                        if (isSelected) setServiceMode(Key.MODE_PROXY)
                    },
                )
                CheckableItem(
                    label = stringResource(Res.string.service_mode_vpn),
                    checked = serviceMode == Key.MODE_VPN,
                    onCheckedChange = { isSelected ->
                        if (isSelected) setServiceMode(Key.MODE_VPN)
                    },
                )
            }
            CheckableItem(
                label = stringResource(Res.string.system_proxy),
                checked = systemProxyEnabled && !hasInboundAuth,
                isEnabled = !hasInboundAuth,
                onCheckedChange = { enabled ->
                    scope.launch(Dispatchers.IO) {
                        DataStore.systemProxy.set(enabled)
                    }
                },
            )
            Item(
                label = stringResource(Res.string.copy_terminal_proxy),
                icon = painterResource(Res.drawable.content_copy),
            ) {
                scope.launch(Dispatchers.Default) {
                    val _ = setSystemClipboardPlainText(currentProxyEnvCommand())
                }
            }
            Item(
                label = stringResource(Res.string.exit),
                icon = painterResource(Res.drawable.close),
                onClick = onExit,
            )
        },
    )
}
