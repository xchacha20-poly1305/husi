package fr.husi.ui.dashboard

import fr.husi.tailscale.TailscaleEndpointState

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SheetValue
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import fr.husi.TrafficSortMode
import fr.husi.compose.BackHandler
import fr.husi.compose.CapsuleActionsScope
import fr.husi.compose.CapsuleHeader
import fr.husi.compose.CapsuleSearchInputField
import fr.husi.compose.CapsuleSearchTopBar
import fr.husi.compose.CapsuleTopBar
import fr.husi.compose.DropdownMenuSectionHeader
import fr.husi.compose.SagerFabClearance
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.TextButton
import fr.husi.compose.material3.Checkbox
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.PrimaryTabRow
import fr.husi.compose.material3.ScrollableDropdownMenuPopup
import fr.husi.compose.material3.Tab
import fr.husi.compose.material3.Text
import fr.husi.compose.paddingHorizontal
import fr.husi.compose.safeDrawingInsets
import fr.husi.compose.scaffoldContentWindowInsets
import fr.husi.resources.Res
import fr.husi.resources.active
import fr.husi.resources.ascending
import fr.husi.resources.by_destination
import fr.husi.resources.by_download
import fr.husi.resources.by_download_speed
import fr.husi.resources.by_inbound
import fr.husi.resources.by_matched_rule
import fr.husi.resources.by_source
import fr.husi.resources.by_time
import fr.husi.resources.by_upload
import fr.husi.resources.by_upload_speed
import fr.husi.resources.cancel
import fr.husi.resources.cleaning_services
import fr.husi.resources.close
import fr.husi.resources.connection_status
import fr.husi.resources.connection_status_closed
import fr.husi.resources.copy_success
import fr.husi.resources.dashboard_done_editing
import fr.husi.resources.dashboard_edit_widgets
import fr.husi.resources.descending
import fr.husi.resources.ensure_close_all
import fr.husi.resources.group_order_by_delay
import fr.husi.resources.group_order_by_name
import fr.husi.resources.group_order_origin
import fr.husi.resources.have_reset_network
import fr.husi.resources.layers
import fr.husi.resources.menu_dashboard
import fr.husi.resources.more
import fr.husi.resources.more_vert
import fr.husi.resources.no_thanks
import fr.husi.resources.ok
import fr.husi.resources.pause
import fr.husi.resources.play_arrow
import fr.husi.resources.proxy_set
import fr.husi.resources.public_icon
import fr.husi.resources.replay
import fr.husi.resources.reset
import fr.husi.resources.reset_connections
import fr.husi.resources.search
import fr.husi.resources.search_outbounds
import fr.husi.resources.search_proxy_sets
import fr.husi.resources.sort
import fr.husi.resources.sort_mode
import fr.husi.resources.switch_search_mode
import fr.husi.resources.traffic_connections
import fr.husi.resources.traffic_status
import fr.husi.resources.warning_amber
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.ui.StringOrRes
import fr.husi.ui.openconnect.OpenConnectAuthActions
import fr.husi.ui.openvpn.OpenVPNAuthActions
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

internal enum class DashboardPage {
    Stats,
    Connections,
    ProxySet,
}

@Composable
internal fun DashboardContent(
    modifier: Modifier = Modifier,
    dashboardViewModel: DashboardPresenter,
    openConnectController: OpenConnectAuthActions,
    openVPNController: OpenVPNAuthActions,
    onCreateRoute: ((Set<ConnectionFields>, ConnectionDetailState) -> Unit)? = null,
    targetMenu: @Composable (groupCount: Int, dismiss: () -> Unit) -> Unit,
    onOpenTailscaleEndpoint: (String) -> Unit,
    tailscaleEndpoints: List<TailscaleEndpointState>,
    targetConnected: Boolean,
    remoteSessionKey: Long?,
    remoteBanner: @Composable () -> Unit,
    page: DashboardPage? = null,
) {
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarEmitter.current

    val pagerState = rememberPagerState(
        pageCount = { DashboardPage.entries.size },
    )

    val uiState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    var isOverflowMenuExpanded by remember { mutableStateOf(false) }
    var showResetAlert by remember { mutableStateOf(false) }
    var isEditingDashboard by remember { mutableStateOf(false) }
    BackHandler(enabled = isEditingDashboard) {
        isEditingDashboard = false
    }
    val focusManager = LocalFocusManager.current
    val currentPage = page ?: DashboardPage.entries[pagerState.currentPage]
    val isConnectionsPage = currentPage == DashboardPage.Connections
    val isProxySetPage = currentPage == DashboardPage.ProxySet

    val searchBarState = rememberSearchBarState()
    val proxySetSearchBarState = rememberSearchBarState()
    val searchTextFieldState = dashboardViewModel.searchTextFieldState
    val proxySetSearchTextFieldState = dashboardViewModel.proxySetSearchTextFieldState
    val searchInputField: @Composable () -> Unit = {
        CapsuleSearchInputField(
            textFieldState = searchTextFieldState,
            searchBarState = searchBarState,
            onSearch = { focusManager.clearFocus() },
            placeholder = { Text(stringResource(Res.string.search)) },
            leadingIcon = {
                Icon(vectorResource(Res.drawable.search), null)
            },
            trailingIcon = if (searchBarState.currentValue == SearchBarValue.Expanded) {
                {
                    SimpleIconButton(
                        imageVector = vectorResource(Res.drawable.close),
                        contentDescription = stringResource(Res.string.cancel),
                        onClick = {
                            dashboardViewModel.clearSearchQuery()
                            scope.launch { searchBarState.animateToCollapsed() }
                        },
                    )
                }
            } else {
                null
            },
        )
    }
    val proxySetSearchInputField: @Composable () -> Unit = {
        CapsuleSearchInputField(
            textFieldState = proxySetSearchTextFieldState,
            searchBarState = proxySetSearchBarState,
            onSearch = { focusManager.clearFocus() },
            placeholder = {
                Text(
                    stringResource(
                        when (uiState.proxySetQuery.mode) {
                            ProxySetSearchMode.Outbound -> Res.string.search_outbounds
                            ProxySetSearchMode.ProxySet -> Res.string.search_proxy_sets
                        },
                    ),
                )
            },
            leadingIcon = {
                SimpleIconButton(
                    imageVector = vectorResource(
                        when (uiState.proxySetQuery.mode) {
                            ProxySetSearchMode.Outbound -> Res.drawable.public_icon
                            ProxySetSearchMode.ProxySet -> Res.drawable.layers
                        },
                    ),
                    contentDescription = stringResource(Res.string.switch_search_mode),
                    onClick = dashboardViewModel::toggleProxySetSearchMode,
                )
            },
            trailingIcon = if (proxySetSearchBarState.currentValue == SearchBarValue.Expanded) {
                {
                    SimpleIconButton(
                        imageVector = vectorResource(Res.drawable.close),
                        contentDescription = stringResource(Res.string.cancel),
                        onClick = {
                            dashboardViewModel.clearProxySetSearch()
                            scope.launch { proxySetSearchBarState.animateToCollapsed() }
                        },
                    )
                }
            } else {
                null
            },
        )
    }
    val windowInsets = safeDrawingInsets()

    LaunchedEffect(currentPage) {
        if (currentPage != DashboardPage.Stats) {
            isEditingDashboard = false
        }
        if (currentPage != DashboardPage.ProxySet) {
            dashboardViewModel.clearProxySetSearch()
            proxySetSearchBarState.animateToCollapsed()
        }
    }

    LaunchedEffect(searchBarState.currentValue) {
        if (searchBarState.currentValue == SearchBarValue.Collapsed) {
            dashboardViewModel.clearSearchQuery()
        }
    }

    LaunchedEffect(proxySetSearchBarState.currentValue) {
        when (proxySetSearchBarState.currentValue) {
            SearchBarValue.Expanded -> dashboardViewModel.closeProxyGroupSearch()
            SearchBarValue.Collapsed -> dashboardViewModel.clearProxySetGlobalQuery()
        }
    }

    LaunchedEffect(uiState.proxySetQuery.searchingProxyGroup) {
        if (uiState.proxySetQuery.searchingProxyGroup != null) {
            proxySetSearchBarState.animateToCollapsed()
        }
    }

    var isResumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(dashboardViewModel) {
        isResumed = true
        dashboardViewModel.setDashboardActive(true)
        onPauseOrDispose {
            isResumed = false
            dashboardViewModel.setDashboardActive(false)
        }
    }

    LaunchedEffect(isResumed, remoteSessionKey, targetConnected) {
        if (isResumed) {
            dashboardViewModel.initialize(targetConnected)
        }
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val hazeState = rememberHazeState()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = scaffoldContentWindowInsets(),
        topBar = {
            CapsuleHeader(
                hazeState = hazeState,
                scrollBehavior = scrollBehavior,
            ) {
                Column(
                    modifier = Modifier.windowInsetsPadding(
                        windowInsets.only(WindowInsetsSides.Top),
                    ),
                ) {
                    if (isConnectionsPage) {
                        CapsuleSearchTopBar(
                            hazeState = hazeState,
                            inputField = searchInputField,
                            navigationIcon = null,
                            actions = {
                                CapsuleActionButton {
                                    SimpleIconButton(
                                        imageVector = if (uiState.isPause) {
                                            vectorResource(Res.drawable.play_arrow)
                                        } else {
                                            vectorResource(Res.drawable.pause)
                                        },
                                        contentDescription = stringResource(Res.string.pause),
                                        onClick = { dashboardViewModel.togglePause() },
                                    )
                                }
                                if (!uiState.isRemote) {
                                    CapsuleActionButton {
                                        SimpleIconButton(
                                            imageVector = vectorResource(Res.drawable.cleaning_services),
                                            contentDescription = stringResource(Res.string.reset_connections),
                                            onClick = { showResetAlert = true },
                                        )
                                    }
                                }
                                CapsuleActionButton {
                                    Box {
                                        SimpleIconButton(
                                            imageVector = vectorResource(Res.drawable.more_vert),
                                            contentDescription = stringResource(Res.string.more),
                                            onClick = { isOverflowMenuExpanded = true },
                                        )

                                        ScrollableDropdownMenuPopup(
                                            expanded = isOverflowMenuExpanded,
                                            onDismissRequest = { isOverflowMenuExpanded = false },
                                        ) {
                                            targetMenu(4) { isOverflowMenuExpanded = false }
                                            DropdownMenuGroup(
                                                shapes = MenuDefaults.groupShape(1, 4),
                                            ) {
                                                DropdownMenuSectionHeader(stringResource(Res.string.sort))
                                                DropdownMenuItem(
                                                    selected = !uiState.isDescending,
                                                    onClick = {
                                                        dashboardViewModel.setSortDescending(false)
                                                        isOverflowMenuExpanded = false
                                                    },
                                                    text = { Text(stringResource(Res.string.ascending)) },
                                                    shapes = MenuDefaults.itemShape(0, 2),
                                                )
                                                DropdownMenuItem(
                                                    selected = uiState.isDescending,
                                                    onClick = {
                                                        dashboardViewModel.setSortDescending(true)
                                                        isOverflowMenuExpanded = false
                                                    },
                                                    text = { Text(stringResource(Res.string.descending)) },
                                                    shapes = MenuDefaults.itemShape(1, 2),
                                                )
                                            }

                                            Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))

                                            DropdownMenuGroup(
                                                shapes = MenuDefaults.groupShape(2, 4),
                                            ) {
                                                DropdownMenuSectionHeader(stringResource(Res.string.sort_mode))
                                                val sortModes = TrafficSortMode.values
                                                for ((i, sortMode) in sortModes.withIndex()) {
                                                    val text = when (sortMode) {
                                                        TrafficSortMode.START -> Res.string.by_time
                                                        TrafficSortMode.INBOUND -> Res.string.by_inbound
                                                        TrafficSortMode.UPLOAD -> Res.string.by_upload
                                                        TrafficSortMode.DOWNLOAD -> Res.string.by_download
                                                        TrafficSortMode.UPLOAD_SPEED -> Res.string.by_upload_speed
                                                        TrafficSortMode.DOWNLOAD_SPEED -> Res.string.by_download_speed
                                                        TrafficSortMode.SRC -> Res.string.by_source
                                                        TrafficSortMode.DST -> Res.string.by_destination
                                                        TrafficSortMode.MATCHED_RULE -> Res.string.by_matched_rule
                                                        else -> throw IllegalArgumentException("$sortMode impossible")
                                                    }
                                                    DropdownMenuItem(
                                                        checked = sortMode == uiState.sortMode,
                                                        onCheckedChange = {
                                                            if (!it) return@DropdownMenuItem
                                                            isOverflowMenuExpanded = false
                                                            dashboardViewModel.setSortMode(sortMode)
                                                        },
                                                        text = { Text(stringResource(text)) },
                                                        shapes = MenuDefaults.itemShape(
                                                            i,
                                                            sortModes.size,
                                                        ),
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))

                                            DropdownMenuGroup(
                                                shapes = MenuDefaults.groupShape(3, 4),
                                            ) {
                                                DropdownMenuSectionHeader(stringResource(Res.string.connection_status))
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(Res.string.active)) },
                                                    onClick = {
                                                        dashboardViewModel.setQueryActivate(!uiState.showActivate)
                                                    },
                                                    leadingIcon = {
                                                        Checkbox(
                                                            checked = uiState.showActivate,
                                                            onCheckedChange = null,
                                                        )
                                                    },
                                                    shape = MenuDefaults.itemShape(0, 2).shape,
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(Res.string.connection_status_closed)) },
                                                    onClick = {
                                                        dashboardViewModel.setQueryClosed(!uiState.showClosed)
                                                    },
                                                    leadingIcon = {
                                                        Checkbox(
                                                            checked = uiState.showClosed,
                                                            onCheckedChange = null,
                                                        )
                                                    },
                                                    shape = MenuDefaults.itemShape(1, 2).shape,
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            windowInsets = windowInsets.only(WindowInsetsSides.Horizontal),
                            scrollBehavior = scrollBehavior,
                        )
                    } else if (isProxySetPage) {
                        CapsuleSearchTopBar(
                            hazeState = hazeState,
                            inputField = proxySetSearchInputField,
                            navigationIcon = null,
                            actions = {
                                DashboardPageOverflowMenu(
                                    expanded = isOverflowMenuExpanded,
                                    onExpandedChange = { isOverflowMenuExpanded = it },
                                    targetMenu = targetMenu,
                                ) { dismiss ->
                                    ProxySetOrderMenuItems(
                                        proxySetOrder = uiState.proxySetOrder,
                                        onSelect = { order ->
                                            dismiss()
                                            dashboardViewModel.setProxySetOrder(order)
                                        },
                                    )
                                }
                            },
                            windowInsets = windowInsets.only(WindowInsetsSides.Horizontal),
                            scrollBehavior = scrollBehavior,
                        )
                    } else {
                        CapsuleTopBar(
                            hazeState = hazeState,
                            navigationIcon = null,
                            title = {
                                Text(
                                    stringResource(
                                        if (page == null) {
                                            Res.string.menu_dashboard
                                        } else {
                                            Res.string.traffic_status
                                        },
                                    ),
                                )
                            },
                            actions = {
                                if (isEditingDashboard) {
                                    CapsuleActionButton {
                                        SimpleIconButton(
                                            imageVector = vectorResource(Res.drawable.replay),
                                            contentDescription = stringResource(Res.string.reset),
                                            onClick = { dashboardViewModel.resetDashboardWidgets() },
                                        )
                                    }
                                }
                                DashboardPageOverflowMenu(
                                    expanded = isOverflowMenuExpanded,
                                    onExpandedChange = { isOverflowMenuExpanded = it },
                                    targetMenu = targetMenu,
                                ) { dismiss ->
                                    EditWidgetsMenuItem(
                                        isEditingDashboard = isEditingDashboard,
                                        onClick = {
                                            dismiss()
                                            isEditingDashboard = !isEditingDashboard
                                        },
                                    )
                                }
                            },
                            windowInsets = windowInsets.only(WindowInsetsSides.Horizontal),
                            scrollBehavior = scrollBehavior,
                        )
                    }
                    remoteBanner()

                    if (page == null) {
                        PrimaryTabRow(
                            selectedTabIndex = pagerState.currentPage,
                            containerColor = Color.Transparent,
                        ) {
                            for ((index, tab) in DashboardPage.entries.withIndex()) {
                                Tab(
                                    text = {
                                        Text(
                                            stringResource(
                                                when (tab) {
                                                    DashboardPage.Stats -> Res.string.traffic_status
                                                    DashboardPage.Connections -> Res.string.traffic_connections
                                                    DashboardPage.ProxySet -> Res.string.proxy_set
                                                },
                                            ),
                                        )
                                    },
                                    selected = currentPage == tab,
                                    onClick = {
                                        scope.launch { pagerState.animateScrollToPage(index) }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        val pageContentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            bottom = max(innerPadding.calculateBottomPadding(), SagerFabClearance),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .paddingHorizontal(innerPadding)
                .hazeSource(hazeState),
        ) {
            val pageContent: @Composable (DashboardPage) -> Unit = { dashboardPage ->
                when (dashboardPage) {
                    DashboardPage.Stats -> DashboardStatusScreen(
                        tailscaleEndpoints = tailscaleEndpoints,
                        uiState = uiState,
                        openConnectController = openConnectController,
                        openVPNController = openVPNController,
                        contentPadding = pageContentPadding,
                        detectIP = dashboardViewModel::detectIP,
                        selectClashMode = { dashboardViewModel.setClashMode(it) },
                        setSystemProxyEnabled = { dashboardViewModel.setSystemProxyEnabled(it) },
                        showError = { message ->
                            snackbar.show(StringOrRes.Direct(message))
                        },
                        onCopySuccess = {
                            snackbar.show(StringOrRes.Res(Res.string.copy_success))
                        },
                        isEditing = isEditingDashboard,
                        onWidgetsChange = { dashboardViewModel.setDashboardWidgets(it) },
                        onOpenTailscaleEndpoint = onOpenTailscaleEndpoint,
                    )

                    DashboardPage.Connections -> DashboardConnectionsScreen(
                        uiState = uiState,
                        contentPadding = pageContentPadding,
                        resolveProcessInfo = dashboardViewModel::resolveProcessInfo,
                        closeConnection = { uuid ->
                            dashboardViewModel.closeConnection(uuid)
                        },
                        onConnectionClick = dashboardViewModel::selectConnection,
                    )

                    DashboardPage.ProxySet -> DashboardProxySetScreen(
                        uiState = uiState,
                        contentPadding = pageContentPadding,
                        selectProxy = { group, proxy ->
                            dashboardViewModel.selectOutbound(group, proxy)
                        },
                        clearFixedProxy = dashboardViewModel::clearFixedProxy,
                        urlTestForSingle = dashboardViewModel::urlTestForSingle,
                        urlTestForGroup = dashboardViewModel::urlTestForGroup,
                        groupSearchTextFieldState = dashboardViewModel.proxyGroupSearchTextFieldState,
                        openGroupSearch = dashboardViewModel::openProxyGroupSearch,
                        closeGroupSearch = dashboardViewModel::closeProxyGroupSearch,
                    )
                }
            }
            if (page != null) {
                pageContent(page)
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { index ->
                    pageContent(DashboardPage.entries[index])
                }
            }
        }
    }

    ExpandedFullScreenSearchBar(
        state = searchBarState,
        inputField = searchInputField,
        windowInsets = { SearchBarDefaults.fullScreenWindowInsets.union(safeDrawingInsets()) },
    ) {
        DashboardConnectionsScreen(
            uiState = uiState,
            contentPadding = PaddingValues(),
            resolveProcessInfo = dashboardViewModel::resolveProcessInfo,
            closeConnection = { uuid ->
                dashboardViewModel.closeConnection(uuid)
            },
            onConnectionClick = dashboardViewModel::selectConnection,
        )
    }

    uiState.selectedConnection?.let { connection ->
        ModalBottomSheet(
            onDismissRequest = { dashboardViewModel.selectConnection(null) },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
        ) {
            ConnectionDetailSheet(
                connection = connection,
                resolveProcessInfo = dashboardViewModel::resolveProcessInfo,
                closeConnection = dashboardViewModel::closeConnection,
                blockSmartConnection = dashboardViewModel::blockSmartConnection,
                onDismiss = { dashboardViewModel.selectConnection(null) },
                openRouteSettings = onCreateRoute?.let { create ->
                    { fields, selectedConnection ->
                        dashboardViewModel.selectConnection(null)
                        create(fields, selectedConnection)
                    }
                },
            )
        }
    }

    if (showResetAlert) AlertDialog(
        onDismissRequest = { showResetAlert = false },
        confirmButton = {
            TextButton(stringResource(Res.string.ok)) {
                dashboardViewModel.resetNetwork()
                snackbar.show(StringOrRes.Res(Res.string.have_reset_network))
                showResetAlert = false
            }
        },
        dismissButton = {
            TextButton(stringResource(Res.string.no_thanks)) {
                showResetAlert = false
            }
        },
        icon = {
            Icon(vectorResource(Res.drawable.warning_amber), null)
        },
        title = { Text(stringResource(Res.string.reset_connections)) },
        text = { Text(stringResource(Res.string.ensure_close_all, uiState.activeConnectionCount)) },
    )

}

@Composable
private fun CapsuleActionsScope.DashboardPageOverflowMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    targetMenu: @Composable (groupCount: Int, dismiss: () -> Unit) -> Unit,
    pageMenuGroup: @Composable (dismiss: () -> Unit) -> Unit,
) {
    val dismiss = { onExpandedChange(false) }
    CapsuleActionButton {
        Box {
            SimpleIconButton(
                imageVector = vectorResource(Res.drawable.more_vert),
                contentDescription = stringResource(Res.string.more),
                onClick = { onExpandedChange(true) },
            )
            ScrollableDropdownMenuPopup(
                expanded = expanded,
                onDismissRequest = dismiss,
            ) {
                targetMenu(2, dismiss)
                Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShape(1, 2),
                ) {
                    pageMenuGroup(dismiss)
                }
            }
        }
    }
}

@Composable
private fun EditWidgetsMenuItem(
    isEditingDashboard: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                stringResource(
                    if (isEditingDashboard) {
                        Res.string.dashboard_done_editing
                    } else {
                        Res.string.dashboard_edit_widgets
                    },
                ),
            )
        },
        onClick = onClick,
        shape = MenuDefaults.itemShape(0, 1).shape,
    )
}

@Composable
private fun ProxySetOrderMenuItems(
    proxySetOrder: Int,
    onSelect: (Int) -> Unit,
) {
    DropdownMenuSectionHeader(stringResource(Res.string.sort_mode))
    val orders = ProxySetOrder.values
    for ((i, order) in orders.withIndex()) {
        val text = when (order) {
            ProxySetOrder.ORIGIN -> Res.string.group_order_origin
            ProxySetOrder.BY_NAME -> Res.string.group_order_by_name
            ProxySetOrder.BY_DELAY -> Res.string.group_order_by_delay
            else -> continue
        }
        DropdownMenuItem(
            selected = proxySetOrder == order,
            onClick = { onSelect(order) },
            text = { Text(stringResource(text)) },
            shapes = MenuDefaults.itemShape(i, orders.size),
        )
    }
}
