@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.profile

import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ernestoyaquello.dragdropswipelazycolumn.AllowedSwipeDirections
import com.ernestoyaquello.dragdropswipelazycolumn.DragDropSwipeLazyColumn
import com.ernestoyaquello.dragdropswipelazycolumn.DraggableSwipeableItem
import com.ernestoyaquello.dragdropswipelazycolumn.config.DraggableSwipeableItemColors
import fr.husi.compose.DropDownSelector
import fr.husi.compose.DurationTextField
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.ScrollableDialog
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.TooltipIconButton
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.DropdownMenu
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.database.ProxyGroup
import fr.husi.database.displayType
import fr.husi.fmt.OutboundRefParameters
import fr.husi.fmt.internal.ProxySetBean
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.action_balancer
import fr.husi.resources.action_selector
import fr.husi.resources.action_urltest
import fr.husi.resources.add_group
import fr.husi.resources.add_profile
import fr.husi.resources.add_proxy_set_members
import fr.husi.resources.add_source
import fr.husi.resources.cancel
import fr.husi.resources.cast_connected
import fr.husi.resources.connection_test_url
import fr.husi.resources.delete
import fr.husi.resources.drag_indicator
import fr.husi.resources.edit
import fr.husi.resources.emoji_emotions
import fr.husi.resources.emoji_symbols
import fr.husi.resources.filter_regex
import fr.husi.resources.flip_camera_android
import fr.husi.resources.group_settings
import fr.husi.resources.idle_timeout
import fr.husi.resources.interrupt_exist_connections
import fr.husi.resources.management
import fr.husi.resources.menu_group
import fr.husi.resources.not_set
import fr.husi.resources.ok
import fr.husi.resources.outbound_parameters
import fr.husi.resources.photo_camera
import fr.husi.resources.profile_name
import fr.husi.resources.proxy_set
import fr.husi.resources.proxy_set_members
import fr.husi.resources.rotate_interval
import fr.husi.resources.settings
import fr.husi.resources.stop
import fr.husi.resources.urltest_interval
import fr.husi.resources.urltest_tolerance
import fr.husi.resources.widgets
import fr.husi.ui.NavRoutes
import fr.husi.ui.OpenProfilePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** A provider being added (negative [index]) or edited in a dialog. */
private sealed interface ProviderEdit {
    val index: Int

    data class Group(override val index: Int, val item: ProviderUiItem.Group?) : ProviderEdit

    data class Members(override val index: Int, val item: ProviderUiItem.Members?) : ProviderEdit

    data class SingleParameters(
        override val index: Int,
        val entity: ProxyEntity,
        val initialParameters: OutboundRefParameters,
        val isReplacingProfile: Boolean,
    ) : ProviderEdit
}

@Composable
fun ProxySetSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onOpenProfileSelect: OpenProfilePicker,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: ProxySetSettingsViewModel =
        profileEditorViewModel(profileId = profileId, isSubscription = isSubscription) {
            ProxySetSettingsViewModel()
        }
    val coroutineScope = rememberCoroutineScope()
    var providerEdit by remember { mutableStateOf<ProviderEdit?>(null) }

    ProfileSettingsScreenScaffold(
        title = Res.string.group_settings,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, _ ->
        proxySetSettings(
            uiState = uiState as ProxySetUiState,
            viewModel = viewModel,
            onAddProfile = {
                viewModel.replacing = -1
                onOpenProfileSelect(null) { id ->
                    coroutineScope.launch {
                        val profile = withContext(Dispatchers.IO) {
                            ProfileManager.getProfile(id)
                        } ?: return@launch
                        if (profile.shouldPromptOutboundParametersOnAdd()) {
                            providerEdit = ProviderEdit.SingleParameters(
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
            onReplaceProfile = { index, current ->
                viewModel.replacing = index
                onOpenProfileSelect(current.entity.id.takeIf { it > 0 }) { id ->
                    coroutineScope.launch {
                        val profile = withContext(Dispatchers.IO) {
                            ProfileManager.getProfile(id)
                        } ?: return@launch
                        val initialParameters = if (profile.id == current.entity.id) {
                            current.outboundParameters
                        } else {
                            OutboundRefParameters.EMPTY
                        }
                        if (profile.shouldPromptOutboundParametersOnAdd()) {
                            providerEdit = ProviderEdit.SingleParameters(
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
            onEditProvider = { providerEdit = it },
        )
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    when (val edit = providerEdit) {
        is ProviderEdit.Group -> GroupProviderDialog(
            groups = uiState.groups,
            item = edit.item,
            onDismissRequest = { providerEdit = null },
            onConfirm = { groupID, filterNotRegex ->
                providerEdit = null
                if (edit.index < 0) {
                    viewModel.addGroupProvider(groupID, filterNotRegex)
                } else {
                    viewModel.setGroupProvider(edit.index, groupID, filterNotRegex)
                }
            },
        )

        is ProviderEdit.Members -> MembersProviderDialog(
            proxySets = uiState.proxySets,
            item = edit.item,
            onDismissRequest = { providerEdit = null },
            onConfirm = { proxySetID ->
                providerEdit = null
                if (edit.index < 0) {
                    viewModel.addMembersProvider(proxySetID)
                } else {
                    viewModel.setMembersProvider(edit.index, proxySetID)
                }
            },
        )

        is ProviderEdit.SingleParameters -> OutboundRefParameterDialog(
            entity = edit.entity,
            initialParameters = edit.initialParameters,
            onDismissRequest = { providerEdit = null },
            onConfirm = { parameters ->
                providerEdit = null
                if (edit.isReplacingProfile) {
                    viewModel.replacing = edit.index
                    viewModel.onSelectProfile(edit.entity.id, parameters)
                } else {
                    viewModel.setSingleParameters(edit.index, parameters)
                }
            },
        )

        null -> {}
    }
}

private fun LazyListScope.proxySetSettings(
    uiState: ProxySetUiState,
    viewModel: ProxySetSettingsViewModel,
    onAddProfile: () -> Unit,
    onReplaceProfile: (index: Int, item: ProviderUiItem.Profile) -> Unit,
    onEditProvider: (ProviderEdit) -> Unit,
) {
    preferenceGroup {
        TextFieldPreference(
            value = uiState.name,
            onValueChange = { viewModel.setName(it) },
            title = { Text(stringResource(Res.string.profile_name)) },
            textToValue = { it },
            icon = { MaskedIcon(Res.drawable.emoji_symbols) },
            summary = { Text(contentOrUnset(uiState.name)) },
            valueToText = { it },
        )
        fun managementName(management: Int) =
            when (management) {
                ProxySetBean.MANAGEMENT_SELECTOR -> Res.string.action_selector
                ProxySetBean.MANAGEMENT_URLTEST -> Res.string.action_urltest
                ProxySetBean.MANAGEMENT_BALANCER -> Res.string.action_balancer
                else -> error("impossible")
            }
        ListPreference(
            value = uiState.management,
            onValueChange = { viewModel.setManagement(it) },
            values = ProxySetBean.MANAGEMENTS,
            title = { Text(stringResource(Res.string.management)) },
            icon = { MaskedIcon(Res.drawable.widgets, IconMaskColors.IconLavender) },
            summary = { Text(stringResource(managementName(uiState.management))) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(stringResource(managementName(it))) },
        )
        if (uiState.management != ProxySetBean.MANAGEMENT_BALANCER) {
            SwitchPreference(
                value = uiState.interruptExistConnections,
                onValueChange = { viewModel.setInterruptExistConnections(it) },
                title = { Text(stringResource(Res.string.interrupt_exist_connections)) },
                icon = { MaskedIcon(Res.drawable.stop, IconMaskColors.IconCoral) },
            )
        }
        if (uiState.management == ProxySetBean.MANAGEMENT_BALANCER) {
            IntervalPreference(
                value = uiState.interval,
                onValueChange = { viewModel.setInterval(it) },
                title = Res.string.rotate_interval,
            )
        }
        if (uiState.management == ProxySetBean.MANAGEMENT_URLTEST) {
            TextFieldPreference(
                value = uiState.testURL,
                onValueChange = { viewModel.setTestURL(it) },
                title = { Text(stringResource(Res.string.connection_test_url)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.cast_connected,
                        color = IconMaskColors.IconLightOrange,
                        shape = IconMaskShapes.route(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.testURL)) },
                valueToText = { it },
            )
            IntervalPreference(
                value = uiState.interval,
                onValueChange = { viewModel.setInterval(it) },
                title = Res.string.urltest_interval,
            )
            TextFieldPreference(
                value = uiState.testIdleTimeout,
                onValueChange = { viewModel.setTestIdleTimeout(it) },
                title = { Text(stringResource(Res.string.idle_timeout)) },
                textToValue = { it },
                icon = { MaskedIcon(Res.drawable.photo_camera, IconMaskColors.IconWarmGray) },
                summary = { Text(contentOrUnset(uiState.testIdleTimeout)) },
                valueToText = { it },
                textField = { state, onOk ->
                    DurationTextField(state, onOk)
                },
            )
            TextFieldPreference(
                value = uiState.testTolerance,
                onValueChange = { viewModel.setTestTolerance(it) },
                title = { Text(stringResource(Res.string.urltest_tolerance)) },
                textToValue = { it.toIntOrNull() ?: 50 },
                icon = { MaskedIcon(Res.drawable.emoji_emotions, IconMaskColors.IconLightGreen) },
                summary = { Text(uiState.testTolerance.toString()) },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
    }

    item("add_source") {
        AddSourceCard(
            onAddProfile = onAddProfile,
            onAddGroup = { onEditProvider(ProviderEdit.Group(index = -1, item = null)) },
            onAddMembers = { onEditProvider(ProviderEdit.Members(index = -1, item = null)) },
        )
    }

    item("list") {
        val density = LocalDensity.current
        val windowInfo = LocalWindowInfo.current
        val maxHeight =
            with(density) { windowInfo.containerSize.height.toDp() }.takeIf { it > 0.dp }
                ?: 480.dp
        DragDropSwipeLazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight),
            items = uiState.providers,
            key = { it.key },
            contentType = { 0 },
            userScrollEnabled = false,
            onIndicesChangedViaDragAndDrop = { viewModel.submitReorder(it) },
        ) { i, provider ->
            DraggableSwipeableItem(
                modifier = Modifier.animateDraggableSwipeableItem(),
                colors =
                    DraggableSwipeableItemColors.createRemembered(
                        containerBackgroundColor = Color.Transparent,
                        containerBackgroundColorWhileDragged = Color.Transparent,
                    ),
                allowedSwipeDirections = AllowedSwipeDirections.None,
            ) {
                val dragHandleModifier = Modifier.dragDropModifier()
                when (provider) {
                    is ProviderUiItem.Profile -> {
                        val profile = provider.entity
                        val paramSummary = outboundRefParameterSummary(
                            entity = profile,
                            parameters = provider.outboundParameters,
                        )
                        val summary = if (paramSummary != null) {
                            "${profile.displayType()} · $paramSummary"
                        } else {
                            profile.displayType()
                        }
                        val onEditParameters =
                            ifOrNull(profile.canEditOutboundParameters(provider.outboundParameters)) {
                                {
                                    onEditProvider(
                                        ProviderEdit.SingleParameters(
                                            index = i,
                                            entity = profile,
                                            initialParameters = provider.outboundParameters,
                                            isReplacingProfile = false,
                                        ),
                                    )
                                }
                            }
                        ProxySetSourceCard(
                            title = profile.displayName(),
                            summary = summary,
                            onEdit = {
                                onReplaceProfile(i, provider)
                            },
                            onRemove = {
                                viewModel.remove(i)
                            },
                            dragHandleModifier = dragHandleModifier,
                            onEditParameters = onEditParameters,
                        )
                    }

                    is ProviderUiItem.Group -> ProxySetGroupCard(
                        group = uiState.groups[provider.groupID],
                        filterNotRegex = provider.filterNotRegex,
                        onEdit = { onEditProvider(ProviderEdit.Group(i, provider)) },
                        onRemove = { viewModel.remove(i) },
                        dragHandleModifier = dragHandleModifier,
                    )

                    is ProviderUiItem.Members -> ProxySetSourceCard(
                        title = uiState.proxySets[provider.proxySetID]?.displayName()
                            ?: stringResource(Res.string.not_set),
                        summary = stringResource(Res.string.proxy_set_members),
                        onEdit = { onEditProvider(ProviderEdit.Members(i, provider)) },
                        onRemove = { viewModel.remove(i) },
                        dragHandleModifier = dragHandleModifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun IntervalPreference(
    value: String,
    onValueChange: (String) -> Unit,
    title: StringResource,
) {
    TextFieldPreference(
        value = value,
        onValueChange = onValueChange,
        title = { Text(stringResource(title)) },
        textToValue = { it },
        icon = {
            MaskedIcon(
                resource = Res.drawable.flip_camera_android,
                color = IconMaskColors.IconLightBlue,
            )
        },
        summary = { Text(contentOrUnset(value)) },
        valueToText = { it },
        textField = { fieldState, onOk ->
            DurationTextField(fieldState, onOk)
        },
    )
}

@Composable
private fun AddSourceCard(
    onAddProfile: () -> Unit,
    onAddGroup: () -> Unit,
    onAddMembers: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ElevatedCard(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
        ) {
            Text(
                text = stringResource(Res.string.add_source),
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.add_profile)) },
                onClick = {
                    expanded = false
                    onAddProfile()
                },
                shape = MenuDefaults.itemShape(0, 3).shape,
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.add_group)) },
                onClick = {
                    expanded = false
                    onAddGroup()
                },
                shape = MenuDefaults.itemShape(1, 3).shape,
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.add_proxy_set_members)) },
                onClick = {
                    expanded = false
                    onAddMembers()
                },
                shape = MenuDefaults.itemShape(2, 3).shape,
            )
        }
    }
}

@Composable
private fun GroupProviderDialog(
    groups: Map<Long, ProxyGroup>,
    item: ProviderUiItem.Group?,
    onDismissRequest: () -> Unit,
    onConfirm: (groupID: Long, filterNotRegex: String) -> Unit,
) {
    val groupIDs = groups.keys.toList()
    var groupID by remember {
        mutableLongStateOf(item?.groupID ?: groupIDs.firstOrNull() ?: -1L)
    }
    var filterNotRegex by remember { mutableStateOf(item?.filterNotRegex.orEmpty()) }
    val notSet = stringResource(Res.string.not_set)

    ScrollableDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.menu_group)) },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(groupID, filterNotRegex) },
                enabled = groupID > 0L,
            ) {
                Text(stringResource(Res.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.cancel))
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            DropDownSelector(
                label = { Text(stringResource(Res.string.menu_group)) },
                value = groupID,
                values = groupIDs,
                onValueChange = { groupID = it },
                displayValue = { groups[it]?.displayName() ?: notSet },
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = filterNotRegex,
                onValueChange = { filterNotRegex = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.filter_regex)) },
                singleLine = true,
            )
        }
    }
}

@Composable
private fun MembersProviderDialog(
    proxySets: Map<Long, ProxyEntity>,
    item: ProviderUiItem.Members?,
    onDismissRequest: () -> Unit,
    onConfirm: (proxySetID: Long) -> Unit,
) {
    val proxySetIDs = proxySets.keys.toList()
    var proxySetID by remember {
        mutableLongStateOf(item?.proxySetID ?: proxySetIDs.firstOrNull() ?: -1L)
    }
    val notSet = stringResource(Res.string.not_set)

    ScrollableDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.proxy_set_members)) },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(proxySetID) },
                enabled = proxySetID in proxySets,
            ) {
                Text(stringResource(Res.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.cancel))
            }
        },
    ) {
        DropDownSelector(
            label = { Text(stringResource(Res.string.proxy_set)) },
            value = proxySetID,
            values = proxySetIDs,
            onValueChange = { proxySetID = it },
            displayValue = { proxySets[it]?.displayName() ?: notSet },
        )
    }
}

@Composable
private fun ProxySetGroupCard(
    group: ProxyGroup?,
    filterNotRegex: String,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    dragHandleModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    ProxySetSourceCard(
        title = group?.displayName() ?: stringResource(Res.string.not_set),
        summary = stringResource(Res.string.filter_regex) + ": " + contentOrUnset(filterNotRegex),
        onEdit = onEdit,
        onRemove = onRemove,
        dragHandleModifier = dragHandleModifier,
        modifier = modifier,
    )
}

@Composable
private fun ProxySetSourceCard(
    title: String,
    summary: String,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    dragHandleModifier: Modifier,
    modifier: Modifier = Modifier,
    onEditParameters: (() -> Unit)? = null,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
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
                        text = title,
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
            }
        }
    }
}
