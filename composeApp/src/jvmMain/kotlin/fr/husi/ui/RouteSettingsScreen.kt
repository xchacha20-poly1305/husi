@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.util.fastCoerceIn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.result.ResultEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import fr.husi.bg.routeCustomGeoDir
import fr.husi.bg.routeGeoDir
import fr.husi.compose.AutoCompleteTextField
import fr.husi.compose.BackHandler
import fr.husi.compose.BoxedVerticalScrollbar
import fr.husi.compose.CapsuleTopBar
import fr.husi.compose.DropdownMenuSectionHeader
import fr.husi.compose.DurationTextField
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.ListPreference
import fr.husi.compose.MapPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultiSelectListPreference
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.ProvidePreferenceLocals
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.SingleLineTextField
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextButton
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.fadingEdge
import fr.husi.compose.material3.CheckableDropdownMenuItem
import fr.husi.compose.material3.DropdownMenuGroup
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.ScrollableDropdownMenuPopup
import fr.husi.compose.material3.SelectableDropdownMenuItem
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.compose.theme.HusiScrollbarDefaults
import fr.husi.compose.withNavigation
import fr.husi.database.ProxyEntity
import fr.husi.database.RuleEntity
import fr.husi.database.SagerDatabase
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.fmt.RuleItem
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.contentOrUnset
import fr.husi.ktx.listFilesOrNull
import fr.husi.platform.PlatformInfo
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.add_road
import fr.husi.resources.apply
import fr.husi.resources.auto
import fr.husi.resources.cached
import fr.husi.resources.cag_dns
import fr.husi.resources.cancel
import fr.husi.resources.category
import fr.husi.resources.clash_mode
import fr.husi.resources.clash_mode_lowercase_hint
import fr.husi.resources.close
import fr.husi.resources.compare_arrows
import fr.husi.resources.computer_cancel
import fr.husi.resources.custom_config
import fr.husi.resources.delete
import fr.husi.resources.delete_route_prompt
import fr.husi.resources.directions_boat
import fr.husi.resources.dns
import fr.husi.resources.dns_only
import fr.husi.resources.domain
import fr.husi.resources.domino_mask
import fr.husi.resources.done
import fr.husi.resources.emoji_symbols
import fr.husi.resources.empty_route
import fr.husi.resources.empty_route_notice
import fr.husi.resources.fallback_outbound
import fr.husi.resources.fiber_smart_record
import fr.husi.resources.fingerprint
import fr.husi.resources.home
import fr.husi.resources.hourglass_top
import fr.husi.resources.label
import fr.husi.resources.layers
import fr.husi.resources.local_airport
import fr.husi.resources.local_bar
import fr.husi.resources.location_on
import fr.husi.resources.manage_search
import fr.husi.resources.menu_route
import fr.husi.resources.monetization_on
import fr.husi.resources.more
import fr.husi.resources.more_vert
import fr.husi.resources.network_expensive
import fr.husi.resources.network_type
import fr.husi.resources.no
import fr.husi.resources.no_changes
import fr.husi.resources.no_changes_notice
import fr.husi.resources.not_set
import fr.husi.resources.ok
import fr.husi.resources.outbond
import fr.husi.resources.outbound
import fr.husi.resources.outbound_default
import fr.husi.resources.override_address
import fr.husi.resources.override_port
import fr.husi.resources.package_name_regex
import fr.husi.resources.pin_drop
import fr.husi.resources.public_icon
import fr.husi.resources.push_pin
import fr.husi.resources.question_mark
import fr.husi.resources.route
import fr.husi.resources.route_action
import fr.husi.resources.route_invert
import fr.husi.resources.route_name
import fr.husi.resources.route_options
import fr.husi.resources.router
import fr.husi.resources.rule_set_match
import fr.husi.resources.segment
import fr.husi.resources.select_profile
import fr.husi.resources.settings
import fr.husi.resources.shuffle
import fr.husi.resources.sniff
import fr.husi.resources.sniff_timeout
import fr.husi.resources.tailscale_exit_node
import fr.husi.resources.timelapse
import fr.husi.resources.timer
import fr.husi.resources.tls_fragment
import fr.husi.resources.tls_fragment_fallback_delay
import fr.husi.resources.tls_spoof
import fr.husi.resources.tls_spoof_method
import fr.husi.resources.unsaved_changes_prompt
import fr.husi.resources.warning
import fr.husi.resources.warning_amber
import fr.husi.resources.wifi
import fr.husi.resources.wifi_find
import fr.husi.resources.wireguard_peer
import fr.husi.ui.jsoneditor.ConfigSchema
import fr.husi.ui.profile.tlsFragmentMethodLabel
import fr.husi.ui.profile.tlsFragmentMethods
import fr.husi.ui.profile.tlsSpoofMethod
import fr.husi.ui.profile.wireGuardPeerOptions
import fr.husi.ui.profile.wireGuardPeerTags
import fr.husi.ui.tools.RuleSetMatchDialog
import io.github.oikvpqya.compose.fastscroller.rememberScrollbarAdapter
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.extension
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.nameWithoutExtension
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

private const val KEY_ACTION_OPTIONS = "action_options"
private const val CUSTOM_OUTBOUND_OPTION = -5L // Placeholder

// If too big, the performance is low and no one will check it patiently.
private const val RULE_SET_SUGGESTION_LIMIT = 64

@ExperimentalMaterial3Api
@Composable
internal fun RouteSettingsScreen(
    routeId: Long,
    initialState: RouteSettingsUiState?,
    onBackPress: () -> Unit,
    onSaved: () -> Unit,
    onOpenProfileSelect: OpenProfilePicker,
    onOpenAppList: (NavRoutes.AppList) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RouteSettingsViewModel = viewModel {
        RouteSettingsViewModel(routeId, initialState)
    },
) {
    val isDirty by viewModel.isDirty.collectAsState()
    var showBackAlert by remember { mutableStateOf(false) }
    BackHandler(enabled = isDirty) { showBackAlert = true }

    val windowInsets = WindowInsets.safeDrawing
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var showExpandedMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showEmptyRouteAlert by remember { mutableStateOf(false) }
    var showNoChangesAlert by remember { mutableStateOf(false) }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    fun saveAndExit() {
        viewModel.save()
        onSaved()
    }

    val resultKeyNumber = rememberSaveable { routeId.takeIf { it >= 0 } ?: Random.nextLong() }

    val appListResultKey = remember { "app-list-${resultKeyNumber}" }
    val configEditResultKey = remember { "route-config-${resultKeyNumber}" }
    val dnsConfigEditResultKey = remember { "route-dns-config-${resultKeyNumber}" }
    ResultEffect<Set<String>>(resultKey = appListResultKey) { result ->
        viewModel.setPackages(result)
    }
    ResultEffect<String>(resultKey = configEditResultKey) { result ->
        viewModel.setCustomConfig(result)
    }
    ResultEffect<String>(resultKey = dnsConfigEditResultKey) { result ->
        viewModel.setCustomDnsConfig(result)
    }

    val hazeState = rememberHazeState()
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CapsuleTopBar(
                hazeState = hazeState,
                navigationIcon = {
                    SimpleIconButton(
                        imageVector = vectorResource(Res.drawable.close),
                        contentDescription = stringResource(Res.string.close),
                    ) {
                        if (isDirty) {
                            showBackAlert = true
                        } else {
                            onBackPress()
                        }
                    }
                },
                title = { Text(stringResource(Res.string.menu_route)) },
                actions = {
                    CapsuleActionButton {
                        SimpleIconButton(
                            imageVector = vectorResource(Res.drawable.delete),
                            contentDescription = stringResource(Res.string.delete),
                            onClick = { showDeleteConfirm = true },
                        )
                    }
                    CapsuleActionButton {
                        SimpleIconButton(
                            imageVector = vectorResource(Res.drawable.done),
                            contentDescription = stringResource(Res.string.apply),
                        ) {
                            if (uiState.needsRules()) {
                                showEmptyRouteAlert = true
                            } else if (isDirty) {
                                saveAndExit()
                            } else {
                                showNoChangesAlert = true
                            }
                        }
                    }

                    CapsuleActionButton {
                        Box {
                            SimpleIconButton(
                                imageVector = vectorResource(Res.drawable.more_vert),
                                contentDescription = stringResource(Res.string.more),
                            ) {
                                showExpandedMenu = true
                            }
                            ScrollableDropdownMenuPopup(
                                expanded = showExpandedMenu,
                                onDismissRequest = { showExpandedMenu = false },
                            ) {
                                DropdownMenuGroup(
                                    shapes = MenuDefaults.groupShape(0, 3),
                                ) {
                                    CheckableDropdownMenuItem(
                                        checked = uiState.invert,
                                        onCheckedChange = viewModel::setInvert,
                                        text = { Text(stringResource(Res.string.route_invert)) },
                                        shapes = MenuDefaults.itemShapes(),
                                    )
                                }
                                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                                DropdownMenuGroup(
                                    shapes = MenuDefaults.groupShape(1, 3),
                                ) {
                                    DropdownMenuSectionHeader(stringResource(Res.string.custom_config))
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.menu_route)) },
                                        onClick = {
                                            showExpandedMenu = false
                                            onOpenConfigEditor(
                                                NavRoutes.ConfigEditor(
                                                    initialText = uiState.customConfig,
                                                    resultKey = configEditResultKey,
                                                ),
                                            )
                                        },
                                        shape = MenuDefaults.itemShape(0, 2).shape,
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.cag_dns)) },
                                        onClick = {
                                            showExpandedMenu = false
                                            onOpenConfigEditor(
                                                NavRoutes.ConfigEditor(
                                                    initialText = uiState.customDnsConfig,
                                                    resultKey = dnsConfigEditResultKey,
                                                    schema = ConfigSchema.DNS_RULE,
                                                ),
                                            )
                                        },
                                        shape = MenuDefaults.itemShape(1, 2).shape,
                                    )
                                }
                                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                                DropdownMenuGroup(
                                    shapes = MenuDefaults.groupShape(2, 3),
                                ) {
                                    SelectableDropdownMenuItem(
                                        selected = uiState.dnsOnly,
                                        onClick = {
                                            showExpandedMenu = false
                                            viewModel.setDnsOnly(!uiState.dnsOnly)
                                        },
                                        text = { Text(stringResource(Res.string.dns_only)) },
                                        shapes = MenuDefaults.itemShape(0, 1),
                                    )
                                }
                            }
                        }
                    }
                },
                windowInsets = windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        ProvidePreferenceLocals {
            RouteSettings(
                paddings = innerPadding,
                modifier = Modifier.hazeSource(hazeState),
                uiState = uiState,
                viewModel = viewModel,
                onSelectOutboundProfile = { selected ->
                    onOpenProfileSelect(selected.takeIf { it > 0 }) { id ->
                        viewModel.setOutbound(id)
                    }
                },
                onSelectApps = { packages ->
                    if (PlatformInfo.isAndroid) {
                        onOpenAppList(
                            NavRoutes.AppList(
                                initialPackages = packages,
                                resultKey = appListResultKey,
                            ),
                        )
                    } else {
                        viewModel.setPackages(packages)
                    }
                },
            )
        }
    }

    if (showBackAlert) {
        AlertDialog(
            onDismissRequest = { showBackAlert = false },
            confirmButton = {
                TextButton(stringResource(Res.string.ok)) {
                    saveAndExit()
                }
            },
            dismissButton = {
                TextButton(stringResource(Res.string.no)) {
                    onBackPress()
                }
            },
            icon = { Icon(vectorResource(Res.drawable.question_mark), null) },
            title = { Text(stringResource(Res.string.unsaved_changes_prompt)) },
        )
    }
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            confirmButton = {
                TextButton(stringResource(Res.string.ok)) {
                    viewModel.deleteRule()
                    onBackPress()
                }
            },
            dismissButton = {
                TextButton(stringResource(Res.string.cancel)) {
                    showDeleteConfirm = false
                }
            },
            icon = { Icon(vectorResource(Res.drawable.warning), null) },
            title = { Text(stringResource(Res.string.delete_route_prompt)) },
        )
    }
    if (showEmptyRouteAlert) {
        AlertDialog(
            onDismissRequest = { showEmptyRouteAlert = false },
            confirmButton = {
                TextButton(stringResource(Res.string.ok)) {
                    showEmptyRouteAlert = false
                }
            },
            icon = { Icon(vectorResource(Res.drawable.warning_amber), null) },
            title = { Text(stringResource(Res.string.empty_route)) },
            text = { Text(stringResource(Res.string.empty_route_notice)) },
        )
    }
    if (showNoChangesAlert) {
        AlertDialog(
            onDismissRequest = { showNoChangesAlert = false },
            confirmButton = {
                TextButton(stringResource(Res.string.ok)) {
                    showNoChangesAlert = false
                }
            },
            icon = { Icon(vectorResource(Res.drawable.warning_amber), null) },
            title = { Text(stringResource(Res.string.no_changes)) },
            text = { Text(stringResource(Res.string.no_changes_notice)) },
        )
    }
}

@Composable
private fun RouteSettings(
    paddings: PaddingValues,
    uiState: RouteSettingsUiState,
    viewModel: RouteSettingsViewModel,
    onSelectOutboundProfile: (Long) -> Unit,
    onSelectApps: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val geoDirs = remember(resolveRepository().externalAssetsDir) {
        val externalAssetsDir = resolveRepository().externalAssetsDir
        listOf(
            routeGeoDir(externalAssetsDir),
            routeCustomGeoDir(externalAssetsDir),
        )
    }
    val selectedProfile by produceState<ProxyEntity?>(
        initialValue = null,
        key1 = uiState.outbound,
    ) {
        value = ifOrNull(uiState.outbound > 0L) {
            withContext(Dispatchers.IO) {
                SagerDatabase.proxyDao.getById(uiState.outbound)
            }
        }
    }

    val listState = rememberLazyListState()
    val contentPadding = paddings.withNavigation()
    Row(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .fadingEdge(
                    scrollableState = listState,
                    fadeStart = true,
                    fadeEnd = true,
                ),
            contentPadding = contentPadding,
        ) {
            val outbounds = buildList {
                add(RuleEntity.OUTBOUND_PROXY)
                add(RuleEntity.OUTBOUND_DIRECT)
                add(RuleEntity.OUTBOUND_BLOCK)
                if (!PlatformInfo.isAndroid) {
                    add(RuleEntity.OUTBOUND_BRIDGE)
                }
                add(CUSTOM_OUTBOUND_OPTION)
            }

            preferenceGroup {
                item("name", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.name,
                        onValueChange = { viewModel.setName(it) },
                        title = { Text(stringResource(Res.string.route_name)) },
                        textToValue = { it },
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.emoji_symbols,
                                color = IconMaskColors.IconLightYellow,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.name)) },
                        valueToText = { it },
                    )
                }
                item("packages", PreferenceType.PREFERENCE) {
                    AppSelectPreference(uiState.packages, onSelectApps)
                }
                if (PlatformInfo.isAndroid) {
                    item("package_name_regex", PreferenceType.TEXT_FIELD) {
                        TextFieldPreference(
                            value = uiState.packageNameRegex,
                            onValueChange = { viewModel.setPackageNameRegex(it) },
                            title = { Text(stringResource(Res.string.package_name_regex)) },
                            textToValue = { it },
                            icon = {
                                MaskedIcon(
                                    resource = Res.drawable.fiber_smart_record,
                                    color = IconMaskColors.IconCyan,
                                )
                            },
                            summary = { Text(contentOrUnset(uiState.packageNameRegex)) },
                            valueToText = { it },
                        )
                    }
                }
                item("network_type", PreferenceType.MULTI_SELECT_LIST) {
                    MultiSelectListPreference(
                        value = uiState.networkType,
                        onValueChange = { viewModel.setNetworkType(it) },
                        values = networkTypes,
                        title = { Text(stringResource(Res.string.network_type)) },
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.public_icon,
                                color = IconMaskColors.IconLightBlue,
                            )
                        },
                        summary = {
                            val text = if (uiState.networkType.isEmpty()) {
                                stringResource(Res.string.not_set)
                            } else {
                                uiState.networkType.joinToString("\n")
                            }
                            Text(text)
                        },
                        valueToText = { AnnotatedString(it) },
                    )
                }
                item("action", PreferenceType.LIST) {
                    ListPreference(
                        value = uiState.action,
                        onValueChange = { viewModel.setAction(it) },
                        values = buildList {
                            add(SingBoxConstants.ACTION_ROUTE)
                            if (PlatformInfo.isLinux) {
                                add(SingBoxConstants.ACTION_BYPASS)
                            }
                            add(SingBoxConstants.ACTION_ROUTE_OPTIONS)
                            add(SingBoxConstants.ACTION_SNIFF)
                            add(SingBoxConstants.ACTION_RESOLVE)
                            add(SingBoxConstants.ACTION_HIJACK_DNS)
                            add(SingBoxConstants.ACTION_REJECT)
                        },
                        title = { Text(stringResource(Res.string.route_action)) },
                        icon = {
                            MaskedIcon(
                                resource = Res.drawable.shuffle,
                                color = IconMaskColors.IconLavender,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.action)) },
                        type = ListPreferenceType.DROPDOWN_MENU,
                        valueToText = { AnnotatedString(it) },
                    )
                }
            }

            item("category_settings", PreferenceType.CATEGORY) {
                PreferenceCategory(text = { Text(stringResource(Res.string.settings)) })
            }
            preferenceGroup {
                item("domains", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.domains,
                        onValueChange = { viewModel.setDomains(it) },
                        title = { Text("domain") },
                        textToValue = { it },
                        icon = {
                            MaskedIcon(
                                Res.drawable.domain,
                                color = IconMaskColors.IconCyan,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.domains)) },
                        valueToText = { it },
                        textField = { state, onOk ->
                            RuleSetAutoCompleteTextField(
                                state = state,
                                onOk = onOk,
                                geoDirs = geoDirs,
                            )
                        },
                    )
                }
                item("ip", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.ip,
                        onValueChange = { viewModel.setIp(it) },
                        title = { Text("ip") },
                        textToValue = { it },
                        icon = {
                            MaskedIcon(
                                Res.drawable.add_road,
                                color = IconMaskColors.IconLightBlue,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.ip)) },
                        valueToText = { it },
                        textField = { state, onOk ->
                            RuleSetAutoCompleteTextField(
                                state = state,
                                onOk = onOk,
                                geoDirs = geoDirs,
                            )
                        },
                    )
                }
                item("port", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.port,
                        onValueChange = { viewModel.setPort(it) },
                        title = { Text("port") },
                        textToValue = { it },
                        icon = {
                            MaskedIcon(
                                Res.drawable.directions_boat,
                                color = IconMaskColors.IconLightOrange,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.port)) },
                        valueToText = { it },
                        textField = { state, onOk ->
                            MultilineTextField(state, onOk)
                        },
                    )
                }
                item("source_port", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.sourcePort,
                        onValueChange = { viewModel.setSourcePort(it) },
                        title = { Text("sourcePort") },
                        textToValue = { it },
                        icon = {
                            MaskedIcon(
                                Res.drawable.home,
                                color = IconMaskColors.IconLavender,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.sourcePort)) },
                        valueToText = { it },
                        textField = { state, onOk ->
                            MultilineTextField(state, onOk)
                        },
                    )
                }
                item("network", PreferenceType.MULTI_SELECT_LIST) {
                    MultiSelectListPreference(
                        value = uiState.network,
                        onValueChange = { viewModel.setNetwork(it) },
                        values = listOf(
                            SingBoxConstants.NetworkTCP,
                            SingBoxConstants.NetworkUDP,
                            SingBoxConstants.NetworkICMP,
                        ),
                        title = { Text("network") },
                        icon = {
                            MaskedIcon(
                                Res.drawable.compare_arrows,
                                color = IconMaskColors.IconLightGreen,
                            )
                        },
                        summary = {
                            val text = if (uiState.network.isEmpty()) {
                                stringResource(Res.string.not_set)
                            } else {
                                uiState.network.joinToString("\n")
                            }
                            Text(text)
                        },
                        valueToText = { AnnotatedString(it) },
                    )
                }
                item("source", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.source,
                        onValueChange = { viewModel.setSource(it) },
                        title = { Text("source") },
                        textToValue = { it },
                        icon = {
                            MaskedIcon(
                                Res.drawable.local_bar,
                                color = IconMaskColors.IconCoral,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.source)) },
                        valueToText = { it },
                        textField = { state, onOk ->
                            MultilineTextField(state, onOk)
                        },
                    )
                }
                item("protocol", PreferenceType.MULTI_SELECT_LIST) {
                    MultiSelectListPreference(
                        value = uiState.protocol,
                        onValueChange = { viewModel.setProtocol(it) },
                        values = sniffers,
                        title = { Text("protocol") },
                        icon = {
                            MaskedIcon(
                                Res.drawable.layers,
                                color = IconMaskColors.IconWarmGray,
                            )
                        },
                        summary = {
                            val text = if (uiState.protocol.isEmpty()) {
                                stringResource(Res.string.not_set)
                            } else {
                                uiState.protocol.joinToString("\n")
                            }
                            Text(text)
                        },
                        valueToText = { AnnotatedString(it) },
                    )
                }
                item("client", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.client,
                        onValueChange = { viewModel.setClient(it) },
                        title = { Text("client") },
                        textToValue = { it },
                        icon = {
                            MaskedIcon(
                                Res.drawable.fingerprint,
                                color = IconMaskColors.IconLightPink,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.client)) },
                        valueToText = { it },
                        textField = { state, onOk ->
                            ClientAutoCompleteTextField(state, onOk)
                        },
                    )
                }
                val showWifi = uiState.networkType.contains(SingBoxConstants.NETWORK_TYPE_WIFI)
                if (showWifi) {
                    item("ssid", PreferenceType.TEXT_FIELD) {
                        TextFieldPreference(
                            value = uiState.ssid,
                            onValueChange = { viewModel.setSsid(it) },
                            title = { Text("SSID") },
                            textToValue = { it },
                            icon = {
                                MaskedIcon(
                                    Res.drawable.wifi,
                                    color = IconMaskColors.IconLightBlue,
                                )
                            },
                            summary = { Text(contentOrUnset(uiState.ssid)) },
                            valueToText = { it },
                            textField = { state, onOk ->
                                MultilineTextField(state, onOk)
                            },
                        )
                    }
                    item("bssid", PreferenceType.TEXT_FIELD) {
                        TextFieldPreference(
                            value = uiState.bssid,
                            onValueChange = { viewModel.setBssid(it) },
                            title = { Text("BSSID") },
                            textToValue = { it },
                            icon = {
                                MaskedIcon(
                                    Res.drawable.wifi_find,
                                    color = IconMaskColors.IconCyan,
                                )
                            },
                            summary = { Text(contentOrUnset(uiState.bssid)) },
                            valueToText = { it },
                            textField = { state, onOk ->
                                MultilineTextField(state, onOk)
                            },
                        )
                    }
                }
                item("clash_mode", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.clashMode,
                        onValueChange = { viewModel.setClashMode(it) },
                        title = { Text(stringResource(Res.string.clash_mode)) },
                        textToValue = { it },
                        icon = {
                            MaskedIcon(
                                Res.drawable.category,
                                color = IconMaskColors.IconLightYellow,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.clashMode)) },
                        valueToText = { it },
                        textField = { state, onOk ->
                            SingleLineTextField(
                                state = state,
                                onOk = onOk,
                                supportingText = {
                                    Text(stringResource(Res.string.clash_mode_lowercase_hint))
                                },
                            )
                        },
                    )
                }
                item("network_is_expensive", PreferenceType.SWITCH) {
                    SwitchPreference(
                        value = uiState.networkIsExpensive,
                        onValueChange = { viewModel.setNetworkIsExpensive(it) },
                        title = { Text(stringResource(Res.string.network_expensive)) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.monetization_on,
                                color = IconMaskColors.IconCoral,
                            )
                        },
                    )
                }
                item("network_interface_address", PreferenceType.PREFERENCE) {
                    MapPreference(
                        value = uiState.networkInterfaceAddress,
                        keys = LinkedHashSet(networkTypes),
                        onValueChange = { viewModel.setNetworkInterfaceAddress(it) },
                        displayKey = { it },
                        valueToText = { it },
                        textToValue = { it },
                        title = { Text("networkInterfaceAddress") },
                        icon = {
                            MaskedIcon(
                                Res.drawable.local_airport,
                                color = IconMaskColors.IconLightGreen,
                            )
                        },
                        summary = { Text(uiState.networkInterfaceAddress.toString()) },
                    )
                }
            }

            when (uiState.action) {
                "", SingBoxConstants.ACTION_ROUTE -> {
                    item(KEY_ACTION_OPTIONS, PreferenceType.CATEGORY) {
                        PreferenceCategory(text = { Text(stringResource(Res.string.menu_route)) })
                    }
                    preferenceGroup {
                        routeOutboundPreferences(
                            uiState = uiState,
                            selectedProfile = selectedProfile,
                            outbounds = outbounds,
                            outboundTitle = Res.string.outbound,
                            viewModel = viewModel,
                            onSelectOutboundProfile = onSelectOutboundProfile,
                        )
                    }
                }

                SingBoxConstants.ACTION_BYPASS -> {
                    item(KEY_ACTION_OPTIONS, PreferenceType.CATEGORY) {
                        PreferenceCategory(text = { Text(SingBoxConstants.ACTION_BYPASS) })
                    }
                    preferenceGroup {
                        routeOutboundPreferences(
                            uiState = uiState,
                            selectedProfile = selectedProfile,
                            outbounds = outbounds,
                            outboundTitle = Res.string.fallback_outbound,
                            viewModel = viewModel,
                            onSelectOutboundProfile = onSelectOutboundProfile,
                        )
                    }
                }

                SingBoxConstants.ACTION_ROUTE_OPTIONS -> {
                    item(KEY_ACTION_OPTIONS, PreferenceType.CATEGORY) {
                        PreferenceCategory(text = { Text(stringResource(Res.string.route_options)) })
                    }
                    preferenceGroup {
                        item("override_address", PreferenceType.TEXT_FIELD) {
                            TextFieldPreference(
                                value = uiState.overrideAddress,
                                onValueChange = { viewModel.setOverrideAddress(it) },
                                title = { Text(stringResource(Res.string.override_address)) },
                                textToValue = { it },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.location_on,
                                        color = IconMaskColors.IconCoral,
                                    )
                                },
                                summary = { Text(contentOrUnset(uiState.overrideAddress)) },
                                valueToText = { it },
                            )
                        }
                        item("override_port", PreferenceType.TEXT_FIELD) {
                            TextFieldPreference(
                                value = uiState.overridePort,
                                onValueChange = { viewModel.setOverridePort(it) },
                                title = { Text(stringResource(Res.string.override_port)) },
                                textToValue = { it.toIntOrNull() ?: 0 },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.pin_drop,
                                        color = IconMaskColors.IconLightOrange,
                                    )
                                },
                                summary = { Text(contentOrUnset(uiState.overridePort)) },
                                textField = { state, onOk ->
                                    UIntegerTextField(state, onOk)
                                },
                            )
                        }
                        item("tls_fragment", PreferenceType.LIST) {
                            ListPreference(
                                value = uiState.tlsFragment,
                                values = tlsFragmentMethods,
                                onValueChange = { viewModel.setTlsFragment(it) },
                                title = { Text(stringResource(Res.string.tls_fragment)) },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.segment,
                                        color = IconMaskColors.IconLightYellow,
                                    )
                                },
                                summary = { Text(tlsFragmentMethodLabel(uiState.tlsFragment)) },
                                type = ListPreferenceType.DROPDOWN_MENU,
                                valueToText = { AnnotatedString(tlsFragmentMethodLabel(it)) },
                            )
                        }
                        item("tls_fragment_fallback_delay", PreferenceType.TEXT_FIELD) {
                            TextFieldPreference(
                                value = uiState.tlsFragmentFallbackDelay,
                                onValueChange = { viewModel.setTlsFragmentFallbackDelay(it) },
                                title = { Text(stringResource(Res.string.tls_fragment_fallback_delay)) },
                                textToValue = { it },
                                enabled = uiState.tlsFragment == SingBoxConstants.TLS_FRAGMENT_SEGMENT,
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.hourglass_top,
                                        color = IconMaskColors.IconLightBlue,
                                    )
                                },
                                summary = { Text(contentOrUnset(uiState.tlsFragmentFallbackDelay)) },
                                textField = { state, onOk ->
                                    DurationTextField(state, onOk)
                                },
                            )
                        }
                        if (!PlatformInfo.isAndroid) {
                            item("tls_spoof", PreferenceType.TEXT_FIELD) {
                                TextFieldPreference(
                                    value = uiState.tlsSpoof,
                                    onValueChange = { viewModel.setTlsSpoof(it) },
                                    title = { Text(stringResource(Res.string.tls_spoof)) },
                                    textToValue = { it },
                                    icon = {
                                        MaskedIcon(
                                            Res.drawable.domino_mask,
                                            color = IconMaskColors.IconWarmGray,
                                        )
                                    },
                                    summary = { Text(contentOrUnset(uiState.tlsSpoof)) },
                                    valueToText = { it },
                                )
                            }
                            item("tls_spoof_method", PreferenceType.LIST) {
                                ListPreference(
                                    value = uiState.tlsSpoofMethod,
                                    values = tlsSpoofMethod,
                                    onValueChange = { viewModel.setTlsSpoofMethod(it) },
                                    title = { Text(stringResource(Res.string.tls_spoof_method)) },
                                    enabled = uiState.tlsSpoof.isNotBlank(),
                                    icon = {
                                        MaskedIcon(
                                            Res.drawable.computer_cancel,
                                            color = IconMaskColors.IconCyan,
                                        )
                                    },
                                    summary = { Text(contentOrUnset(uiState.tlsSpoofMethod)) },
                                    type = ListPreferenceType.DROPDOWN_MENU,
                                    valueToText = { AnnotatedString(it) },
                                )
                            }
                        }
                    }
                }

                SingBoxConstants.ACTION_RESOLVE -> {
                    item(KEY_ACTION_OPTIONS, PreferenceType.CATEGORY) {
                        PreferenceCategory(text = { Text("Resolve") })
                    }
                    preferenceGroup {
                        item("resolve_route_only", PreferenceType.SWITCH) {
                            SwitchPreference(
                                value = uiState.resolveRouteOnly,
                                onValueChange = { viewModel.setResolveRouteOnly(it) },
                                title = { Text("Route Only") },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.route,
                                        color = IconMaskColors.IconLightGreen,
                                        shape = IconMaskShapes.route(),
                                    )
                                },
                            )
                        }
                        item("resolve_strategy", PreferenceType.LIST) {
                            ListPreference(
                                value = uiState.resolveStrategy,
                                onValueChange = { viewModel.setResolveStrategy(it) },
                                values = listOf(
                                    "",
                                    SingBoxConstants.STRATEGY_PREFER_IPV6,
                                    SingBoxConstants.STRATEGY_PREFER_IPV4,
                                    SingBoxConstants.STRATEGY_IPV4_ONLY,
                                    SingBoxConstants.STRATEGY_IPV6_ONLY,
                                ),
                                title = { Text("Resolve Strategy") },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.dns,
                                        color = IconMaskColors.IconLightBlue,
                                    )
                                },
                                summary = {
                                    val text = uiState.resolveStrategy.blankAsNull()
                                        ?: stringResource(Res.string.auto)
                                    Text(text)
                                },
                                type = ListPreferenceType.DROPDOWN_MENU,
                                valueToText = { AnnotatedString(it) },
                            )
                        }
                        item("resolve_disable_cache", PreferenceType.SWITCH) {
                            SwitchPreference(
                                value = uiState.resolveDisableCache,
                                onValueChange = { viewModel.setResolveDisableCache(it) },
                                title = { Text("Disable Cache") },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.cached,
                                        color = IconMaskColors.IconWarmGray,
                                    )
                                },
                            )
                        }
                        item("resolve_rewrite_ttl", PreferenceType.TEXT_FIELD) {
                            TextFieldPreference(
                                value = uiState.resolveRewriteTTL,
                                onValueChange = { viewModel.setResolveRewriteTTL(it) },
                                title = { Text("Rewrite TTL") },
                                textToValue = { it.toIntOrNull() ?: 0 },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.timer,
                                        color = IconMaskColors.IconLightOrange,
                                    )
                                },
                                summary = {
                                    val text =
                                        uiState.resolveRewriteTTL.takeIf { it > 0 }?.toString()
                                            ?: stringResource(Res.string.not_set)
                                    Text(text)
                                },
                                textField = { state, onOk ->
                                    UIntegerTextField(state, onOk)
                                },
                            )
                        }
                        item("resolve_client_subnet", PreferenceType.TEXT_FIELD) {
                            TextFieldPreference(
                                value = uiState.resolveClientSubnet,
                                onValueChange = { viewModel.setResolveClientSubnet(it) },
                                title = { Text("Client Subnet") },
                                textToValue = { it },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.push_pin,
                                        color = IconMaskColors.IconCoral,
                                    )
                                },
                                summary = { Text(contentOrUnset(uiState.resolveClientSubnet)) },
                                valueToText = { it },
                            )
                        }
                    }
                }

                SingBoxConstants.ACTION_SNIFF -> {
                    item(KEY_ACTION_OPTIONS, PreferenceType.CATEGORY) {
                        PreferenceCategory(text = { Text(stringResource(Res.string.sniff)) })
                    }
                    preferenceGroup {
                        item("sniff_timeout", PreferenceType.TEXT_FIELD) {
                            TextFieldPreference(
                                value = uiState.sniffTimeout,
                                onValueChange = { viewModel.setSniffTimeout(it) },
                                title = { Text(stringResource(Res.string.sniff_timeout)) },
                                textToValue = { it },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.timelapse,
                                        color = IconMaskColors.IconLightBlue,
                                    )
                                },
                                summary = { Text(contentOrUnset(uiState.sniffTimeout)) },
                                textField = { state, onOk ->
                                    DurationTextField(state, onOk)
                                },
                            )
                        }
                        item("sniffers", PreferenceType.MULTI_SELECT_LIST) {
                            MultiSelectListPreference(
                                value = uiState.sniffers,
                                onValueChange = { viewModel.setSniffers(it) },
                                values = sniffers,
                                title = { Text("Sniffers") },
                                icon = {
                                    MaskedIcon(
                                        Res.drawable.layers,
                                        color = IconMaskColors.IconLavender,
                                    )
                                },
                                summary = {
                                    val text = if (uiState.sniffers.isEmpty()) {
                                        stringResource(Res.string.not_set)
                                    } else {
                                        uiState.sniffers.joinToString("\n")
                                    }
                                    Text(text)
                                },
                                valueToText = { AnnotatedString(it) },
                            )
                        }
                    }
                }
            }
        }

        BoxedVerticalScrollbar(
            modifier = Modifier
                .padding(contentPadding)
                .fillMaxHeight(),
            adapter = rememberScrollbarAdapter(scrollState = listState),
            style = HusiScrollbarDefaults.style(),
        )
    }
}

private val networkTypes = listOf(
    SingBoxConstants.NETWORK_TYPE_WIFI,
    SingBoxConstants.NETWORK_TYPE_CELLULAR,
    SingBoxConstants.NETWORK_TYPE_ETHERNET,
    SingBoxConstants.NETWORK_TYPE_OTHER,
)

internal val sniffers = listOf(
    SingBoxConstants.SNIFF_HTTP,
    SingBoxConstants.SNIFF_TLS,
    SingBoxConstants.SNIFF_QUIC,
    SingBoxConstants.SNIFF_STUN,
    SingBoxConstants.SNIFF_DNS,
    SingBoxConstants.SNIFF_WIREGUARD,
    SingBoxConstants.SNIFF_TAILSCALE_DISCO,
    SingBoxConstants.SNIFF_BITTORRENT,
    SingBoxConstants.SNIFF_DTLS,
    SingBoxConstants.SNIFF_SSH,
    SingBoxConstants.SNIFF_RDP,
    SingBoxConstants.SNIFF_NTP,
)

internal val clients = listOf(
    SingBoxConstants.CLIENT_CHROMIUM,
    SingBoxConstants.CLIENT_SAFARI,
    SingBoxConstants.CLIENT_FIREFOX,
    SingBoxConstants.CLIENT_QUIC_GO,
    SingBoxConstants.CLIENT_TAILSCALE,
    SingBoxConstants.CLIENT_UNKNOWN,
)

internal data class SelectedLine(
    val start: Int,
    val end: Int,
    val cursor: Int,
    val raw: String,
) {
    val text = raw.removeSuffix("\r")
    val suffix = if (raw.endsWith('\r')) "\r" else ""
}

internal fun selectedLine(text: String, selection: TextRange): SelectedLine? {
    if (!selection.collapsed) return null

    val cursor = selection.end.fastCoerceIn(0, text.length)
    val end = text.indexOf('\n', cursor).let {
        if (it >= 0) {
            it
        } else {
            text.length
        }
    }
    val start = if (cursor == 0) {
        0
    } else {
        text.lastIndexOf('\n', cursor - 1).let {
            if (it >= 0) {
                it + 1
            } else {
                0
            }
        }
    }
    return SelectedLine(
        start = start,
        end = end,
        cursor = cursor,
        raw = text.substring(start, end),
    )
}

@Composable
private fun ClientAutoCompleteTextField(
    state: TextFieldState,
    onOk: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val text = state.text.toString()
    val selection = state.selection
    val token = remember(text, selection) {
        ifOrNull(text.isNotEmpty()) {
            selectedLine(text, selection)?.clientSuggestionToken()
        }
    }
    val suggestions = remember(token) {
        token?.let { findClientSuggestions(it.prefix) }.orEmpty()
    }

    AutoCompleteTextField(
        state = state,
        onOk = onOk,
        suggestions = suggestions,
        onChooseSuggestion = { suggestion ->
            val currentToken = selectedLine(state.text.toString(), state.selection)
                ?.clientSuggestionToken()
                ?: return@AutoCompleteTextField
            state.edit {
                replace(currentToken.replaceStart, currentToken.replaceEnd, suggestion)
                this.selection = TextRange(currentToken.replaceStart + suggestion.length)
            }
        },
        modifier = modifier,
        displaySuggestion = { it },
    )
}

internal data class ClientSuggestionToken(
    val replaceStart: Int,
    val replaceEnd: Int,
    val prefix: String,
)

internal fun SelectedLine.clientSuggestionToken(): ClientSuggestionToken? {
    if (cursor < start + text.length) return null

    val delimiterIndex = text.lastIndexOf(',')
    var prefixStart = if (delimiterIndex >= 0) delimiterIndex + 1 else 0
    while (prefixStart < text.length && text[prefixStart].isWhitespace()) {
        prefixStart++
    }

    return ClientSuggestionToken(
        replaceStart = start + prefixStart,
        replaceEnd = start + text.length,
        prefix = text.substring(prefixStart),
    )
}

internal fun findClientSuggestions(prefix: String): List<String> {
    return clients.filter {
        it.startsWith(prefix, ignoreCase = true) && !it.equals(prefix, ignoreCase = true)
    }
}

@Composable
private fun RuleSetAutoCompleteTextField(
    state: TextFieldState,
    onOk: () -> Unit,
    geoDirs: List<PlatformFile>,
    modifier: Modifier = Modifier,
) {
    var ruleSets by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(geoDirs) {
        ruleSets = withContext(Dispatchers.IO) {
            geoDirs.flatMap { dir ->
                dir.listFilesOrNull()
                    ?.filter { it.isRegularFile() && it.extension == "srs" }
                    ?.map { it.nameWithoutExtension }
                    .orEmpty()
            }.distinct().sorted()
        }
    }

    val text = state.text.toString()
    val selection = state.selection
    val suggestions = remember(text, selection, ruleSets) {
        val prefix = selectedLine(text, selection)?.ruleSetSuggestionPrefix() ?: return@remember emptyList()
        ruleSets.findRuleSetSuggestions(prefix, RULE_SET_SUGGESTION_LIMIT)
    }

    var showRuleSetMatchDialog by rememberSaveable {
        mutableStateOf(false)
    }
    Column(modifier = modifier) {
        AutoCompleteTextField(
            state = state,
            onOk = onOk,
            suggestions = suggestions,
            onChooseSuggestion = { suggestion ->
                val line = selectedLine(state.text.toString(), state.selection) ?: return@AutoCompleteTextField
                val linePrefix = line.raw.substringBefore(':', missingDelimiterValue = "")
                if (linePrefix.isBlank()) return@AutoCompleteTextField
                val replacement = "$linePrefix:$suggestion${line.suffix}"
                state.edit {
                    replace(line.start, line.end, replacement)
                    this.selection = TextRange(line.start + replacement.length)
                }
            },
            displaySuggestion = { it },
        )
        SimpleIconButton(
            imageVector = vectorResource(Res.drawable.manage_search),
            contentDescription = stringResource(Res.string.rule_set_match),
            onClick = { showRuleSetMatchDialog = true },
        )
    }
    if (showRuleSetMatchDialog) {
        RuleSetMatchDialog(
            onDismissRequest = { showRuleSetMatchDialog = false },
        )
    }
}

private fun PreferenceGroupScope.routeOutboundPreferences(
    uiState: RouteSettingsUiState,
    selectedProfile: ProxyEntity?,
    outbounds: List<Long>,
    outboundTitle: StringResource,
    viewModel: RouteSettingsViewModel,
    onSelectOutboundProfile: (Long) -> Unit,
) {
    item("outbound", PreferenceType.LIST) {
        ListPreference(
            value = uiState.outbound,
            onValueChange = {
                when (it) {
                    RuleEntity.OUTBOUND_PROXY,
                    RuleEntity.OUTBOUND_DIRECT,
                    RuleEntity.OUTBOUND_BLOCK,
                    RuleEntity.OUTBOUND_BRIDGE,
                        -> viewModel.setOutbound(it)

                    else -> onSelectOutboundProfile(uiState.outbound)
                }
            },
            values = outbounds,
            title = { Text(stringResource(outboundTitle)) },
            icon = {
                MaskedIcon(
                    Res.drawable.router,
                    color = IconMaskColors.IconLightBlue,
                )
            },
            summary = {
                val text = builtinOutboundName(uiState.outbound)?.let { stringResource(it) }
                    ?: selectedProfile?.displayName()
                    ?: stringResource(Res.string.not_set)
                Text(text)
            },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = {
                val id = builtinOutboundName(it) ?: Res.string.select_profile
                AnnotatedString(stringResource(id))
            },
        )
    }

    val profile = selectedProfile ?: return
    when (profile.type) {
        ProxyEntity.TYPE_WG -> {
            val currentPeer = uiState.outboundParameters.peer
            if (profile.wireGuardPeerTags().isNotEmpty() || currentPeer.isNotEmpty()) {
                item("wireguard_peer", PreferenceType.LIST) {
                    val defaultLabel = stringResource(Res.string.outbound_default)
                    val peerOptions = remember(profile, currentPeer) {
                        profile.wireGuardPeerOptions(currentPeer)
                    }
                    ListPreference(
                        value = currentPeer,
                        onValueChange = { peer ->
                            viewModel.setOutboundParameters(
                                if (peer.isBlank()) {
                                    OutboundRefParameters.EMPTY
                                } else {
                                    OutboundRefParameters(peer = peer)
                                },
                            )
                        },
                        values = peerOptions,
                        title = { Text(stringResource(Res.string.wireguard_peer)) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.label,
                                color = IconMaskColors.IconLavender,
                            )
                        },
                        summary = { Text(currentPeer.ifEmpty { defaultLabel }) },
                        type = ListPreferenceType.DROPDOWN_MENU,
                        valueToText = { AnnotatedString(it.ifEmpty { defaultLabel }) },
                    )
                }
            }
        }

        ProxyEntity.TYPE_TAILSCALE -> {
            val currentExitNode = uiState.outboundParameters.exitNode
            item("tailscale_exit_node", PreferenceType.TEXT_FIELD) {
                val defaultLabel = stringResource(Res.string.outbound_default)
                TextFieldPreference(
                    value = currentExitNode,
                    onValueChange = { node ->
                        viewModel.setOutboundParameters(
                            if (node.isBlank()) {
                                OutboundRefParameters.EMPTY
                            } else {
                                OutboundRefParameters(exitNode = node)
                            },
                        )
                    },
                    title = { Text(stringResource(Res.string.tailscale_exit_node)) },
                    textToValue = { it.trim() },
                    icon = {
                        MaskedIcon(
                            Res.drawable.outbond,
                            color = IconMaskColors.IconLightGreen,
                        )
                    },
                    summary = { Text(currentExitNode.ifEmpty { defaultLabel }) },
                    valueToText = { it },
                )
            }
        }
    }
}

// Implement a mini parser to improve performance.
internal fun SelectedLine.ruleSetSuggestionPrefix(): String? {
    if (cursor != end) return null

    val delimiterIndex = text.indexOf(':')
    if (delimiterIndex <= 0) return null

    val rawType = text.substring(0, delimiterIndex)
    val type = when {
        rawType.endsWith(RuleItem.TYPE_FLAG_PLUS_DNS) -> {
            rawType.removeSuffix(RuleItem.TYPE_FLAG_PLUS_DNS)
        }

        rawType.endsWith(RuleItem.TYPE_FLAG_MINUS_DNS) -> {
            rawType.removeSuffix(RuleItem.TYPE_FLAG_MINUS_DNS)
        }

        else -> rawType
    }
    if (type != RuleItem.TYPE_FLAG_RULE_SET) return null

    return text.substring(delimiterIndex + 1)
}

internal fun List<String>.findRuleSetSuggestions(prefix: String, limit: Int): List<String> {
    if (isEmpty() || limit <= 0) return emptyList()

    val startIndex = lowerBound(prefix)
    if (startIndex == size || !this[startIndex].startsWith(prefix)) return emptyList()

    val suggestions = ArrayList<String>(limit.coerceAtMost(size - startIndex))
    for (index in startIndex until size) {
        val candidate = this[index]
        if (!candidate.startsWith(prefix)) break

        suggestions += candidate
        if (suggestions.size >= limit) break
    }
    return suggestions
}

private fun List<String>.lowerBound(prefix: String): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high).ushr(1)
        if (this[mid] < prefix) {
            low = mid + 1
        } else {
            high = mid
        }
    }
    return low
}
