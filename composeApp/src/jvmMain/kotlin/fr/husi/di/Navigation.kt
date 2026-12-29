@file:OptIn(KoinExperimentalAPI::class)

package fr.husi.di

import androidx.navigation3.runtime.result.LocalResultEventBus
import fr.husi.ui.AboutScreen
import fr.husi.ui.AssetEditScreen
import fr.husi.ui.AssetsScreen
import fr.husi.ui.GroupScreen
import fr.husi.ui.GroupSettingsScreen
import fr.husi.ui.LibrariesScreen
import fr.husi.ui.LocalNavigator
import fr.husi.ui.log.LogcatScreen
import fr.husi.ui.MainScreenScope
import fr.husi.ui.MainViewModel
import fr.husi.compose.SnackbarEmitter
import fr.husi.ui.NavRoutes
import fr.husi.ui.PluginScreen
import fr.husi.ui.ProfilePickerController
import fr.husi.ui.RouteScreen
import fr.husi.ui.RouteSettingsScreen
import fr.husi.ui.configuration.ConfigurationScreen
import fr.husi.ui.dashboard.DashboardScreen
import fr.husi.ui.jsoneditor.ConfigEditScreen
import fr.husi.ui.profile.ProfileEditorResult
import fr.husi.ui.profile.ProfileEditorScreen
import fr.husi.ui.profile.SIP003EditorScreen
import fr.husi.ui.profile.WireGuardPeerEditorScreen
import fr.husi.ui.remote.RemoteControlScreen
import fr.husi.ui.remote.RemoteServerEditScreen
import fr.husi.ui.settings.SettingsPageScreen
import fr.husi.ui.settings.SettingsScreen
import fr.husi.ui.tailscale.TaildropInboxScreen
import fr.husi.ui.tailscale.TailscaleEndpointScreen
import fr.husi.ui.tailscale.TailscaleExitNodeScreen
import fr.husi.ui.tailscale.TailscalePeerScreen
import fr.husi.ui.tools.BackupScreen
import fr.husi.ui.tools.DebugScreen
import fr.husi.ui.tools.GetCertScreen
import fr.husi.ui.tools.NetworkQualityScreen
import fr.husi.ui.tools.NetworkScreen
import fr.husi.ui.tools.RuleSetMatchScreen
import fr.husi.ui.tools.StunScreen
import fr.husi.ui.vpn.NetBirdExitNodeScreen
import fr.husi.ui.vpn.NetBirdNetworksScreen
import fr.husi.ui.vpn.NetBirdPeerScreen
import fr.husi.ui.vpn.VpnEndpointScreen
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.dsl.scopedOf
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.dsl.onClose

internal val commonNavigationModule = module {
    scope<MainScreenScope> {
        scopedOf(::MainViewModel) onClose { it?.close() }
        scopedOf(::ProfilePickerController)
        scopedOf(::SnackbarEmitter)

        navigation<NavRoutes.Configuration> { _ ->
            val viewModel = get<MainViewModel>()
            val navigator = LocalNavigator.current
            ConfigurationScreen(
                mainViewModel = viewModel,
                onOpenGroups = { navigator.navigateTo(NavRoutes.Groups) },
                onOpenGroupSettings = { groupId ->
                    navigator.navigateTo(NavRoutes.GroupSettings(groupId = groupId))
                },
                onOpenProfileEditor = navigator::navigateTo,
            )
        }

        navigation<NavRoutes.Groups> { _ ->
            val viewModel = get<MainViewModel>()
            val navigator = LocalNavigator.current
            GroupScreen(
                mainViewModel = viewModel,
                onBackPress = { navigator.popBackStack() },
                openGroupSettings = { groupId ->
                    navigator.navigateTo(NavRoutes.GroupSettings(groupId = groupId))
                },
            )
        }

        navigation<NavRoutes.Route> { _ ->
            val navigator = LocalNavigator.current
            RouteScreen(
                openRouteSettings = { routeId ->
                    navigator.navigateTo(NavRoutes.RouteSettings(routeId = routeId))
                },
                openAssets = {
                    navigator.navigateTo(NavRoutes.Assets)
                },
            )
        }

        navigation<NavRoutes.Settings> { _ ->
            val navigator = LocalNavigator.current
            SettingsScreen(
                openSettingsPage = { kind ->
                    navigator.navigateTo(NavRoutes.SettingsPage(kind))
                },
                openTool = navigator::navigateTo,
                openPlugin = { navigator.navigateTo(NavRoutes.Plugin) },
                openAbout = { navigator.navigateTo(NavRoutes.About) },
                openRemoteControl = { navigator.navigateTo(NavRoutes.RemoteControl) },
            )
        }

        navigation<NavRoutes.RemoteControl> { _ ->
            val navigator = LocalNavigator.current
            RemoteControlScreen(
                onBackPress = { navigator.popBackStack() },
                onEditServer = { id ->
                    navigator.navigateTo(NavRoutes.RemoteServerEdit(id = id))
                },
            )
        }

        navigation<NavRoutes.RemoteServerEdit> { route ->
            val navigator = LocalNavigator.current
            RemoteServerEditScreen(
                serverId = route.id,
                onBackPress = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.SettingsPage> { route ->
            val navigator = LocalNavigator.current
            SettingsPageScreen(
                kind = route.kind,
                onBackPress = { navigator.popBackStack() },
                openAppManager = { navigator.navigateTo(NavRoutes.AppManager) },
            )
        }

        navigation<NavRoutes.Plugin> { _ ->
            val navigator = LocalNavigator.current
            PluginScreen(
                onBackPress = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.Log> { _ ->
            val navigator = LocalNavigator.current
            LogcatScreen(
                onOpenRemoteControl = { navigator.navigateTo(NavRoutes.RemoteControl) },
            )
        }

        navigation<NavRoutes.Dashboard> { _ ->
            val navigator = LocalNavigator.current
            DashboardScreen(
                vpnController = get(),
                openRouteSettings = { initialState ->
                    navigator.navigateTo(
                        NavRoutes.RouteSettings(
                            routeId = -1L,
                            useDraft = true,
                            initialState = initialState,
                        ),
                    )
                },
                onOpenRemoteControl = { navigator.navigateTo(NavRoutes.RemoteControl) },
                onOpenTailscaleEndpoint = { tag ->
                    navigator.navigateTo(NavRoutes.Tailscale.Endpoint(tag))
                },
                onOpenVpnEndpoint = { tag ->
                    navigator.navigateTo(NavRoutes.VpnEndpoint(tag))
                },
            )
        }

        navigation<NavRoutes.VpnEndpoint> { route ->
            val navigator = LocalNavigator.current
            VpnEndpointScreen(
                endpointTag = route.endpointTag,
                onBackPress = navigator::popBackStack,
                onOpenNetBirdPeer = { publicKey ->
                    navigator.navigateTo(NavRoutes.NetBird.Peer(route.endpointTag, publicKey))
                },
                onOpenNetBirdExitNode = {
                    navigator.navigateTo(NavRoutes.NetBird.ExitNodePicker(route.endpointTag))
                },
                onOpenNetBirdNetworks = {
                    navigator.navigateTo(NavRoutes.NetBird.Networks(route.endpointTag))
                },
            )
        }

        navigation<NavRoutes.NetBird.Peer> { route ->
            val navigator = LocalNavigator.current
            NetBirdPeerScreen(
                endpointTag = route.endpointTag,
                publicKey = route.publicKey,
                onBackPress = navigator::popBackStack,
            )
        }

        navigation<NavRoutes.NetBird.ExitNodePicker> { route ->
            val navigator = LocalNavigator.current
            NetBirdExitNodeScreen(
                endpointTag = route.endpointTag,
                onBackPress = navigator::popBackStack,
            )
        }

        navigation<NavRoutes.NetBird.Networks> { route ->
            val navigator = LocalNavigator.current
            NetBirdNetworksScreen(
                endpointTag = route.endpointTag,
                onBackPress = navigator::popBackStack,
            )
        }

        navigation<NavRoutes.Tailscale.Endpoint> { route ->
            val navigator = LocalNavigator.current
            TailscaleEndpointScreen(
                endpointTag = route.endpointTag,
                onBackPress = navigator::popBackStack,
                onOpenPeer = { peerId ->
                    navigator.navigateTo(NavRoutes.Tailscale.Peer(route.endpointTag, peerId))
                },
                onOpenExitNode = {
                    navigator.navigateTo(NavRoutes.Tailscale.ExitNodePicker(route.endpointTag))
                },
                onOpenInbox = {
                    navigator.navigateTo(NavRoutes.Tailscale.TaildropInbox(route.endpointTag))
                },
            )
        }

        navigation<NavRoutes.Tailscale.Peer> { route ->
            val navigator = LocalNavigator.current
            TailscalePeerScreen(
                endpointTag = route.endpointTag,
                peerId = route.peerId,
                onBackPress = navigator::popBackStack,
            )
        }

        navigation<NavRoutes.Tailscale.ExitNodePicker> { route ->
            val navigator = LocalNavigator.current
            TailscaleExitNodeScreen(
                endpointTag = route.endpointTag,
                onBackPress = navigator::popBackStack,
            )
        }

        navigation<NavRoutes.Tailscale.TaildropInbox> { route ->
            val navigator = LocalNavigator.current
            TaildropInboxScreen(
                endpointTag = route.endpointTag,
                onBackPress = navigator::popBackStack,
            )
        }

        navigation<NavRoutes.ProfileEditor> { route ->
            val navigator = LocalNavigator.current
            val profilePickerController = get<ProfilePickerController>()
            val resultBus = LocalResultEventBus.current
            ProfileEditorScreen(
                type = route.type,
                profileId = route.id,
                isSubscription = route.subscription,
                onOpenProfileSelect = profilePickerController::open,
                onOpenConfigEditor = navigator::navigateTo,
                onOpenSIP003Editor = navigator::navigateTo,
                onOpenWireGuardPeerEditor = navigator::navigateTo,
                onResult = { updated ->
                    resultBus.sendResult(result = ProfileEditorResult(profileId = route.id, updated = updated))
                    navigator.popBackStack()
                },
            )
        }

        navigation<NavRoutes.GroupSettings> { route ->
            val navigator = LocalNavigator.current
            GroupSettingsScreen(
                groupId = route.groupId,
                onBackPress = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.RouteSettings> { route ->
            val navigator = LocalNavigator.current
            val profilePickerController = get<ProfilePickerController>()
            RouteSettingsScreen(
                routeId = route.routeId,
                initialState = route.initialState.takeIf { route.useDraft },
                onBackPress = { navigator.popBackStack() },
                onSaved = { navigator.popBackStack() },
                onOpenProfileSelect = profilePickerController::open,
                onOpenAppList = navigator::navigateTo,
                onOpenConfigEditor = navigator::navigateTo,
            )
        }

        navigation<NavRoutes.ConfigEditor> { route ->
            val navigator = LocalNavigator.current
            ConfigEditScreen(
                initialText = route.initialText,
                resultKey = route.resultKey,
                schema = route.schema,
                showPluginPlaceholders = route.showPluginPlaceholders,
                onBack = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.SIP003Editor> { route ->
            val navigator = LocalNavigator.current
            SIP003EditorScreen(
                pluginName = route.pluginName,
                initialOpts = route.initialOpts,
                resultKey = route.resultKey,
                onBack = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.WireGuardPeerEditor> { route ->
            val navigator = LocalNavigator.current
            WireGuardPeerEditorScreen(
                initialPeer = route.initialPeer,
                resultKey = route.resultKey,
                onBack = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.Assets> { _ ->
            val navigator = LocalNavigator.current
            AssetsScreen(
                onBackPress = { navigator.popBackStack() },
                onOpenAssetEditor = navigator::navigateTo,
            )
        }

        navigation<NavRoutes.AssetEdit> { route ->
            val navigator = LocalNavigator.current
            AssetEditScreen(
                assetName = route.assetName,
                resultKey = route.resultKey,
                onBack = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.ToolsPage.Network> { _ ->
            val navigator = LocalNavigator.current
            NetworkScreen(
                onBackPress = { navigator.popBackStack() },
                onOpenTool = navigator::navigateTo,
            )
        }

        navigation<NavRoutes.ToolsPage.Backup> { _ ->
            val navigator = LocalNavigator.current
            BackupScreen(
                onBackPress = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.ToolsPage.Debug> { _ ->
            val navigator = LocalNavigator.current
            DebugScreen(
                onBackPress = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.ToolsPage.Stun> { _ ->
            val navigator = LocalNavigator.current
            StunScreen(
                onBackPress = { navigator.popBackStack() },
                onOpenRemoteControl = { navigator.navigateTo(NavRoutes.RemoteControl) },
            )
        }

        navigation<NavRoutes.ToolsPage.GetCert> { _ ->
            val navigator = LocalNavigator.current
            GetCertScreen(
                onBack = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.ToolsPage.NetworkQuality> { _ ->
            val navigator = LocalNavigator.current
            NetworkQualityScreen(
                onBackPress = { navigator.popBackStack() },
                onOpenRemoteControl = { navigator.navigateTo(NavRoutes.RemoteControl) },
            )
        }

        navigation<NavRoutes.ToolsPage.RuleSetMatch> { _ ->
            val navigator = LocalNavigator.current
            RuleSetMatchScreen(
                onBackPress = { navigator.popBackStack() },
            )
        }

        navigation<NavRoutes.About> { _ ->
            val navigator = LocalNavigator.current
            AboutScreen(
                onBackPress = { navigator.popBackStack() },
                onNavigateToLibraries = {
                    navigator.navigateTo(NavRoutes.Libraries)
                },
            )
        }

        navigation<NavRoutes.Libraries> { _ ->
            val navigator = LocalNavigator.current
            LibrariesScreen(
                onBackPress = { navigator.popBackStack() },
            )
        }
    }
}
