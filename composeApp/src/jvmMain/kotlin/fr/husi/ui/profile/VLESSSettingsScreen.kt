package fr.husi.ui.profile

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import fr.husi.compose.ListPreference
import fr.husi.compose.MultilineTextField
import fr.husi.compose.IconMaskColors
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PreferenceType
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.ktx.contentOrUnset
import fr.husi.ktx.intListN
import fr.husi.resources.Res
import fr.husi.resources.encrypted
import fr.husi.resources.encryption
import fr.husi.resources.not_set
import fr.husi.resources.outbox
import fr.husi.resources.packet_encoding
import fr.husi.resources.person
import fr.husi.resources.profile_config
import fr.husi.resources.stream
import fr.husi.resources.uuid
import fr.husi.resources.xtls_flow
import fr.husi.ui.NavRoutes
import fr.husi.ui.StringOrRes
import fr.husi.ui.stringOrRes
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource

@Composable
fun VLESSSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: VLESSSettingsViewModel = profileEditorViewModel(
        profileId = profileId,
        isSubscription = isSubscription,
    ) {
        VLESSSettingsViewModel()
    }

    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, scrollTo ->
        vlessSettings(uiState as VLESSUiState, viewModel, scrollTo)
    }
}

private fun LazyListScope.vlessSettings(
    uiState: VLESSUiState,
    viewModel: VLESSSettingsViewModel,
    scrollTo: (String) -> Unit,
) {
    headSettings(uiState, viewModel)
    preferenceGroup {
        item("uuid", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.uuid,
                onValueChange = { viewModel.setUUID(it) },
                title = { Text(stringResource(Res.string.uuid)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.person, color = IconMaskColors.IconCyan)
                },
                summary = { Text(contentOrUnset(uiState.uuid)) },
                valueToText = { it },
            )
        }
        item("flow", PreferenceType.LIST) {
            ListPreference(
                value = uiState.flow,
                onValueChange = { viewModel.setFlow(it) },
                values = listOf("", "xtls-rprx-vision"),
                title = { Text(stringResource(Res.string.xtls_flow)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.stream,
                        color = IconMaskColors.IconLightBlue,
                    )
                },
                summary = { Text(contentOrUnset(uiState.flow)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
            )
        }
        item("encryption", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.encryption,
                onValueChange = { viewModel.setEncryption(it) },
                title = { Text(stringResource(Res.string.encryption)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.encrypted,
                        color = IconMaskColors.IconCoral,
                    )
                },
                summary = { Text(contentOrUnset(uiState.encryption)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        fun packetEncodingName(packetEncoding: Int): StringOrRes = when (packetEncoding) {
            0 -> StringOrRes.Res(Res.string.not_set)
            1 -> StringOrRes.Direct("packetaddr")
            2 -> StringOrRes.Direct("XUDP")
            else -> error("impossible")
        }
        item("packet_encoding", PreferenceType.LIST) {
            ListPreference(
                value = uiState.packetEncoding,
                onValueChange = { viewModel.setPacketEncoding(it) },
                values = intListN(3),
                title = { Text(stringResource(Res.string.packet_encoding)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.outbox,
                        color = IconMaskColors.IconLavender,
                    )
                },
                summary = { Text(stringOrRes(packetEncodingName(uiState.packetEncoding))) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(stringOrRes(packetEncodingName(it))) },
            )
        }
    }

    transportSettings(uiState, viewModel)
    muxSettings(uiState, viewModel)
    tlsSettings(uiState, viewModel, scrollTo)
}
