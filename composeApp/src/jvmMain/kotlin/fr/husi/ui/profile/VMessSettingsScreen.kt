package fr.husi.ui.profile

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import fr.husi.compose.ListPreference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceType
import fr.husi.compose.IconMaskColors
import fr.husi.compose.MaskedIcon
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.ktx.contentOrUnset
import fr.husi.ktx.intListN
import fr.husi.resources.Res
import fr.husi.resources.alter_id
import fr.husi.resources.alternate_email
import fr.husi.resources.authenticated_length
import fr.husi.resources.encryption
import fr.husi.resources.enhanced_encryption
import fr.husi.resources.experimental_authenticated_length
import fr.husi.resources.experimental_settings
import fr.husi.resources.not_set
import fr.husi.resources.outbox
import fr.husi.resources.packet_encoding
import fr.husi.resources.person
import fr.husi.resources.profile_config
import fr.husi.resources.security
import fr.husi.resources.uuid
import fr.husi.ui.NavRoutes
import fr.husi.ui.StringOrRes
import fr.husi.ui.stringOrRes
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource

@Composable
fun VMessSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel: VMessSettingsViewModel = profileEditorViewModel(
        profileId = profileId,
        isSubscription = isSubscription,
    ) {
        VMessSettingsViewModel()
    }

    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, scrollTo ->
        vmessSettings(uiState as VMessUiState, viewModel, scrollTo)
    }
}

private fun LazyListScope.vmessSettings(
    uiState: VMessUiState,
    viewModel: VMessSettingsViewModel,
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
        item("alter_id", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.alterID,
                onValueChange = { viewModel.setAlterID(it) },
                title = { Text(stringResource(Res.string.alter_id)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(
                        Res.drawable.alternate_email,
                        color = IconMaskColors.IconLightBlue,
                    )
                },
                summary = { Text(contentOrUnset(uiState.alterID)) },
                valueToText = { it.toString() },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("encryption", PreferenceType.LIST) {
            ListPreference(
                value = uiState.encryption,
                onValueChange = { viewModel.setEncryption(it) },
                values = listOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero"),
                title = { Text(stringResource(Res.string.encryption)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.enhanced_encryption,
                        color = IconMaskColors.IconLightOrange,
                    )
                },
                summary = { Text(contentOrUnset(uiState.encryption)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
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

    item("category_experimental", PreferenceType.CATEGORY) {
        PreferenceCategory(
            text = { Text(stringResource(Res.string.experimental_settings)) },
        )
    }
    preferenceGroup {
        item("authenticated_length", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.authenticatedLength,
                onValueChange = { viewModel.setAuthenticatedLength(it) },
                title = { Text(stringResource(Res.string.authenticated_length)) },
                icon = {
                    MaskedIcon(Res.drawable.security, color = IconMaskColors.IconCoral)
                },
                summary = { Text(stringResource(Res.string.experimental_authenticated_length)) },
            )
        }
    }
}
