@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.vpn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.resources.Res
import fr.husi.resources.netbird_networks
import fr.husi.resources.route
import org.jetbrains.compose.resources.stringResource

@Composable
fun NetBirdNetworksContent(
    endpointTag: String,
    control: NetBirdControl?,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (control == null) {
        LaunchedEffect(Unit) {
            onBackPress()
        }
        return
    }
    val holder = rememberNetBirdStatusHolder(endpointTag, control)
    val state = holder.state
    val networks = state.endpoint?.networks.orEmpty()
    if (networks.isEmpty() || state.suspended) {
        if (state.endpoint != null || state.subscriptionEnded || state.subscriptionError != null) {
            LaunchedEffect(state.endpoint, state.suspended, state.subscriptionEnded, state.subscriptionError) {
                onBackPress()
            }
        }
        return
    }

    NetBirdScreenScaffold(
        title = stringResource(Res.string.netbird_networks),
        onBackPress = onBackPress,
        modifier = modifier,
    ) {
        preferenceGroup {
            for (network in networks) {
                item("network:${network.id}", PreferenceType.SWITCH) {
                    val enabled = state.isEnabled(network)
                    val routes = network.routes.flatMap { route ->
                        if (route.prefix.isEmpty()) {
                            route.domains
                        } else {
                            listOf(route.prefix)
                        }
                    }
                    val active = network.routes.any { route ->
                        route.activePeer.isNotEmpty()
                    }
                    SwitchPreference(
                        value = enabled,
                        onValueChange = { checked -> holder.setNetwork(network.id, checked) },
                        title = { Text(network.id) },
                        summary = ifOrNull(routes.isNotEmpty()) {
                            { Text(routes.joinToString(", ")) }
                        },
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.route,
                                color = if (active) {
                                    IconMaskColors.IconLightGreen
                                } else {
                                    IconMaskColors.IconWarmGray
                                },
                                shape = IconMaskShapes.route(),
                            )
                        },
                    )
                }
            }
        }
    }
}
