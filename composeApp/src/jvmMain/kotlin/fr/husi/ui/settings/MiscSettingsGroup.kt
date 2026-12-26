package fr.husi.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import fr.husi.CertProvider
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.LinkOrContentTextField
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.SliderPreference
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.material3.Text
import fr.husi.database.DataStore
import fr.husi.database.preference.setBlocking
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.advanced_features
import fr.husi.resources.advanced_features_summary
import fr.husi.resources.apps
import fr.husi.resources.auto_detect_ip
import fr.husi.resources.auto_detect_ip_summary
import fr.husi.resources.cast_connected
import fr.husi.resources.cert_chrome
import fr.husi.resources.certificate_authority
import fr.husi.resources.connection_test_ignore_handshake_time
import fr.husi.resources.connection_test_unified_delay
import fr.husi.resources.connection_test_url
import fr.husi.resources.developer_mode
import fr.husi.resources.fast_forward
import fr.husi.resources.follow_system
import fr.husi.resources.ip_test_servers
import fr.husi.resources.ip_test_servers_description
import fr.husi.resources.ip_test_servers_summary
import fr.husi.resources.mozilla
import fr.husi.resources.push_pin
import fr.husi.resources.question_mark
import fr.husi.resources.system_and_user
import fr.husi.resources.test_concurrency
import fr.husi.resources.test_timeout
import fr.husi.resources.timer
import fr.husi.ui.disableProcessTextPreference
import fr.husi.ui.enableTaskerPreference
import fr.husi.ui.hideLauncherIconPreference
import fr.husi.ui.httpEngineSystemCertPreference
import fr.husi.ui.platformMiscOptions
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal fun PreferenceGroupScope.miscSettingsGroup(
    needReload: () -> Unit,
    needRestart: () -> Unit,
) {
    item(DataStore.connectionTestURL.key, PreferenceType.TEXT_FIELD) {
        val connectionTestUrlValue by DataStore.connectionTestURL.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = connectionTestUrlValue,
            onValueChange = { DataStore.connectionTestURL.setBlocking(it) },
            title = { Text(stringResource(Res.string.connection_test_url)) },
            textToValue = { it },
            icon = {
                MaskedIcon(
                    Res.drawable.cast_connected,
                    color = IconMaskColors.IconCyan,
                )
            },
            summary = { Text(contentOrUnset(connectionTestUrlValue)) },
            valueToText = { it },
        ) { state, onOk ->
            LinkOrContentTextField(state, onOk)
        }
    }

    item(DataStore.ipTestServers.key, PreferenceType.TEXT_FIELD) {
        val ipTestServers by DataStore.ipTestServers.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = ipTestServers,
            onValueChange = { DataStore.ipTestServers.setBlocking(it) },
            title = { Text(stringResource(Res.string.ip_test_servers)) },
            textToValue = { it },
            valueToText = { it },
            icon = { MaskedIcon(Res.drawable.cast_connected, color = IconMaskColors.IconCyan) },
            summary = { Text(stringResource(Res.string.ip_test_servers_summary)) },
        ) { state, onOk ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = stringResource(Res.string.ip_test_servers_description),
                    style = MaterialTheme.typography.bodySmall,
                )
                MultilineTextField(state, onOk)
            }
        }
    }

    item(DataStore.autoDetectIP.key, PreferenceType.SWITCH) {
        val autoDetectIP by DataStore.autoDetectIP.collectAsStateWithLifecycle()
        SwitchPreference(
            value = autoDetectIP,
            onValueChange = { DataStore.autoDetectIP.setBlocking(it) },
            title = { Text(stringResource(Res.string.auto_detect_ip)) },
            summary = { Text(stringResource(Res.string.auto_detect_ip_summary)) },
            icon = {
                MaskedIcon(
                    resource = Res.drawable.cast_connected,
                    color = IconMaskColors.IconCoral,
                    shape = IconMaskShapes.risk(),
                )
            },
        )
    }

    item(DataStore.connectionTestConcurrent.key, PreferenceType.SLIDER) {
        val connectionTestConcurrentValue by DataStore.connectionTestConcurrent.collectAsStateWithLifecycle()
        val sliderState = rememberSliderState(
            value = connectionTestConcurrentValue.toFloat(),
            steps = 32,
            1f..32f,
        )
        SliderPreference(
            value = connectionTestConcurrentValue.toFloat(),
            onValueChange = { DataStore.connectionTestConcurrent.setBlocking(it.toInt()) },
            title = { Text(stringResource(Res.string.test_concurrency)) },
            icon = {
                MaskedIcon(
                    Res.drawable.fast_forward,
                    color = IconMaskColors.IconLightGreen,
                )
            },
            valueText = { Text(sliderState.value.toInt().toString()) },
            sliderState = sliderState,
        )
    }

    item(DataStore.connectionTestTimeout.key, PreferenceType.SLIDER) {
        val connectionTestTimeoutValue by DataStore.connectionTestTimeout.collectAsStateWithLifecycle()
        val sliderState = rememberSliderState(
            value = connectionTestTimeoutValue.toFloat(),
            steps = 20,
            1024f..8192f,
        )
        SliderPreference(
            value = connectionTestTimeoutValue.toFloat(),
            onValueChange = { DataStore.connectionTestTimeout.setBlocking(it.toInt()) },
            title = { Text(stringResource(Res.string.test_timeout)) },
            icon = {
                MaskedIcon(Res.drawable.apps, color = IconMaskColors.IconWarmGray)
            },
            valueText = { Text(sliderState.value.toInt().toString()) },
            sliderState = sliderState,
        )
    }

    item(DataStore.connectionTestUnifiedDelay.key, PreferenceType.SWITCH) {
        val connectionTestUnifiedDelay by DataStore.connectionTestUnifiedDelay.collectAsStateWithLifecycle()
        SwitchPreference(
            value = connectionTestUnifiedDelay,
            onValueChange = {
                DataStore.connectionTestUnifiedDelay.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.connection_test_unified_delay)) },
            icon = {
                MaskedIcon(Res.drawable.timer, IconMaskColors.IconLightGreen)
            },
        )
    }

    item(DataStore.connectionTestIgnoreHandshakeTime.key, PreferenceType.SWITCH) {
        val connectionTestIgnoreHandshakeTime by DataStore.connectionTestIgnoreHandshakeTime.collectAsStateWithLifecycle()
        SwitchPreference(
            value = connectionTestIgnoreHandshakeTime,
            onValueChange = {
                DataStore.connectionTestIgnoreHandshakeTime.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.connection_test_ignore_handshake_time)) },
            icon = {
                MaskedIcon(Res.drawable.question_mark, IconMaskColors.IconLightGreen)
            },
        )
    }

    platformMiscOptions(needReload)

    item(DataStore.certProvider.key, PreferenceType.LIST) {
        val certProviderValue by DataStore.certProvider.collectAsStateWithLifecycle()

        fun certProviderTextRes(index: Int): StringResource = when (index) {
            CertProvider.SYSTEM -> Res.string.follow_system
            CertProvider.MOZILLA -> Res.string.mozilla
            CertProvider.SYSTEM_AND_USER -> Res.string.system_and_user
            CertProvider.CHROME -> Res.string.cert_chrome
            else -> Res.string.mozilla
        }
        ListPreference(
            value = certProviderValue,
            onValueChange = {
                DataStore.certProvider.setBlocking(it)
                needRestart()
            },
            values = listOf(
                CertProvider.SYSTEM,
                CertProvider.MOZILLA,
                CertProvider.SYSTEM_AND_USER,
                CertProvider.CHROME,
            ),
            title = { Text(stringResource(Res.string.certificate_authority)) },
            icon = {
                MaskedIcon(
                    Res.drawable.push_pin,
                    color = IconMaskColors.IconCoral,
                    shape = IconMaskShapes.credential(),
                )
            },
            summary = { Text(stringResource(certProviderTextRes(certProviderValue))) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(stringResource(certProviderTextRes(it))) },
        )
    }

    httpEngineSystemCertPreference()

    disableProcessTextPreference()
    enableTaskerPreference()
    hideLauncherIconPreference()

    item(DataStore.advancedFeatures.key, PreferenceType.TEXT_FIELD) {
        val advancedFeaturesValue by DataStore.advancedFeatures.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = advancedFeaturesValue,
            onValueChange = {
                DataStore.advancedFeatures.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.advanced_features)) },
            textToValue = { it },
            icon = {
                MaskedIcon(
                    Res.drawable.developer_mode,
                    color = IconMaskColors.IconCoral,
                    shape = IconMaskShapes.risk(),
                )
            },
            summary = {
                Text(
                    advancedFeaturesValue.ifBlank {
                        stringResource(Res.string.advanced_features_summary)
                    },
                )
            },
            valueToText = { it },
        ) { state, onOk ->
            MultilineTextField(state, onOk)
        }
    }
}
