package fr.husi.ui.settings

import androidx.compose.runtime.getValue
import fr.husi.compose.IconMaskColors
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PortTextField
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.material3.Text
import fr.husi.database.DataStore
import fr.husi.database.preference.setBlocking
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.allow_access
import fr.husi.resources.allow_access_sum
import fr.husi.resources.apps
import fr.husi.resources.directions_boat
import fr.husi.resources.inbound_password
import fr.husi.resources.inbound_username
import fr.husi.resources.nat
import fr.husi.resources.person
import fr.husi.resources.port_local_dns
import fr.husi.resources.port_proxy
import fr.husi.resources.wifi
import fr.husi.ui.platformAppendHttpProxyPreferences
import org.jetbrains.compose.resources.stringResource

internal fun PreferenceGroupScope.inboundSettingsGroup(
    anchorSSIDEnabled: Boolean,
    needReload: () -> Unit,
) {
    item(DataStore.mixedPort.key, PreferenceType.TEXT_FIELD) {
        val mixedPort by DataStore.mixedPort.collectAsStateWithLifecycle()
        val mixedPortValue = mixedPort.toString()
        TextFieldPreference(
            value = mixedPortValue,
            onValueChange = {
                DataStore.mixedPort.setBlocking(it.toIntOrNull() ?: 2080)
                needReload()
            },
            title = { Text(stringResource(Res.string.port_proxy)) },
            textToValue = { it },
            icon = {
                MaskedIcon(
                    Res.drawable.directions_boat,
                    color = IconMaskColors.IconLightBlue,
                )
            },
            summary = { Text(contentOrUnset(mixedPortValue)) },
            valueToText = { it },
        ) { state, onOk ->
            PortTextField(state, onOk)
        }
    }

    item(DataStore.localDNSPort.key, PreferenceType.TEXT_FIELD) {
        val localDnsPort by DataStore.localDNSPort.collectAsStateWithLifecycle()
        val localDnsPortValue = localDnsPort.toString()
        TextFieldPreference(
            value = localDnsPortValue,
            onValueChange = {
                DataStore.localDNSPort.setBlocking(it.toIntOrNull() ?: 0)
                needReload()
            },
            title = { Text(stringResource(Res.string.port_local_dns)) },
            textToValue = { it },
            icon = {
                MaskedIcon(Res.drawable.apps, color = IconMaskColors.IconWarmGray)
            },
            summary = { Text(contentOrUnset(localDnsPortValue)) },
            valueToText = { it },
        ) { state, onOk ->
            PortTextField(state, onOk)
        }
    }

    platformAppendHttpProxyPreferences(needReload)

    item(DataStore.allowAccess.key, PreferenceType.SWITCH) {
        val allowAccessValue by DataStore.allowAccess.collectAsStateWithLifecycle()
        SwitchPreference(
            value = allowAccessValue,
            onValueChange = {
                DataStore.allowAccess.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.allow_access)) },
            icon = {
                MaskedIcon(Res.drawable.nat, color = IconMaskColors.IconCoral)
            },
            summary = { Text(stringResource(Res.string.allow_access_sum)) },
        )
    }

    item(DataStore.inboundUsername.key, PreferenceType.TEXT_FIELD) {
        val inboundUsernameValue by DataStore.inboundUsername.collectAsStateWithLifecycle()
        TextFieldPreference(
            value = inboundUsernameValue,
            onValueChange = {
                DataStore.inboundUsername.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.inbound_username)) },
            textToValue = { it },
            icon = {
                MaskedIcon(Res.drawable.person, IconMaskColors.IconCyan)
            },
            summary = { Text(contentOrUnset(inboundUsernameValue)) },
            valueToText = { it },
        )
    }

    item(DataStore.inboundPassword.key, PreferenceType.TEXT_FIELD) {
        val inboundPasswordValue by DataStore.inboundPassword.collectAsStateWithLifecycle()
        PasswordPreference(
            value = inboundPasswordValue,
            onValueChange = {
                DataStore.inboundPassword.setBlocking(it)
                needReload()
            },
            title = { Text(stringResource(Res.string.inbound_password)) },
        )
    }

    if (anchorSSIDEnabled) {
        item(DataStore.anchorSSID.key, PreferenceType.TEXT_FIELD) {
            val anchorSSIDValue by DataStore.anchorSSID.collectAsStateWithLifecycle()
            TextFieldPreference(
                value = anchorSSIDValue,
                onValueChange = {
                    DataStore.anchorSSID.setBlocking(it)
                    needReload()
                },
                title = { Text("Anchor SSIDs") },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.wifi, IconMaskColors.IconCoral)
                },
                summary = { Text(contentOrUnset(anchorSSIDValue)) },
                valueToText = { it },
            )
        }
    }
}
