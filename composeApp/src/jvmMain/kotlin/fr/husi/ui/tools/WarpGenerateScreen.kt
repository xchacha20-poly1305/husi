package fr.husi.ui.tools

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import fr.husi.compose.BoxedVerticalScrollbar
import fr.husi.compose.CapsuleTopBar
import fr.husi.compose.DropDownSelector
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.material3.Button
import fr.husi.compose.material3.Card
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.compose.theme.HusiScrollbarDefaults
import fr.husi.compose.withNavigation
import fr.husi.ktx.readableMessage
import fr.husi.resources.Res
import fr.husi.resources.arrow_back
import fr.husi.resources.back
import fr.husi.resources.error
import fr.husi.resources.error_title
import fr.husi.resources.ok
import fr.husi.resources.protocol
import fr.husi.resources.warp_accept_tos
import fr.husi.resources.warp_account_free
import fr.husi.resources.warp_account_type
import fr.husi.resources.warp_account_unknown
import fr.husi.resources.warp_account_warp_plus
import fr.husi.resources.warp_account_zero_trust
import fr.husi.resources.warp_alternate_endpoints
import fr.husi.resources.warp_device_id
import fr.husi.resources.warp_edit_profile
import fr.husi.resources.warp_fallback_tip
import fr.husi.resources.warp_generate
import fr.husi.resources.warp_generate_action
import fr.husi.resources.warp_imported_snackbar
import fr.husi.resources.warp_imported_title
import fr.husi.resources.warp_jwt_label
import fr.husi.resources.warp_license_jwt_conflict
import fr.husi.resources.warp_license_label
import fr.husi.resources.warp_protocol_masque
import fr.husi.resources.warp_protocol_wireguard
import fr.husi.resources.warp_selected_endpoint
import fr.husi.resources.warp_tos_link
import fr.husi.resources.warp_use_ipv6
import fr.husi.ui.NavRoutes
import fr.husi.ui.StringOrRes
import io.github.oikvpqya.compose.fastscroller.rememberScrollbarAdapter
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun WarpGenerateScreen(
    modifier: Modifier = Modifier,
    viewModel: WarpGenerateViewModel = viewModel { WarpGenerateViewModel() },
    onBack: () -> Unit,
    onOpenProfileEditor: (NavRoutes.ProfileEditor) -> Unit,
) {
    val snackbar = LocalSnackbarEmitter.current
    val windowInsets = WindowInsets.safeDrawing
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val hazeState = rememberHazeState()

    LaunchedEffect(viewModel) {
        viewModel.uiEvent.collect { event ->
            when (event) {
                WarpGenerateUiEvent.Imported -> {
                    snackbar.show(StringOrRes.Res(Res.string.warp_imported_snackbar))
                }
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CapsuleTopBar(
                hazeState = hazeState,
                navigationIcon = {
                    SimpleIconButton(
                        imageVector = vectorResource(Res.drawable.arrow_back),
                        contentDescription = stringResource(Res.string.back),
                        onClick = onBack,
                    )
                },
                title = { Text(stringResource(Res.string.warp_generate)) },
                windowInsets = windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        WarpGenerateContent(
            modifier = Modifier.hazeSource(hazeState),
            contentPadding = innerPadding.withNavigation(),
            viewModel = viewModel,
            onOpenProfileEditor = onOpenProfileEditor,
        )
    }
}

@Composable
private fun WarpGenerateContent(
    contentPadding: PaddingValues,
    viewModel: WarpGenerateViewModel,
    onOpenProfileEditor: (NavRoutes.ProfileEditor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val layoutDirection = LocalLayoutDirection.current
    val uriHandler = LocalUriHandler.current
    val masqueLabel = stringResource(Res.string.warp_protocol_masque)
    val wireGuardLabel = stringResource(Res.string.warp_protocol_wireguard)

    Row(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(scrollState)
                .padding(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                ),
        ) {
            Spacer(modifier = Modifier.height(contentPadding.calculateTopPadding()))

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                ) {
                    DropDownSelector(
                        label = { Text(stringResource(Res.string.protocol)) },
                        value = uiState.protocol,
                        values = WarpProtocol.entries,
                        onValueChange = viewModel::setProtocol,
                        displayValue = { protocol ->
                            when (protocol) {
                                WarpProtocol.MASQUE -> masqueLabel
                                WarpProtocol.WireGuard -> wireGuardLabel
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !uiState.isGenerating) {
                                viewModel.setUseIpv6(!uiState.useIpv6)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(Res.string.warp_use_ipv6),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Switch(
                            checked = uiState.useIpv6,
                            onCheckedChange = viewModel::setUseIpv6,
                            enabled = !uiState.isGenerating,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = uiState.license,
                        onValueChange = viewModel::setLicense,
                        label = { Text(stringResource(Res.string.warp_license_label)) },
                        singleLine = true,
                        enabled = !uiState.isGenerating,
                        isError = uiState.hasConflictingCredentials,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedTextField(
                        value = uiState.jwt,
                        onValueChange = viewModel::setJwt,
                        label = { Text(stringResource(Res.string.warp_jwt_label)) },
                        singleLine = true,
                        enabled = !uiState.isGenerating,
                        isError = uiState.hasConflictingCredentials,
                        supportingText = if (uiState.hasConflictingCredentials) {
                            { Text(stringResource(Res.string.warp_license_jwt_conflict)) }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !uiState.isGenerating) {
                                viewModel.setAcceptTos(!uiState.acceptTos)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = uiState.acceptTos,
                            onCheckedChange = viewModel::setAcceptTos,
                            enabled = !uiState.isGenerating,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(Res.string.warp_accept_tos),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = stringResource(Res.string.warp_tos_link),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable { uriHandler.openUri(WARP_TOS_URL) }
                                    .padding(vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp, horizontal = 24.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = viewModel::generate,
                    enabled = uiState.canGenerate,
                ) {
                    Text(stringResource(Res.string.warp_generate_action))
                }
            }

            if (uiState.isGenerating) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
            }

            uiState.result?.let { imported ->
                WarpImportedResultCard(
                    result = imported,
                    onEditProfile = {
                        onOpenProfileEditor(
                            NavRoutes.ProfileEditor(
                                type = imported.profileType,
                                id = imported.profileId,
                            ),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .animateContentSize(),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            Spacer(modifier = Modifier.height(contentPadding.calculateBottomPadding()))
        }

        BoxedVerticalScrollbar(
            modifier = Modifier
                .padding(contentPadding)
                .fillMaxHeight(),
            adapter = rememberScrollbarAdapter(scrollState = scrollState),
            style = HusiScrollbarDefaults.style(),
        )
    }

    uiState.alert?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissAlert,
            confirmButton = {
                TextButton(onClick = viewModel::dismissAlert) {
                    Text(stringResource(Res.string.ok))
                }
            },
            icon = { Icon(vectorResource(Res.drawable.error), null) },
            title = { Text(stringResource(Res.string.error_title)) },
            text = { Text(error.readableMessage) },
        )
    }
}

@Composable
private fun WarpImportedResultCard(
    result: WarpImportedResult,
    onEditProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accountTypeText = when (result.accountType) {
        WarpAccountType.Free -> stringResource(Res.string.warp_account_free)
        WarpAccountType.WarpPlus -> stringResource(Res.string.warp_account_warp_plus)
        WarpAccountType.ZeroTrust -> stringResource(Res.string.warp_account_zero_trust)
        WarpAccountType.Unknown -> stringResource(Res.string.warp_account_unknown)
    }

    OutlinedCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(Res.string.warp_imported_title, result.profileName),
                style = MaterialTheme.typography.titleMedium,
            )

            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${stringResource(Res.string.warp_device_id)}: ${result.deviceId}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = "${stringResource(Res.string.warp_account_type)}: $accountTypeText",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "${stringResource(Res.string.warp_selected_endpoint)}: ${result.selectedEndpoint}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            if (result.alternateEndpoints.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = stringResource(Res.string.warp_alternate_endpoints),
                    style = MaterialTheme.typography.titleSmall,
                )
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (endpoint in result.alternateEndpoints) {
                            val suffix = if (endpoint.source.isNotEmpty()) " (${endpoint.source})" else ""
                            Text(
                                text = "${endpoint.label}: ${endpoint.address}$suffix",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }

            result.fallbackTipEndpoint?.let { tipEndpoint ->
                Text(
                    text = stringResource(Res.string.warp_fallback_tip, tipEndpoint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(onClick = onEditProfile) {
                    Text(stringResource(Res.string.warp_edit_profile))
                }
            }
        }
    }
}
