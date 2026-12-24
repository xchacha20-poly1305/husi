@file:OptIn(ExperimentalLayoutApi::class, ExperimentalStdlibApi::class)

package fr.husi.ui.configuration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.database.ProxyEntity
import fr.husi.resources.Res
import fr.husi.resources.action_anytls
import fr.husi.resources.action_direct
import fr.husi.resources.action_http
import fr.husi.resources.action_hysteria
import fr.husi.resources.action_ikev2
import fr.husi.resources.action_juicity
import fr.husi.resources.action_masque
import fr.husi.resources.action_mieru
import fr.husi.resources.action_naive
import fr.husi.resources.action_openconnect
import fr.husi.resources.action_openvpn
import fr.husi.resources.action_shadowquic
import fr.husi.resources.action_shadowsocks
import fr.husi.resources.action_shadowtls
import fr.husi.resources.action_snell
import fr.husi.resources.action_socks
import fr.husi.resources.action_ssh
import fr.husi.resources.action_sstp
import fr.husi.resources.action_netbird
import fr.husi.resources.action_tailcat
import fr.husi.resources.action_trojan
import fr.husi.resources.action_trusttunnel
import fr.husi.resources.action_tuic
import fr.husi.resources.action_vless
import fr.husi.resources.action_vmess
import fr.husi.resources.action_wireguard
import fr.husi.resources.cancel
import fr.husi.resources.close
import fr.husi.resources.custom_config
import fr.husi.resources.custom_plugin
import fr.husi.resources.no_results
import fr.husi.resources.profile_category_custom
import fr.husi.resources.profile_category_organization
import fr.husi.resources.profile_category_proxy
import fr.husi.resources.proxy_chain
import fr.husi.resources.proxy_set
import fr.husi.resources.search
import fr.husi.resources.service_mode_vpn
import fr.husi.resources.tailscale
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** A way to add profiles that does not start from an empty editor, such as importing. */
internal data class AddProfileImportAction(
    val text: String,
    val icon: DrawableResource,
    val onClick: () -> Unit,
)

private data class ProfileTypeEntry(
    val title: StringResource,
    val type: Int,
)

private data class ProfileTypeSection(
    val title: StringResource,
    val entries: List<ProfileTypeEntry>,
)

private val profileTypeSections = listOf(
    ProfileTypeSection(
        title = Res.string.profile_category_proxy,
        entries = listOf(
            ProfileTypeEntry(Res.string.action_socks, ProxyEntity.TYPE_SOCKS),
            ProfileTypeEntry(Res.string.action_http, ProxyEntity.TYPE_HTTP),
            ProfileTypeEntry(Res.string.action_shadowsocks, ProxyEntity.TYPE_SS),
            ProfileTypeEntry(Res.string.action_vmess, ProxyEntity.TYPE_VMESS),
            ProfileTypeEntry(Res.string.action_vless, ProxyEntity.TYPE_VLESS),
            ProfileTypeEntry(Res.string.action_trojan, ProxyEntity.TYPE_TROJAN),
            ProfileTypeEntry(Res.string.action_mieru, ProxyEntity.TYPE_MIERU),
            ProfileTypeEntry(Res.string.action_naive, ProxyEntity.TYPE_NAIVE),
            ProfileTypeEntry(Res.string.action_hysteria, ProxyEntity.TYPE_HYSTERIA),
            ProfileTypeEntry(Res.string.action_tuic, ProxyEntity.TYPE_TUIC),
            ProfileTypeEntry(Res.string.action_juicity, ProxyEntity.TYPE_JUICITY),
            ProfileTypeEntry(Res.string.action_shadowtls, ProxyEntity.TYPE_SHADOWTLS),
            ProfileTypeEntry(Res.string.action_anytls, ProxyEntity.TYPE_ANYTLS),
            ProfileTypeEntry(Res.string.action_shadowquic, ProxyEntity.TYPE_SHADOWQUIC),
            ProfileTypeEntry(Res.string.action_trusttunnel, ProxyEntity.TYPE_TRUST_TUNNEL),
            ProfileTypeEntry(Res.string.action_snell, ProxyEntity.TYPE_SNELL),
            ProfileTypeEntry(Res.string.action_ssh, ProxyEntity.TYPE_SSH),
            ProfileTypeEntry(Res.string.action_netbird, ProxyEntity.TYPE_NETBIRD),
            ProfileTypeEntry(Res.string.action_tailcat, ProxyEntity.TYPE_TAILCAT),
            ProfileTypeEntry(Res.string.action_direct, ProxyEntity.TYPE_DIRECT),
        ),
    ),
    ProfileTypeSection(
        title = Res.string.service_mode_vpn,
        entries = listOf(
            ProfileTypeEntry(Res.string.action_wireguard, ProxyEntity.TYPE_WG),
            ProfileTypeEntry(Res.string.action_openconnect, ProxyEntity.TYPE_OPENCONNECT),
            ProfileTypeEntry(Res.string.action_openvpn, ProxyEntity.TYPE_OPENVPN),
            ProfileTypeEntry(Res.string.action_ikev2, ProxyEntity.TYPE_IKEV2),
            ProfileTypeEntry(Res.string.action_sstp, ProxyEntity.TYPE_SSTP),
            ProfileTypeEntry(Res.string.action_masque, ProxyEntity.TYPE_MASQUE),
            ProfileTypeEntry(Res.string.tailscale, ProxyEntity.TYPE_TAILSCALE),
        ),
    ),
    ProfileTypeSection(
        title = Res.string.profile_category_organization,
        entries = listOf(
            ProfileTypeEntry(Res.string.proxy_set, ProxyEntity.TYPE_PROXY_SET),
            ProfileTypeEntry(Res.string.proxy_chain, ProxyEntity.TYPE_CHAIN),
        ),
    ),
    ProfileTypeSection(
        title = Res.string.profile_category_custom,
        entries = listOf(
            ProfileTypeEntry(Res.string.custom_config, ProxyEntity.TYPE_CONFIG),
            ProfileTypeEntry(Res.string.custom_plugin, ProxyEntity.TYPE_CUSTOM_PLUGIN),
        ),
    ),
)

/**
 * Lets the user add a profile, either through one of [importActions] or by picking a
 * profile type to open an empty editor for. The sheet dismisses itself before running
 * the chosen action.
 */
@Composable
internal fun AddProfileSheet(
    importActions: List<AddProfileImportAction>,
    onDismiss: () -> Unit,
    onSelectType: (type: Int) -> Unit,
) {
    val searchState = rememberTextFieldState()
    val query = searchState.text.trim()
    val visibleSections = profileTypeSections.mapNotNull { section ->
        val entries = section.entries.filter { entry ->
            stringResource(entry.title).contains(query, ignoreCase = true)
        }
        ifOrNull(entries.isNotEmpty()) {
            section.copy(entries = entries)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (action in importActions) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            action.onClick()
                        },
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    ) {
                        Icon(
                            imageVector = vectorResource(action.icon),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(action.text)
                    }
                }
            }

            OutlinedTextField(
                state = searchState,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(Res.string.search)) },
                leadingIcon = { Icon(vectorResource(Res.drawable.search), null) },
                trailingIcon = ifOrNull(searchState.text.isNotEmpty()) {
                    {
                        SimpleIconButton(
                            imageVector = vectorResource(Res.drawable.close),
                            contentDescription = stringResource(Res.string.cancel),
                            onClick = { searchState.clearText() },
                        )
                    }
                },
                lineLimits = TextFieldLineLimits.SingleLine,
            )

            if (visibleSections.isEmpty()) {
                Text(
                    text = stringResource(Res.string.no_results),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            for (section in visibleSections) {
                ProfileTypeSectionContent(
                    section = section,
                    onSelectType = { type ->
                        onDismiss()
                        onSelectType(type)
                    },
                )
            }
        }
    }
}

@Composable
private fun ProfileTypeSectionContent(
    section: ProfileTypeSection,
    onSelectType: (type: Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(section.title),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (entry in section.entries) {
                SuggestionChip(
                    onClick = { onSelectType(entry.type) },
                    label = { Text(stringResource(entry.title)) },
                )
            }
        }
    }
}
