package fr.husi.ui

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.SavedStateConfiguration
import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.ui.jsoneditor.ConfigSchema
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic

@Serializable
sealed class NavRoutes : NavKey {

    companion object {
        val savedStateConfiguration
            get() = SavedStateConfiguration {
                serializersModule = SerializersModule {
                    polymorphic(NavKey::class) {
                        subclass(Configuration::class, Configuration.serializer())
                        subclass(Groups::class, Groups.serializer())
                        subclass(Route::class, Route.serializer())
                        subclass(Settings::class, Settings.serializer())
                        subclass(SettingsPage::class, SettingsPage.serializer())
                        subclass(Plugin::class, Plugin.serializer())
                        subclass(Log::class, Log.serializer())
                        subclass(Dashboard::class, Dashboard.serializer())
                        subclass(ToolsPage.Network::class, ToolsPage.Network.serializer())
                        subclass(ToolsPage.Backup::class, ToolsPage.Backup.serializer())
                        subclass(ToolsPage.Debug::class, ToolsPage.Debug.serializer())
                        subclass(ToolsPage.Stun::class, ToolsPage.Stun.serializer())
                        subclass(ToolsPage.GetCert::class, ToolsPage.GetCert.serializer())
                        subclass(ToolsPage.VPNScanner::class, ToolsPage.VPNScanner.serializer())
                        subclass(ToolsPage.NetworkQuality::class, ToolsPage.NetworkQuality.serializer())
                        subclass(ToolsPage.RuleSetMatch::class, ToolsPage.RuleSetMatch.serializer())
                        subclass(About::class, About.serializer())
                        subclass(Libraries::class, Libraries.serializer())
                        subclass(ProfileEditor::class, ProfileEditor.serializer())
                        subclass(AppManager::class, AppManager.serializer())
                        subclass(Assets::class, Assets.serializer())
                        subclass(AppList::class, AppList.serializer())
                        subclass(ConfigEditor::class, ConfigEditor.serializer())
                        subclass(SIP003Editor::class, SIP003Editor.serializer())
                        subclass(WireGuardPeerEditor::class, WireGuardPeerEditor.serializer())
                        subclass(AssetEdit::class, AssetEdit.serializer())
                        subclass(GroupSettings::class, GroupSettings.serializer())
                        subclass(RouteSettings::class, RouteSettings.serializer())
                        subclass(RemoteControl::class, RemoteControl.serializer())
                        subclass(RemoteServerEdit::class, RemoteServerEdit.serializer())
                        subclass(Tailscale.Endpoint::class, Tailscale.Endpoint.serializer())
                        subclass(Tailscale.Peer::class, Tailscale.Peer.serializer())
                        subclass(Tailscale.ExitNodePicker::class, Tailscale.ExitNodePicker.serializer())
                        subclass(Tailscale.TaildropInbox::class, Tailscale.TaildropInbox.serializer())
                        subclass(NetBird.Peer::class, NetBird.Peer.serializer())
                        subclass(NetBird.ExitNodePicker::class, NetBird.ExitNodePicker.serializer())
                        subclass(NetBird.Networks::class, NetBird.Networks.serializer())
                        subclass(VpnEndpoint::class, VpnEndpoint.serializer())
                    }
                }
            }
    }

    @Serializable
    data object Configuration : NavRoutes()

    @Serializable
    data object Groups : NavRoutes()

    @Serializable
    data object Route : NavRoutes()

    @Serializable
    data object Settings : NavRoutes()

    @Serializable
    data class SettingsPage(val kind: Kind) : NavRoutes() {
        @Serializable
        enum class Kind {
            General,
            Daemon,
            Route,
            Protocol,
            Dns,
            Inbound,
            Misc,
            Ntp,
            AppUpdate,
        }
    }

    @Serializable
    data object Plugin : NavRoutes()

    @Serializable
    data object Log : NavRoutes()

    @Serializable
    data object Dashboard : NavRoutes()

    @Serializable
    sealed class ToolsPage : NavRoutes() {
        @Serializable
        data object Network : ToolsPage()

        @Serializable
        data object Backup : ToolsPage()

        @Serializable
        data object Debug : ToolsPage()

        @Serializable
        data object Stun : ToolsPage()

        @Serializable
        data object GetCert : ToolsPage()

        @Serializable
        data object VPNScanner : ToolsPage()

        @Serializable
        data object NetworkQuality : ToolsPage()

        @Serializable
        data object RuleSetMatch : ToolsPage()

    }

    @Serializable
    data object About : NavRoutes()

    @Serializable
    data object Libraries : NavRoutes()

    @Serializable
    data class ProfileEditor(
        val type: Int,
        val id: Long = -1L,
        val subscription: Boolean = false,
    ) : NavRoutes()

    @Serializable
    data object AppManager : NavRoutes()

    @Serializable
    data object Assets : NavRoutes()

    @Serializable
    data class AppList(
        val initialPackages: Set<String> = emptySet(),
        val resultKey: String = initialPackages.hashCode().toString(),
    ) : NavRoutes()

    @Serializable
    data class ConfigEditor(
        val initialText: String = "",
        val resultKey: String,
        val schema: ConfigSchema? = ConfigSchema.CONFIG,
        val showPluginPlaceholders: Boolean = false,
    ) : NavRoutes()

    @Serializable
    data class SIP003Editor(
        val pluginName: String,
        val initialOpts: String,
        val resultKey: String,
    ) : NavRoutes()

    @Serializable
    data class WireGuardPeerEditor(
        val initialPeer: WireGuardPeer = WireGuardPeer(),
        val resultKey: String,
    ) : NavRoutes()

    @Serializable
    data class AssetEdit(
        val assetName: String = "",
        val resultKey: String = assetName,
    ) : NavRoutes()

    @Serializable
    data class GroupSettings(
        val groupId: Long = 0L,
    ) : NavRoutes()

    @Serializable
    data class RouteSettings(
        val routeId: Long = -1L,
        val useDraft: Boolean = false,
        val initialState: RouteSettingsUiState? = null,
    ) : NavRoutes()

    @Serializable
    data object RemoteControl : NavRoutes()

    @Serializable
    data class RemoteServerEdit(
        val id: Long = 0L,
    ) : NavRoutes()

    @Serializable
    sealed class Tailscale : NavRoutes() {
        @Serializable
        data class Endpoint(val endpointTag: String) : Tailscale()

        @Serializable
        data class Peer(
            val endpointTag: String,
            val peerId: String,
        ) : Tailscale()

        @Serializable
        data class ExitNodePicker(val endpointTag: String) : Tailscale()

        @Serializable
        data class TaildropInbox(val endpointTag: String) : Tailscale()
    }

    @Serializable
    sealed class NetBird : NavRoutes() {
        @Serializable
        data class Peer(
            val endpointTag: String,
            val publicKey: String,
        ) : NetBird()

        @Serializable
        data class ExitNodePicker(val endpointTag: String) : NetBird()

        @Serializable
        data class Networks(val endpointTag: String) : NetBird()
    }

    @Serializable
    data class VpnEndpoint(val endpointTag: String) : NavRoutes()

}
