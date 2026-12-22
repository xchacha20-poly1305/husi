package fr.husi.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.result.ResultEffect
import com.ernestoyaquello.dragdropswipelazycolumn.AllowedSwipeDirections
import com.ernestoyaquello.dragdropswipelazycolumn.DragDropSwipeLazyColumn
import com.ernestoyaquello.dragdropswipelazycolumn.DraggableSwipeableItem
import com.ernestoyaquello.dragdropswipelazycolumn.config.DraggableSwipeableItemColors
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.TooltipIconButton
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.custom_plugin_approved_ids_add
import fr.husi.resources.delete
import fr.husi.resources.domain
import fr.husi.resources.drag_indicator
import fr.husi.resources.edit
import fr.husi.resources.emoji_symbols
import fr.husi.resources.listen_port
import fr.husi.resources.mtu
import fr.husi.resources.profile_config
import fr.husi.resources.profile_name
import fr.husi.resources.proxy_cat
import fr.husi.resources.public_icon
import fr.husi.resources.ssh_private_key
import fr.husi.resources.stream
import fr.husi.resources.peers
import fr.husi.resources.vpn_key
import fr.husi.resources.wireguard_local_address
import fr.husi.ui.NavRoutes
import kotlin.random.Random
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
fun WireGuardSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
    onOpenWireGuardPeerEditor: (NavRoutes.WireGuardPeerEditor) -> Unit,
) {
    val viewModel: WireGuardSettingsViewModel = profileEditorViewModel(
        profileId = profileId,
        isSubscription = isSubscription,
    ) {
        WireGuardSettingsViewModel()
    }

    val peerEditorResultKey = rememberSaveable {
        val number = viewModel.editingId.takeIf { it >= 0 } ?: Random.nextLong()
        "wireguard-peer-editor-$number"
    }
    ResultEffect<WireGuardPeer>(resultKey = peerEditorResultKey) { peer ->
        viewModel.onPeerEdited(peer)
    }

    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, _ ->
        wireGuardSettings(
            uiState = uiState as WireGuardUiState,
            viewModel = viewModel,
            onAddPeer = {
                viewModel.editingPeerIndex = -1
                onOpenWireGuardPeerEditor(
                    NavRoutes.WireGuardPeerEditor(
                        initialPeer = WireGuardPeer(),
                        resultKey = peerEditorResultKey,
                    ),
                )
            },
            onEditPeer = { index, peer ->
                viewModel.editingPeerIndex = index
                onOpenWireGuardPeerEditor(
                    NavRoutes.WireGuardPeerEditor(
                        initialPeer = peer,
                        resultKey = peerEditorResultKey,
                    ),
                )
            },
        )
    }
}

private fun LazyListScope.wireGuardSettings(
    uiState: WireGuardUiState,
    viewModel: WireGuardSettingsViewModel,
    onAddPeer: () -> Unit,
    onEditPeer: (index: Int, peer: WireGuardPeer) -> Unit,
) {
    preferenceGroup(key = "name") {
        TextFieldPreference(
            value = uiState.name,
            onValueChange = { viewModel.setName(it) },
            title = { Text(stringResource(Res.string.profile_name)) },
            textToValue = { it },
            icon = {
                MaskedIcon(
                    Res.drawable.emoji_symbols,
                    color = IconMaskColors.IconCyan,
                )
            },
            summary = { Text(contentOrUnset(uiState.name)) },
            valueToText = { it },
        )
    }

    item("category_proxy") {
        PreferenceCategory(text = { Text(stringResource(Res.string.proxy_cat)) })
    }
    preferenceGroup(key = "interface") {
        TextFieldPreference(
            value = uiState.localAddress,
            onValueChange = { viewModel.setLocalAddress(it) },
            title = { Text(stringResource(Res.string.wireguard_local_address)) },
            textToValue = { it },
            icon = {
                MaskedIcon(
                    Res.drawable.domain,
                    color = IconMaskColors.IconLavender,
                )
            },
            summary = { Text(contentOrUnset(uiState.localAddress)) },
            valueToText = { it },
            textField = { state, onOk ->
                MultilineTextField(state, onOk)
            },
        )
        PasswordPreference(
            value = uiState.privateKey,
            onValueChange = { viewModel.setPrivateKey(it) },
            title = { Text(stringResource(Res.string.ssh_private_key)) },
            icon = {
                MaskedIcon(
                    Res.drawable.vpn_key,
                    color = IconMaskColors.IconLightGreen,
                    shape = IconMaskShapes.credential(),
                )
            },
        )
        TextFieldPreference(
            value = uiState.mtu,
            onValueChange = { viewModel.setMtu(it) },
            title = { Text(stringResource(Res.string.mtu)) },
            textToValue = { it.toIntOrNull() ?: 1420 },
            icon = {
                MaskedIcon(
                    Res.drawable.public_icon,
                    color = IconMaskColors.IconLightYellow,
                )
            },
            summary = { Text(contentOrUnset(uiState.mtu.toString())) },
            valueToText = { it.toString() },
            textField = { state, onOk ->
                UIntegerTextField(state, onOk)
            },
        )
        TextFieldPreference(
            value = uiState.listenPort,
            onValueChange = { viewModel.setListenPort(it) },
            title = { Text(stringResource(Res.string.listen_port)) },
            textToValue = { it.toIntOrNull() ?: 0 },
            icon = {
                MaskedIcon(
                    Res.drawable.stream,
                    color = IconMaskColors.IconLightBlue,
                )
            },
            summary = { Text(contentOrUnset(uiState.listenPort)) },
            valueToText = { it.toString() },
            textField = { state, onOk ->
                UIntegerTextField(state, onOk)
            },
        )
    }

    item("category_peers") {
        PreferenceCategory(text = { Text(stringResource(Res.string.peers)) })
    }
    item("add_peer") {
        ElevatedCard(
            onClick = onAddPeer,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        ) {
            Text(
                text = stringResource(Res.string.custom_plugin_approved_ids_add),
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
            )
        }
    }
    item("peers_list") {
        val density = LocalDensity.current
        val windowInfo = LocalWindowInfo.current
        val maxHeight =
            with(density) { windowInfo.containerSize.height.toDp() }.takeIf { it > 0.dp } ?: 480.dp
        DragDropSwipeLazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight),
            items = uiState.peers,
            key = { it.id },
            contentType = { 0 },
            userScrollEnabled = false,
            onIndicesChangedViaDragAndDrop = { viewModel.submitPeerReorder(it) },
        ) { i, item ->
            DraggableSwipeableItem(
                modifier = Modifier.animateDraggableSwipeableItem(),
                colors = DraggableSwipeableItemColors.createRemembered(
                    containerBackgroundColor = Color.Transparent,
                    containerBackgroundColorWhileDragged = Color.Transparent,
                ),
                allowedSwipeDirections = AllowedSwipeDirections.None,
            ) {
                WireGuardPeerCard(
                    peer = item.peer,
                    onEdit = { onEditPeer(i, item.peer) },
                    onRemove = { viewModel.removePeer(i) },
                    dragHandleModifier = Modifier.dragDropModifier(),
                )
            }
        }
    }
}

@Composable
private fun WireGuardPeerCard(
    peer: WireGuardPeer,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    dragHandleModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        onClick = onEdit,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = vectorResource(Res.drawable.drag_indicator),
                contentDescription = "Drag to reorder",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .size(40.dp)
                    .padding(8.dp)
                    .then(dragHandleModifier),
            )
            Column(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
                val peerTag = peer.tag.trim()
                val displayAddress = peer.displayAddress()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 0.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = peerTag.ifEmpty { contentOrUnset(displayAddress) },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TooltipIconButton(
                        onClick = onEdit,
                        icon = vectorResource(Res.drawable.edit),
                        contentDescription = stringResource(Res.string.edit),
                        colors = IconButtonDefaults.iconButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                    TooltipIconButton(
                        onClick = onRemove,
                        icon = vectorResource(Res.drawable.delete),
                        contentDescription = stringResource(Res.string.delete),
                        colors = IconButtonDefaults.iconButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                }

                if (peerTag.isNotEmpty() && displayAddress.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = displayAddress,
                        modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (peer.publicKey.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = peer.publicKey,
                        modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
