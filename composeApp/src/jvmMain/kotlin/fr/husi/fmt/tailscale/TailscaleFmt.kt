package fr.husi.fmt.tailscale

import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.toLegacyListable
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.listByLineOrComma
import fr.husi.platform.PlatformInfo

fun buildSingBoxEndpointTailscaleBean(
    bean: TailscaleBean,
    extraRoutes: List<String> = emptyList(),
): SingBoxOptions.Endpoint_TailscaleOptions {
    return SingBoxOptions.Endpoint_TailscaleOptions().apply {
        type = SingBoxConstants.TYPE_TAILSCALE
        congestion_control = bean.congestionControl.blankAsNull()
        state_directory = bean.stateDirectory.blankAsNull()
        auth_key = bean.authKey.blankAsNull()
        control_url = bean.controlURL.blankAsNull()
        ephemeral = bean.ephemeral.takeIf { it }
        hostname = bean.hostname.blankAsNull()
        accept_routes = bean.acceptRoutes.takeIf { it }
        exit_node = bean.exitNode.blankAsNull()
        exit_node_allow_lan_access = bean.exitNodeAllowLANAccess.takeIf { it }
        advertise_routes = (bean.advertiseRoutes.blankAsNull()?.listByLineOrComma().orEmpty() + extraRoutes)
            .distinct()
            .takeIf { it.isNotEmpty() }
            ?.toListable()
        advertise_exit_node = bean.advertiseExitNode.takeIf { it }
        advertise_tags = bean.advertiseTags.blankAsNull()?.listByLineOrComma()?.toLegacyListable()
        listen_port = bean.listenPort.takeIf { it > 0 }
        if (!PlatformInfo.isAndroid) {
            taildrop_directory = bean.taildropDirectory.blankAsNull()
            if (bean.sshServer) {
                ssh_server = SingBoxOptions.TailscaleSSHServerOptions().apply {
                    enabled = true
                }
            }
        }
    }
}

