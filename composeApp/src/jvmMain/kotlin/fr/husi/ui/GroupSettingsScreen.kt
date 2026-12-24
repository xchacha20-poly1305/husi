package fr.husi.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import fr.husi.GroupOrder
import fr.husi.GroupType
import fr.husi.SubscriptionType
import fr.husi.compose.AgeIdentitiesTextField
import fr.husi.compose.BackHandler
import fr.husi.compose.BoxedVerticalScrollbar
import fr.husi.compose.CapsuleTopBar
import fr.husi.compose.IconMaskColors
import fr.husi.compose.LinkOrContentTextField
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceType
import fr.husi.compose.ProvidePreferenceLocals
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextButton
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.fadingEdge
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.compose.theme.HusiScrollbarDefaults
import fr.husi.compose.withNavigation
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.contentOrUnset
import fr.husi.ktx.intListN
import fr.husi.net.isValidAgeIdentityInput
import fr.husi.resources.Res
import fr.husi.resources.age_identity
import fr.husi.resources.apply
import fr.husi.resources.auto_update
import fr.husi.resources.auto_update_delay
import fr.husi.resources.auto_update_off
import fr.husi.resources.auto_update_on
import fr.husi.resources.close
import fr.husi.resources.content_copy
import fr.husi.resources.deduplication
import fr.husi.resources.deduplication_sum
import fr.husi.resources.delete
import fr.husi.resources.delete_group_prompt
import fr.husi.resources.delete_sweep
import fr.husi.resources.dns
import fr.husi.resources.done
import fr.husi.resources.emoji_symbols
import fr.husi.resources.filter_regex
import fr.husi.resources.flip_camera_android
import fr.husi.resources.force_resolve
import fr.husi.resources.force_resolve_sum
import fr.husi.resources.grid_3x3
import fr.husi.resources.group_basic
import fr.husi.resources.group_name
import fr.husi.resources.group_order
import fr.husi.resources.group_order_by_delay
import fr.husi.resources.group_order_by_name
import fr.husi.resources.group_order_origin
import fr.husi.resources.group_settings
import fr.husi.resources.group_subscription_link
import fr.husi.resources.group_type
import fr.husi.resources.layers
import fr.husi.resources.link
import fr.husi.resources.low_priority
import fr.husi.resources.nfc
import fr.husi.resources.no
import fr.husi.resources.no_thanks
import fr.husi.resources.ok
import fr.husi.resources.ooc_subscription_token
import fr.husi.resources.oocv1
import fr.husi.resources.outbound_dns
import fr.husi.resources.outbound_dns_sum
import fr.husi.resources.question_mark
import fr.husi.resources.raw
import fr.husi.resources.security
import fr.husi.resources.sip008
import fr.husi.resources.subscription
import fr.husi.resources.subscription_settings
import fr.husi.resources.subscription_type
import fr.husi.resources.unsaved_changes_prompt
import fr.husi.resources.update_settings
import fr.husi.resources.update_when_connected_only
import fr.husi.resources.update_when_connected_only_sum
import fr.husi.resources.user_agent
import fr.husi.resources.vpn_key
import io.github.oikvpqya.compose.fastscroller.rememberScrollbarAdapter
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun GroupSettingsScreen(
    groupId: Long,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GroupSettingsViewModel = viewModel { GroupSettingsViewModel(groupId) },
) {
    val isDirty by viewModel.isDirty.collectAsStateWithLifecycle()
    var showBackAlert by remember { mutableStateOf(false) }
    BackHandler(enabled = isDirty) {
        showBackAlert = true
    }
    var showDeleteAlert by remember { mutableStateOf(false) }

    val windowInsets = WindowInsets.safeDrawing
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val hazeState = rememberHazeState()
    val uiState by viewModel.uiState.collectAsState()

    fun saveAndExit() {
        viewModel.save()
        onBackPress()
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
                        imageVector = vectorResource(Res.drawable.close),
                        contentDescription = stringResource(Res.string.close),
                    ) {
                        onBackPress()
                    }
                },
                title = { Text(stringResource(Res.string.group_settings)) },
                actions = {
                    CapsuleActionButton {
                        SimpleIconButton(
                            imageVector = vectorResource(Res.drawable.delete),
                            contentDescription = stringResource(Res.string.delete),
                        ) {
                            if (viewModel.isNew) {
                                onBackPress()
                            } else {
                                showDeleteAlert = true
                            }
                        }
                    }
                    CapsuleActionButton {
                        SimpleIconButton(
                            imageVector = vectorResource(Res.drawable.done),
                            contentDescription = stringResource(Res.string.apply),
                        ) {
                            saveAndExit()
                        }
                    }
                },
                windowInsets = windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        val listState = rememberLazyListState()
        ProvidePreferenceLocals {
            val contentPadding = innerPadding.withNavigation()
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(hazeState),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .fadingEdge(
                            scrollableState = listState,
                            fadeStart = true,
                            fadeEnd = true,
                        ),
                    contentPadding = contentPadding,
                ) {
                    groupSettings(
                        uiState = uiState,
                        viewModel = viewModel,
                    )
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
    if (showDeleteAlert) {
        AlertDialog(
            onDismissRequest = { showDeleteAlert = false },
            confirmButton = {
                TextButton(stringResource(Res.string.ok)) {
                    viewModel.delete()
                    onBackPress()
                    showDeleteAlert = false
                }
            },
            dismissButton = {
                TextButton(stringResource(Res.string.no_thanks)) {
                    showDeleteAlert = false
                }
            },
            icon = { Icon(vectorResource(Res.drawable.question_mark), null) },
            title = { Text(stringResource(Res.string.delete_group_prompt)) },
        )
    }
}

private fun LazyListScope.groupSettings(
    uiState: GroupSettingsUiState,
    viewModel: GroupSettingsViewModel,
) {
    fun groupType(type: Int) = when (type) {
        GroupType.BASIC -> Res.string.group_basic
        GroupType.SUBSCRIPTION -> Res.string.subscription
        else -> error("impossible")
    }

    fun groupOrder(order: Int) = when (order) {
        GroupOrder.ORIGIN -> Res.string.group_order_origin
        GroupOrder.BY_NAME -> Res.string.group_order_by_name
        GroupOrder.BY_DELAY -> Res.string.group_order_by_delay
        else -> error("impossible")
    }

    item("category_basic", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.group_settings)) })
    }
    preferenceGroup {
        item("name", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.name,
                onValueChange = { viewModel.setName(it) },
                title = { Text(stringResource(Res.string.group_name)) },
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
        item("type", PreferenceType.LIST) {
            ListPreference(
                value = uiState.type,
                onValueChange = { viewModel.setType(it) },
                values = intListN(2),
                title = { Text(stringResource(Res.string.group_type)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.layers,
                        color = IconMaskColors.IconLavender,
                    )
                },
                summary = { Text(stringResource(groupType(uiState.type))) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(stringResource(groupType(it))) },
            )
        }
        item("order", PreferenceType.LIST) {
            ListPreference(
                value = uiState.order,
                onValueChange = { viewModel.setOrder(it) },
                values = intListN(3),
                title = { Text(stringResource(Res.string.group_order)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.low_priority,
                        color = IconMaskColors.IconLightOrange,
                    )
                },
                summary = { Text(stringResource(groupOrder(uiState.order))) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(stringResource(groupOrder(it))) },
            )
        }
        item("outbound_dns", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.outboundDns,
                onValueChange = { viewModel.setOutboundDns(it) },
                title = { Text(stringResource(Res.string.outbound_dns)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.dns,
                        color = IconMaskColors.IconLightGreen,
                    )
                },
                summary = {
                    Text(
                        uiState.outboundDns.blankAsNull()
                            ?: stringResource(Res.string.outbound_dns_sum),
                    )
                },
                valueToText = { it },
            )
        }
    }

    if (uiState.type == GroupType.SUBSCRIPTION) {
        item("category_subscription", PreferenceType.CATEGORY) {
            PreferenceCategory(text = { Text(stringResource(Res.string.subscription_settings)) })
        }
        fun subType(type: Int) = when (type) {
            SubscriptionType.RAW -> Res.string.raw
            SubscriptionType.OOCv1 -> Res.string.oocv1
            SubscriptionType.SIP008 -> Res.string.sip008
            else -> error("impossible")
        }
        preferenceGroup {
            item("subscription_type", PreferenceType.LIST) {
                ListPreference(
                    value = uiState.subscriptionType,
                    onValueChange = { viewModel.setSubscriptionType(it) },
                    values = intListN(3),
                    title = { Text(stringResource(Res.string.subscription_type)) },
                    icon = {
                        MaskedIcon(
                            Res.drawable.nfc,
                            color = IconMaskColors.IconLightYellow,
                        )
                    },
                    summary = { Text(stringResource(subType(uiState.subscriptionType))) },
                    type = ListPreferenceType.DROPDOWN_MENU,
                    valueToText = { AnnotatedString(stringResource(subType(it))) },
                )
            }
            item("subscription_link", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.subscriptionLink,
                    onValueChange = { viewModel.setSubscriptionLink(it) },
                    title = { Text(stringResource(Res.string.group_subscription_link)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            Res.drawable.link,
                            color = IconMaskColors.IconLightBlue,
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.subscriptionLink)) },
                    valueToText = { it },
                    textField = { state, onOk ->
                        LinkOrContentTextField(state, onOk)
                    },
                )
            }
            item("subscription_filter_not_regex", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.subscriptionFilterNotRegex,
                    onValueChange = { viewModel.setSubscriptionFilterNotRegex(it) },
                    title = { Text(stringResource(Res.string.filter_regex)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            Res.drawable.delete_sweep,
                            color = IconMaskColors.IconLightGreen,
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.subscriptionFilterNotRegex)) },
                    valueToText = { it },
                )
            }
            item("subscription_force_resolve", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = uiState.subscriptionForceResolve,
                    onValueChange = { viewModel.setSubscriptionForceResolve(it) },
                    title = { Text(stringResource(Res.string.force_resolve)) },
                    icon = {
                        MaskedIcon(
                            Res.drawable.dns,
                            color = IconMaskColors.IconLightBlue,
                        )
                    },
                    summary = { Text(stringResource(Res.string.force_resolve_sum)) },
                )
            }
            item("subscription_deduplication", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = uiState.subscriptionDeduplication,
                    onValueChange = { viewModel.setSubscriptionDeduplication(it) },
                    title = { Text(stringResource(Res.string.deduplication)) },
                    icon = {
                        MaskedIcon(
                            Res.drawable.content_copy,
                            color = IconMaskColors.IconLightOrange,
                        )
                    },
                    summary = { Text(stringResource(Res.string.deduplication_sum)) },
                )
            }
        }
        val supportsAge = uiState.subscriptionType == SubscriptionType.RAW
        if (supportsAge) {
            preferenceGroup {
                item("subscription_age_identity", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.subscriptionAgeIdentity,
                        onValueChange = { viewModel.setSubscriptionAgeIdentity(it) },
                        title = { Text(stringResource(Res.string.age_identity)) },
                        textToValue = { text ->
                            text.takeIf(::isValidAgeIdentityInput)?.ifBlank { "" }
                        },
                        icon = {
                            MaskedIcon(
                                Res.drawable.security,
                                color = IconMaskColors.IconCoral,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.subscriptionAgeIdentity)) },
                        textField = { state, onOk ->
                            AgeIdentitiesTextField(state = state, onOk = onOk, maxLines = 8)
                        },
                    )
                }
            }
        }
        val isOOCv1 = uiState.subscriptionType == SubscriptionType.OOCv1
        if (isOOCv1) {
            preferenceGroup {
                item("subscription_token", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = uiState.subscriptionToken,
                        onValueChange = { viewModel.setSubscriptionToken(it) },
                        title = { Text(stringResource(Res.string.ooc_subscription_token)) },
                        textToValue = { it },
                        icon = {
                            MaskedIcon(
                                Res.drawable.vpn_key,
                                color = IconMaskColors.IconLavender,
                            )
                        },
                        summary = { Text(contentOrUnset(uiState.subscriptionToken)) },
                        valueToText = { it },
                    )
                }
            }
        }
        item("category_update", PreferenceType.CATEGORY) {
            PreferenceCategory(text = { Text(stringResource(Res.string.update_settings)) })
        }
        preferenceGroup {
            item("subscription_update_when_connected_only", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = uiState.subscriptionUpdateWhenConnectedOnly,
                    onValueChange = { viewModel.setSubscriptionUpdateWhenConnectedOnly(it) },
                    title = { Text(stringResource(Res.string.update_when_connected_only)) },
                    icon = {
                        MaskedIcon(
                            Res.drawable.security,
                            color = IconMaskColors.IconLightYellow,
                        )
                    },
                    summary = { Text(stringResource(Res.string.update_when_connected_only_sum)) },
                )
            }
            item("subscription_user_agent", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.subscriptionUserAgent,
                    onValueChange = { viewModel.setSubscriptionUserAgent(it) },
                    title = { Text(stringResource(Res.string.user_agent)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            Res.drawable.grid_3x3,
                            color = IconMaskColors.IconCyan,
                        )
                    },
                    summary = {
                        val defaultUserAgent by viewModel.defaultUserAgent.collectAsStateWithLifecycle()
                        val text = uiState.subscriptionUserAgent.blankAsNull() ?: defaultUserAgent
                        Text(text)
                    },
                    valueToText = { it },
                )
            }
            item("subscription_auto_update", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = uiState.subscriptionAutoUpdate,
                    onValueChange = { viewModel.setSubscriptionAutoUpdate(it) },
                    title = { Text(stringResource(Res.string.auto_update)) },
                    icon = {
                        MaskedIcon(
                            Res.drawable.flip_camera_android,
                            color = IconMaskColors.IconLavender,
                        )
                    },
                )
            }
            item("subscription_update_delay", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.subscriptionUpdateDelay,
                    onValueChange = { viewModel.setSubscriptionUpdateDelay(it) },
                    title = { Text(stringResource(Res.string.auto_update_delay)) },
                    textToValue = { it.toIntOrNull() ?: 1440 },
                    enabled = uiState.subscriptionAutoUpdate,
                    icon = {
                        MaskedIcon(
                            Res.drawable.grid_3x3,
                            color = IconMaskColors.IconLightOrange,
                        )
                    },
                    summary = {
                        Text(
                            if (uiState.subscriptionUpdateDelay > 0) {
                                stringResource(Res.string.auto_update_on, uiState.subscriptionUpdateDelay)
                            } else {
                                stringResource(Res.string.auto_update_off)
                            },
                        )
                    },
                    textField = { state, onOk ->
                        UIntegerTextField(state, onOk)
                    },
                )
            }
        }
    }
}
