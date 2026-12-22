@file:OptIn(ExperimentalStdlibApi::class)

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ernestoyaquello.dragdropswipelazycolumn.AllowedSwipeDirections
import com.ernestoyaquello.dragdropswipelazycolumn.DragDropSwipeLazyColumn
import com.ernestoyaquello.dragdropswipelazycolumn.DraggableSwipeableItem
import com.ernestoyaquello.dragdropswipelazycolumn.config.DraggableSwipeableItemColors
import fr.husi.compose.MaskedIcon
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.TooltipIconButton
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.database.displayType
import fr.husi.fmt.OutboundRefParameters
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.add_profile
import fr.husi.resources.chain_first_hop_only
import fr.husi.resources.chain_settings
import fr.husi.resources.delete
import fr.husi.resources.drag_indicator
import fr.husi.resources.edit
import fr.husi.resources.emoji_symbols
import fr.husi.resources.outbound_parameters
import fr.husi.resources.profile_name
import fr.husi.resources.settings
import fr.husi.ui.NavRoutes
import fr.husi.ui.OpenProfilePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

private data class ChainHopParameterEdit(
    val index: Int,
    val entity: ProxyEntity,
    val initialParameters: OutboundRefParameters,
    val isReplacingProfile: Boolean,
)

@Composable
fun ChainSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onOpenProfileSelect: OpenProfilePicker,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: ChainSettingsViewModel =
        profileEditorViewModel(profileId = profileId, isSubscription = isSubscription) {
            ChainSettingsViewModel()
        }
    val coroutineScope = rememberCoroutineScope()
    var parameterEdit by remember { mutableStateOf<ChainHopParameterEdit?>(null) }

    ProfileSettingsScreenScaffold(
        title = Res.string.chain_settings,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, _ ->
        chainSettings(
            uiState = uiState as ChainUiState,
            viewModel = viewModel,
            onAdd = {
                viewModel.replacing = -1
                onOpenProfileSelect(null) { id ->
                    coroutineScope.launch {
                        val profile = withContext(Dispatchers.IO) {
                            ProfileManager.getProfile(id)
                        } ?: return@launch
                        if (profile.shouldPromptOutboundParametersOnAdd()) {
                            parameterEdit = ChainHopParameterEdit(
                                index = -1,
                                entity = profile,
                                initialParameters = OutboundRefParameters.EMPTY,
                                isReplacingProfile = true,
                            )
                        } else {
                            viewModel.replacing = -1
                            viewModel.onSelectProfile(id)
                        }
                    }
                }
            },
            onReplace = { index, hop ->
                viewModel.replacing = index
                onOpenProfileSelect(hop.entity.id.takeIf { it > 0 }) { id ->
                    coroutineScope.launch {
                        val profile = withContext(Dispatchers.IO) {
                            ProfileManager.getProfile(id)
                        } ?: return@launch
                        val initialParameters = if (profile.id == hop.entity.id) {
                            hop.outboundParameters
                        } else {
                            OutboundRefParameters.EMPTY
                        }
                        if (profile.shouldPromptOutboundParametersOnAdd()) {
                            parameterEdit = ChainHopParameterEdit(
                                index = index,
                                entity = profile,
                                initialParameters = initialParameters,
                                isReplacingProfile = true,
                            )
                        } else {
                            viewModel.replacing = index
                            viewModel.onSelectProfile(id)
                        }
                    }
                }
            },
            onEditParameters = { index, hop ->
                parameterEdit = ChainHopParameterEdit(
                    index = index,
                    entity = hop.entity,
                    initialParameters = hop.outboundParameters,
                    isReplacingProfile = false,
                )
            },
        )
    }

    parameterEdit?.let { edit ->
        OutboundRefParameterDialog(
            entity = edit.entity,
            initialParameters = edit.initialParameters,
            onDismissRequest = { parameterEdit = null },
            onConfirm = { parameters ->
                parameterEdit = null
                if (edit.isReplacingProfile) {
                    viewModel.replacing = edit.index
                    viewModel.onSelectProfile(edit.entity.id, parameters)
                } else {
                    viewModel.setHopParameters(edit.index, parameters)
                }
            },
        )
    }
}

private fun LazyListScope.chainSettings(
    uiState: ChainUiState,
    viewModel: ChainSettingsViewModel,
    onAdd: () -> Unit,
    onReplace: (index: Int, hop: ChainHopUiItem) -> Unit,
    onEditParameters: (index: Int, hop: ChainHopUiItem) -> Unit,
) {
    preferenceGroup(key = "name") {
        TextFieldPreference(
            value = uiState.name,
            onValueChange = { viewModel.setName(it) },
            title = { Text(stringResource(Res.string.profile_name)) },
            textToValue = { it },
            icon = { MaskedIcon(Res.drawable.emoji_symbols) },
            summary = { Text(contentOrUnset(uiState.name)) },
            valueToText = { it },
        )
    }

    item("add_profile") {
        ElevatedCard(
            onClick = onAdd,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            colors =
                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Text(
                text = stringResource(Res.string.add_profile),
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
            )
        }
    }

    item("list") {
        val density = LocalDensity.current
        val windowInfo = LocalWindowInfo.current
        val maxHeight =
            with(density) { windowInfo.containerSize.height.toDp() }.takeIf { it > 0.dp } ?: 480.dp
        DragDropSwipeLazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight),
            items = uiState.hops,
            key = { it.key },
            contentType = { 0 },
            userScrollEnabled = false,
            onIndicesChangedViaDragAndDrop = { viewModel.submitReorder(it) },
        ) { i, hop ->
            DraggableSwipeableItem(
                modifier = Modifier.animateDraggableSwipeableItem(),
                colors =
                    DraggableSwipeableItemColors.createRemembered(
                        containerBackgroundColor = Color.Transparent,
                        containerBackgroundColorWhileDragged = Color.Transparent,
                    ),
                allowedSwipeDirections = AllowedSwipeDirections.None,
            ) {
                val canEditParameters = hop.entity.canEditOutboundParameters(hop.outboundParameters)
                ChainProfileCard(
                    hop = hop,
                    invalidPosition = i > 0 && hop.entity.requiresFirstHop,
                    onReplace = { onReplace(i, hop) },
                    onRemove = { viewModel.remove(i) },
                    dragHandleModifier = Modifier.dragDropModifier(),
                    onEditParameters = ifOrNull(canEditParameters) {
                        { onEditParameters(i, hop) }
                    },
                )
            }
        }
    }
}

@Composable
private fun ChainProfileCard(
    hop: ChainHopUiItem,
    invalidPosition: Boolean,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    dragHandleModifier: Modifier,
    modifier: Modifier = Modifier,
    onEditParameters: (() -> Unit)? = null,
) {
    val profile = hop.entity
    val paramSummary = outboundRefParameterSummary(profile, hop.outboundParameters)
    val summary = if (paramSummary != null) {
        "${profile.displayType()} · $paramSummary"
    } else {
        profile.displayType()
    }
    ElevatedCard(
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
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 0.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = profile.displayName(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (onEditParameters != null) {
                        TooltipIconButton(
                            onClick = onEditParameters,
                            icon = vectorResource(Res.drawable.settings),
                            contentDescription = stringResource(Res.string.outbound_parameters),
                            colors = IconButtonDefaults.iconButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        )
                    }
                    TooltipIconButton(
                        onClick = onReplace,
                        icon = vectorResource(Res.drawable.edit),
                        contentDescription = stringResource(Res.string.edit),
                        colors =
                            IconButtonDefaults.iconButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                    )
                    TooltipIconButton(
                        onClick = onRemove,
                        icon = vectorResource(Res.drawable.delete),
                        contentDescription = stringResource(Res.string.delete),
                        colors =
                            IconButtonDefaults.iconButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = summary,
                    modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.outline,
                )
                if (invalidPosition) {
                    Text(
                        text = stringResource(Res.string.chain_first_hop_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
