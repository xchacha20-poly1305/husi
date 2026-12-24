package fr.husi.ui.profile

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.result.ResultEffect
import fr.husi.compose.BackHandler
import fr.husi.compose.BoxedVerticalScrollbar
import fr.husi.compose.CapsuleTopBar
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.MaskedIcon
import fr.husi.compose.Preference
import fr.husi.compose.PreferenceType
import fr.husi.compose.ProvidePreferenceLocals
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextButton
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.compose.theme.HusiScrollbarDefaults
import fr.husi.fmt.config.ConfigBean
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.apply
import fr.husi.resources.cancel
import fr.husi.resources.close
import fr.husi.resources.custom_config
import fr.husi.resources.delete
import fr.husi.resources.delete_confirm_prompt
import fr.husi.resources.done
import fr.husi.resources.emoji_symbols
import fr.husi.resources.is_outbound_only
import fr.husi.resources.layers
import fr.husi.resources.lines
import fr.husi.resources.no
import fr.husi.resources.not_set
import fr.husi.resources.ok
import fr.husi.resources.outbond
import fr.husi.resources.profile_name
import fr.husi.resources.question_mark
import fr.husi.resources.unsaved_changes_prompt
import fr.husi.resources.warning
import fr.husi.ui.jsoneditor.ConfigSchema
import fr.husi.ui.NavRoutes
import io.github.oikvpqya.compose.fastscroller.rememberScrollbarAdapter
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import kotlin.random.Random

@Composable
fun ConfigSettingScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: ConfigSettingsViewModel =
        profileEditorViewModel(profileId = profileId, isSubscription = isSubscription) {
            ConfigSettingsViewModel()
        }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDirty by viewModel.isDirty.collectAsStateWithLifecycle()

    var showBackAlert by remember { mutableStateOf(false) }
    var showDeleteAlert by remember { mutableStateOf(false) }

    BackHandler(enabled = isDirty) { showBackAlert = true }

    val resultKeyNumber = rememberSaveable {
        viewModel.editingId.takeIf { it >= 0L } ?: Random.nextLong()
    }
    val resultKey = "config-settings-result-$resultKeyNumber"
    ResultEffect<String>(resultKey = resultKey) { result ->
        viewModel.setConfigForResult(result)
    }

    val config =
        when (uiState.type) {
            ConfigBean.TYPE_CONFIG -> uiState.customConfig
            ConfigBean.TYPE_OUTBOUND -> uiState.customOutbound
            else -> error("impossible")
        }

    val windowInsets = WindowInsets.safeDrawing
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CapsuleTopBar(
                hazeState = null,
                navigationIcon = {
                    SimpleIconButton(
                        imageVector = vectorResource(Res.drawable.close),
                        contentDescription = stringResource(Res.string.close),
                    ) {
                        if (isDirty) {
                            showBackAlert = true
                        } else {
                            onResult(false)
                        }
                    }
                },
                title = { Text(stringResource(Res.string.custom_config)) },
                actions = {
                    if (!viewModel.isNew) {
                        CapsuleActionButton {
                            SimpleIconButton(
                                imageVector = vectorResource(Res.drawable.delete),
                                contentDescription = stringResource(Res.string.delete),
                                onClick = { showDeleteAlert = true },
                            )
                        }
                    }
                    CapsuleActionButton {
                        SimpleIconButton(
                            imageVector = vectorResource(Res.drawable.done),
                            contentDescription = stringResource(Res.string.apply),
                        ) {
                            viewModel.save()
                            onResult(true)
                        }
                    }
                },
                windowInsets =
                    windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
        },
    ) { innerPadding ->
        val listState = rememberLazyListState()
        ProvidePreferenceLocals {
            Row(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxHeight().padding(innerPadding),
                ) {
                    preferenceGroup {
                        item("name", PreferenceType.TEXT_FIELD) {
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
                        item("is_outbound_only", PreferenceType.SWITCH) {
                            SwitchPreference(
                                value = uiState.type == ConfigBean.TYPE_OUTBOUND,
                                onValueChange = {
                                    viewModel.setType(
                                        if (it) {
                                            ConfigBean.TYPE_OUTBOUND
                                        } else {
                                            ConfigBean.TYPE_CONFIG
                                        },
                                    )
                                },
                                title = { Text(stringResource(Res.string.is_outbound_only)) },
                                icon = {
                                    MaskedIcon(
                                        resource = Res.drawable.outbond,
                                        color = IconMaskColors.IconLightOrange,
                                        shape = IconMaskShapes.credential(),
                                    )
                                },
                            )
                        }
                        item("custom_config", PreferenceType.PREFERENCE) {
                            Preference(
                                title = { Text(stringResource(Res.string.custom_config)) },
                                icon = {
                                    MaskedIcon(
                                        resource = Res.drawable.layers,
                                        color = IconMaskColors.IconLightYellow,
                                    )
                                },
                                summary = {
                                    val text =
                                        if (config.isBlank()) {
                                            stringResource(Res.string.not_set)
                                        } else {
                                            val count = config.count { it == '\n' } + 1
                                            pluralStringResource(Res.plurals.lines, count, count)
                                        }
                                    Text(text)
                                },
                                onClick = {
                                    onOpenConfigEditor(
                                        NavRoutes.ConfigEditor(
                                            initialText = config,
                                            resultKey = resultKey,
                                            schema = when (uiState.type) {
                                                ConfigBean.TYPE_CONFIG -> ConfigSchema.CONFIG
                                                ConfigBean.TYPE_OUTBOUND -> ConfigSchema.OUTBOUND
                                                else -> error("impossible")
                                            },
                                        ),
                                    )
                                },
                            )
                        }
                    }
                    item("bottom_padding") {
                        Spacer(
                            modifier =
                                Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars),
                        )
                    }
                }

                BoxedVerticalScrollbar(
                    modifier = Modifier.fillMaxHeight(),
                    adapter = rememberScrollbarAdapter(scrollState = listState),
                    style = HusiScrollbarDefaults.style(),
                )
            }
        }
    }

    if (showBackAlert) {
        AlertDialog(
            onDismissRequest = { showBackAlert = false },
            confirmButton = {
                TextButton(stringResource(Res.string.ok)) {
                    viewModel.save()
                    onResult(true)
                }
            },
            dismissButton = { TextButton(stringResource(Res.string.no)) { onResult(false) } },
            icon = { Icon(vectorResource(Res.drawable.question_mark), null) },
            title = { Text(stringResource(Res.string.unsaved_changes_prompt)) },
        )
    }

    if (showDeleteAlert) {
        AlertDialog(
            onDismissRequest = { showDeleteAlert = false },
            confirmButton = {
                TextButton(stringResource(Res.string.ok)) {
                    viewModel.delete()
                    onResult(true)
                }
            },
            dismissButton = {
                TextButton(stringResource(Res.string.cancel)) { showDeleteAlert = false }
            },
            icon = { Icon(vectorResource(Res.drawable.warning), null) },
            title = { Text(stringResource(Res.string.delete_confirm_prompt)) },
        )
    }
}
