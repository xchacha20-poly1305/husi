package fr.husi.ui.profile

import androidx.compose.ui.text.AnnotatedString
import fr.husi.compose.DurationTextField
import fr.husi.compose.IconMaskColors
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.Text
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.isTlsSpoofWrongTTLEffective
import fr.husi.ktx.contentOrUnset
import fr.husi.platform.PlatformInfo
import fr.husi.resources.Res
import fr.husi.resources.computer_cancel
import fr.husi.resources.domino_mask
import fr.husi.resources.hourglass_top
import fr.husi.resources.texture
import fr.husi.resources.timelapse
import fr.husi.resources.tls_fragment
import fr.husi.resources.tls_fragment_fallback_delay
import fr.husi.resources.tls_spoof
import fr.husi.resources.tls_spoof_method
import fr.husi.resources.tls_spoof_ttl
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource

internal fun PreferenceGroupScope.tlsFragmentPreferences(
    state: TlsCamouflageState,
    editor: TlsCamouflageEditor,
    enabled: Boolean = true,
) {
    val fragmentEnabled = enabled && state.fragmentEnabled
    item("tls_fragment", PreferenceType.LIST) {
        ListPreference(
            value = state.fragment,
            values = tlsFragmentMethods,
            onValueChange = editor::setTlsFragment,
            title = { Text(stringResource(Res.string.tls_fragment)) },
            enabled = fragmentEnabled,
            icon = {
                MaskedIcon(Res.drawable.texture, color = IconMaskColors.IconLightBlue)
            },
            summary = { Text(tlsFragmentMethodLabel(state.fragment)) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(tlsFragmentMethodLabel(it)) },
        )
    }
    item("tls_fragment_fallback_delay", PreferenceType.TEXT_FIELD) {
        TextFieldPreference(
            value = state.fragmentFallbackDelay,
            onValueChange = editor::setTlsFragmentFallbackDelay,
            title = { Text(stringResource(Res.string.tls_fragment_fallback_delay)) },
            enabled = fragmentEnabled && state.fragment == SingBoxConstants.TLS_FRAGMENT_SEGMENT,
            textToValue = { it },
            icon = {
                MaskedIcon(Res.drawable.timelapse, color = IconMaskColors.IconLightOrange)
            },
            summary = { Text(contentOrUnset(state.fragmentFallbackDelay)) },
            valueToText = { it },
            textField = { textState, onOk ->
                DurationTextField(textState, onOk)
            },
        )
    }
}

internal fun PreferenceGroupScope.tlsSpoofPreferences(
    state: TlsCamouflageState,
    editor: TlsCamouflageEditor,
    enabled: Boolean = true,
) {
    val spoofEnabled = enabled && state.spoofEnabled
    item("tls_spoof", PreferenceType.TEXT_FIELD) {
        TextFieldPreference(
            value = state.spoof,
            onValueChange = editor::setTlsSpoof,
            title = { Text(stringResource(Res.string.tls_spoof)) },
            enabled = spoofEnabled,
            textToValue = { it },
            icon = {
                MaskedIcon(Res.drawable.domino_mask, color = IconMaskColors.IconWarmGray)
            },
            summary = { Text(contentOrUnset(state.spoof)) },
            valueToText = { it },
        )
    }
    if (!PlatformInfo.isAndroid) {
        item("tls_spoof_method", PreferenceType.LIST) {
            val methods = if (
                PlatformInfo.isLinux &&
                state.fragment.isNotBlank() &&
                state.spoofMethod != SingBoxConstants.TLS_SPOOF_WRONG_TTL
            ) {
                tlsSpoofMethod - SingBoxConstants.TLS_SPOOF_WRONG_TTL
            } else {
                tlsSpoofMethod
            }
            ListPreference(
                value = state.spoofMethod,
                values = methods,
                onValueChange = editor::setTlsSpoofMethod,
                title = { Text(stringResource(Res.string.tls_spoof_method)) },
                enabled = spoofEnabled && state.spoof.isNotBlank(),
                icon = {
                    MaskedIcon(Res.drawable.computer_cancel, color = IconMaskColors.IconLightYellow)
                },
                summary = { Text(contentOrUnset(state.spoofMethod)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
            )
        }
    }
    if (isTlsSpoofWrongTTLEffective(state.spoofMethod)) {
        item("tls_spoof_ttl", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = state.spoofTTL,
                onValueChange = editor::setTlsSpoofTTL,
                title = { Text(stringResource(Res.string.tls_spoof_ttl)) },
                enabled = spoofEnabled && state.spoof.isNotBlank(),
                textToValue = { it.toIntOrNull()?.coerceIn(0, 255) ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.hourglass_top, color = IconMaskColors.IconCyan)
                },
                summary = { Text(contentOrUnset(state.spoofTTL)) },
                valueToText = { it.toString() },
                textField = { textState, onOk ->
                    UIntegerTextField(textState, onOk)
                },
            )
        }
    }
}
