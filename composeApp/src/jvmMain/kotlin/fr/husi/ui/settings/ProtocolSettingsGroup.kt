package fr.husi.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.ui.text.AnnotatedString
import fr.husi.ProtocolProvider
import fr.husi.compose.IconMaskColors
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.material3.Text
import fr.husi.database.DataStore
import fr.husi.database.preference.setBlocking
import fr.husi.resources.Res
import fr.husi.resources.download
import fr.husi.resources.file_upload
import fr.husi.resources.flight_takeoff
import fr.husi.resources.hysteria2_provider
import fr.husi.resources.hysteria_download_mbps
import fr.husi.resources.hysteria_upload_mbps
import fr.husi.resources.juicity_provider
import fr.husi.resources.mieru_provider
import fr.husi.resources.plugin
import fr.husi.resources.provider_naive
import fr.husi.resources.shadowquic_provider
import fr.husi.ui.StringOrRes
import fr.husi.ui.stringOrRes
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource

internal fun PreferenceGroupScope.protocolSettingsGroup(
    needReload: () -> Unit,
) {
    fun pluginProviderText(index: Int): StringOrRes = when (index) {
        ProtocolProvider.CORE -> StringOrRes.Direct("sing-box")
        ProtocolProvider.PLUGIN -> StringOrRes.Res(Res.string.plugin)
        else -> StringOrRes.Direct("sing-box")
    }

    item(DataStore.uploadSpeed.key, PreferenceType.TEXT_FIELD) {
        val uploadSpeedValue by DataStore.uploadSpeed.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = uploadSpeedValue,
            onValueChange = {
                DataStore.uploadSpeed.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.hysteria_upload_mbps)) },
            textToValue = { it.toIntOrNull() ?: 0 },
            icon = {
                MaskedIcon(
                    Res.drawable.file_upload,
                    color = IconMaskColors.IconLightBlue,
                )
            },
            summary = { Text(uploadSpeedValue.toString()) },
            valueToText = { it.toString() },
        ) { state, onOk ->
            UIntegerTextField(state, onOk)
        }
    }

    item(DataStore.downloadSpeed.key, PreferenceType.TEXT_FIELD) {
        val downloadSpeedValue by DataStore.downloadSpeed.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = downloadSpeedValue,
            onValueChange = {
                DataStore.downloadSpeed.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.hysteria_download_mbps)) },
            textToValue = { it.toIntOrNull() ?: 0 },
            icon = {
                MaskedIcon(Res.drawable.download, color = IconMaskColors.IconLightBlue)
            },
            summary = { Text(downloadSpeedValue.toString()) },
            valueToText = { it.toString() },
        ) { state, onOk ->
            UIntegerTextField(state, onOk)
        }
    }

    item(DataStore.providerHysteria2.key, PreferenceType.LIST) {
        val hysteria2ProviderValue by DataStore.providerHysteria2.collectAsStateWithLifecycle()
        ListPreference(
            value = hysteria2ProviderValue,
            onValueChange = {
                DataStore.providerHysteria2.setBlocking(it)
                needReload()
            },
            values = listOf(ProtocolProvider.CORE, ProtocolProvider.PLUGIN),
            title = { Text(stringResource(Res.string.hysteria2_provider)) },
            icon = {
                MaskedIcon(
                    Res.drawable.flight_takeoff,
                    color = IconMaskColors.IconLightYellow,
                )
            },
            summary = { Text(stringOrRes(pluginProviderText(hysteria2ProviderValue))) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(stringOrRes(pluginProviderText(it))) },
        )
    }

    item(DataStore.providerJuicity.key, PreferenceType.LIST) {
        val juicityProviderValue by DataStore.providerJuicity.collectAsStateWithLifecycle()
        ListPreference(
            value = juicityProviderValue,
            onValueChange = {
                DataStore.providerJuicity.setBlocking(it)
                needReload()
            },
            values = listOf(ProtocolProvider.CORE, ProtocolProvider.PLUGIN),
            title = { Text(stringResource(Res.string.juicity_provider)) },
            icon = {
                MaskedIcon(
                    Res.drawable.flight_takeoff,
                    color = IconMaskColors.IconLightYellow,
                )
            },
            summary = { Text(stringOrRes(pluginProviderText(juicityProviderValue))) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(stringOrRes(pluginProviderText(it))) },
        )
    }

    item(DataStore.providerMieru.key, PreferenceType.LIST) {
        val mieruProviderValue by DataStore.providerMieru.collectAsStateWithLifecycle()
        ListPreference(
            value = mieruProviderValue,
            onValueChange = {
                DataStore.providerMieru.setBlocking(it)
                needReload()
            },
            values = listOf(ProtocolProvider.CORE, ProtocolProvider.PLUGIN),
            title = { Text(stringResource(Res.string.mieru_provider)) },
            icon = {
                MaskedIcon(
                    Res.drawable.flight_takeoff,
                    color = IconMaskColors.IconLightYellow,
                )
            },
            summary = { Text(stringOrRes(pluginProviderText(mieruProviderValue))) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(stringOrRes(pluginProviderText(it))) },
        )
    }

    item(DataStore.providerNaive.key, PreferenceType.LIST) {
        val naiveProviderValue by DataStore.providerNaive.collectAsStateWithLifecycle()
        ListPreference(
            value = naiveProviderValue,
            onValueChange = {
                DataStore.providerNaive.setBlocking(it)
                needReload()
            },
            values = listOf(ProtocolProvider.CORE, ProtocolProvider.PLUGIN),
            title = { Text(stringResource(Res.string.provider_naive)) },
            icon = {
                MaskedIcon(
                    Res.drawable.flight_takeoff,
                    color = IconMaskColors.IconLightYellow,
                )
            },
            summary = { Text(stringOrRes(pluginProviderText(naiveProviderValue))) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(stringOrRes(pluginProviderText(it))) },
        )
    }

    item(DataStore.providerShadowQUIC.key, PreferenceType.LIST) {
        val shadowQUICProviderValue by DataStore.providerShadowQUIC.collectAsStateWithLifecycle()
        ListPreference(
            value = shadowQUICProviderValue,
            onValueChange = {
                DataStore.providerShadowQUIC.setBlocking(it)
                needReload()
            },
            values = listOf(ProtocolProvider.CORE, ProtocolProvider.PLUGIN),
            title = { Text(stringResource(Res.string.shadowquic_provider)) },
            icon = {
                MaskedIcon(
                    Res.drawable.flight_takeoff,
                    color = IconMaskColors.IconLightYellow,
                )
            },
            summary = { Text(stringOrRes(pluginProviderText(shadowQUICProviderValue))) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(stringOrRes(pluginProviderText(it))) },
        )
    }
}
