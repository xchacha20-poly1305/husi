package fr.husi.ui.profile

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.result.LocalResultEventBus
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import fr.husi.compose.BackHandler
import fr.husi.compose.CapsuleTopBar
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceType
import fr.husi.compose.ProvidePreferenceLocals
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.TextButton
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.compose.withNavigation
import fr.husi.fmt.wireguard.DEFAULT_WIREGUARD_PORT
import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.apply
import fr.husi.resources.close
import fr.husi.resources.copyright
import fr.husi.resources.directions_boat
import fr.husi.resources.done
import fr.husi.resources.fingerprint
import fr.husi.resources.label
import fr.husi.resources.no
import fr.husi.resources.ok
import fr.husi.resources.persistent_keepalive_interval
import fr.husi.resources.pre_shared_key
import fr.husi.resources.question_mark
import fr.husi.resources.replay
import fr.husi.resources.reserved
import fr.husi.resources.router
import fr.husi.resources.server_address
import fr.husi.resources.server_port
import fr.husi.resources.peers
import fr.husi.resources.unsaved_changes_prompt
import fr.husi.resources.vpn_key
import fr.husi.resources.wireguard_peer_tag
import fr.husi.resources.wireguard_public_key
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
fun WireGuardPeerEditorScreen(
    initialPeer: WireGuardPeer,
    resultKey: String,
    onBack: () -> Unit,
) {
    val viewModel: WireGuardPeerEditorViewModel = viewModel {
        WireGuardPeerEditorViewModel(initialPeer)
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDirty by viewModel.isDirty.collectAsStateWithLifecycle()
    val resultBus = LocalResultEventBus.current

    var showBackAlert by remember { mutableStateOf(false) }

    val saveAndExit: () -> Unit = {
        resultBus.sendResult(resultKey, viewModel.toPeer())
        onBack()
    }
    val confirmBack: () -> Unit = {
        if (isDirty) {
            showBackAlert = true
        } else {
            onBack()
        }
    }

    BackHandler(enabled = isDirty) {
        showBackAlert = true
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val windowInsets = WindowInsets.safeDrawing
    val hazeState = rememberHazeState()
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CapsuleTopBar(
                hazeState = hazeState,
                navigationIcon = {
                    SimpleIconButton(
                        imageVector = vectorResource(Res.drawable.close),
                        contentDescription = stringResource(Res.string.close),
                        onClick = confirmBack,
                    )
                },
                title = { Text(stringResource(Res.string.peers)) },
                windowInsets = windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                scrollBehavior = scrollBehavior,
                actions = {
                    CapsuleActionButton {
                        SimpleIconButton(
                            imageVector = vectorResource(Res.drawable.done),
                            contentDescription = stringResource(Res.string.apply),
                            onClick = saveAndExit,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        ProvidePreferenceLocals {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(hazeState),
                contentPadding = innerPadding.withNavigation(),
            ) {
                preferenceGroup {
                    item("tag", PreferenceType.TEXT_FIELD) {
                        TextFieldPreference(
                            value = uiState.tag,
                            onValueChange = viewModel::setTag,
                            title = { Text(stringResource(Res.string.wireguard_peer_tag)) },
                            textToValue = { it.trim() },
                            icon = {
                                MaskedIcon(
                                    Res.drawable.label,
                                    color = IconMaskColors.IconLavender,
                                )
                            },
                            summary = { Text(contentOrUnset(uiState.tag)) },
                            valueToText = { it },
                        )
                    }
                    item("address", PreferenceType.TEXT_FIELD) {
                        TextFieldPreference(
                            value = uiState.address,
                            onValueChange = viewModel::setAddress,
                            title = { Text(stringResource(Res.string.server_address)) },
                            textToValue = { it },
                            icon = {
                                MaskedIcon(
                                    Res.drawable.router,
                                    color = IconMaskColors.IconLightBlue,
                                )
                            },
                            summary = { Text(contentOrUnset(uiState.address)) },
                            valueToText = { it },
                        )
                    }
                    item("port", PreferenceType.TEXT_FIELD) {
                        TextFieldPreference(
                            value = uiState.port,
                            onValueChange = viewModel::setPort,
                            title = { Text(stringResource(Res.string.server_port)) },
                            textToValue = { it.toIntOrNull() ?: DEFAULT_WIREGUARD_PORT },
                            icon = {
                                MaskedIcon(
                                    Res.drawable.directions_boat,
                                    color = IconMaskColors.IconLightOrange,
                                )
                            },
                            summary = { Text(contentOrUnset(uiState.port)) },
                            valueToText = { it.toString() },
                            textField = { state, onOk ->
                                UIntegerTextField(state, onOk)
                            },
                        )
                    }
                    item("public_key", PreferenceType.TEXT_FIELD) {
                        TextFieldPreference(
                            value = uiState.publicKey,
                            onValueChange = viewModel::setPublicKey,
                            title = { Text(stringResource(Res.string.wireguard_public_key)) },
                            textToValue = { it },
                            icon = {
                                MaskedIcon(Res.drawable.copyright, color = IconMaskColors.IconCyan)
                            },
                            summary = { Text(contentOrUnset(uiState.publicKey)) },
                            valueToText = { it },
                        )
                    }
                    item("pre_shared_key", PreferenceType.TEXT_FIELD) {
                        PasswordPreference(
                            value = uiState.preSharedKey,
                            onValueChange = viewModel::setPreSharedKey,
                            title = { Text(stringResource(Res.string.pre_shared_key)) },
                            icon = {
                                MaskedIcon(
                                    resource = Res.drawable.vpn_key,
                                    color = IconMaskColors.IconCoral,
                                    shape = IconMaskShapes.risk(),
                                )
                            },
                        )
                    }
                    item("reserved", PreferenceType.TEXT_FIELD) {
                        TextFieldPreference(
                            value = uiState.reserved,
                            onValueChange = viewModel::setReserved,
                            title = { Text(stringResource(Res.string.reserved)) },
                            textToValue = { it },
                            icon = {
                                MaskedIcon(
                                    resource = Res.drawable.fingerprint,
                                    color = IconMaskColors.IconCoral,
                                    shape = IconMaskShapes.route(),
                                )
                            },
                            summary = { Text(contentOrUnset(uiState.reserved)) },
                            valueToText = { it },
                            textField = { state, onOk ->
                                MultilineTextField(state, onOk)
                            },
                        )
                    }
                    item("persistent_keepalive_interval", PreferenceType.TEXT_FIELD) {
                        TextFieldPreference(
                            value = uiState.persistentKeepaliveInterval,
                            onValueChange = viewModel::setPersistentKeepaliveInterval,
                            title = { Text(stringResource(Res.string.persistent_keepalive_interval)) },
                            textToValue = { it.toIntOrNull() ?: 0 },
                            icon = {
                                MaskedIcon(
                                    Res.drawable.replay,
                                    color = IconMaskColors.IconLightOrange,
                                )
                            },
                            summary = {
                                Text(contentOrUnset(uiState.persistentKeepaliveInterval))
                            },
                            valueToText = { it.toString() },
                            textField = { state, onOk ->
                                UIntegerTextField(state, onOk)
                            },
                        )
                    }
                }
            }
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
                    onBack()
                }
            },
            icon = { Icon(vectorResource(Res.drawable.question_mark), null) },
            title = { Text(stringResource(Res.string.unsaved_changes_prompt)) },
        )
    }
}
