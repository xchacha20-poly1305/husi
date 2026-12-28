package fr.husi.ui.profile

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import fr.husi.compose.DurationTextField
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultiSelectListPreference
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.sstp.SSTPBean
import fr.husi.ktx.contentOrUnset
import fr.husi.platform.PlatformInfo
import fr.husi.resources.Res
import fr.husi.resources.allow_insecure
import fr.husi.resources.alpn
import fr.husi.resources.block
import fr.husi.resources.cert_public_key_sha256
import fr.husi.resources.certificate_authority
import fr.husi.resources.certificate_sha256
import fr.husi.resources.certificates
import fr.husi.resources.client_certificate
import fr.husi.resources.client_key
import fr.husi.resources.computer_cancel
import fr.husi.resources.copyright
import fr.husi.resources.directions_boat
import fr.husi.resources.domain
import fr.husi.resources.domino_mask
import fr.husi.resources.ech
import fr.husi.resources.ech_config
import fr.husi.resources.ech_query_server_name
import fr.husi.resources.emoji_symbols
import fr.husi.resources.encrypted
import fr.husi.resources.enhanced_encryption
import fr.husi.resources.fingerprint
import fr.husi.resources.http_host
import fr.husi.resources.ikev2_auth_eap_tls
import fr.husi.resources.ikev2_authentication
import fr.husi.resources.lock
import fr.husi.resources.lock_open
import fr.husi.resources.mtu
import fr.husi.resources.mutual_tls
import fr.husi.resources.nfc
import fr.husi.resources.not_set
import fr.husi.resources.password
import fr.husi.resources.person
import fr.husi.resources.profile_config
import fr.husi.resources.profile_name
import fr.husi.resources.proxy_cat
import fr.husi.resources.public_icon
import fr.husi.resources.router
import fr.husi.resources.search
import fr.husi.resources.security
import fr.husi.resources.security_settings
import fr.husi.resources.server_address
import fr.husi.resources.server_port
import fr.husi.resources.sni
import fr.husi.resources.sstp_auth_methods
import fr.husi.resources.sstp_eap_identity
import fr.husi.resources.sstp_mppe
import fr.husi.resources.texture
import fr.husi.resources.timelapse
import fr.husi.resources.tls_fragment
import fr.husi.resources.tls_fragment_fallback_delay
import fr.husi.resources.tls_server_name
import fr.husi.resources.tls_spoof
import fr.husi.resources.tls_spoof_method
import fr.husi.resources.toc
import fr.husi.resources.tuic_disable_sni
import fr.husi.resources.username
import fr.husi.resources.utls_fingerprint
import fr.husi.resources.vpn_key
import fr.husi.resources.wb_sunny
import fr.husi.ui.NavRoutes
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource

@Composable
fun SSTPSettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (updated: Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel = profileEditorViewModel(profileId, isSubscription) {
        SSTPSettingsViewModel()
    }
    ProfileSettingsScreenScaffold(
        title = Res.string.profile_config,
        viewModel = viewModel,
        onResult = onResult,
        onOpenConfigEditor = onOpenConfigEditor,
    ) { uiState, _ ->
        sstpSettings(uiState as SSTPUiState, viewModel)
    }
}

private fun LazyListScope.sstpSettings(
    uiState: SSTPUiState,
    viewModel: SSTPSettingsViewModel,
) {
    preferenceGroup {
        item("name", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.name,
                onValueChange = viewModel::setName,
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
    }

    item("category_proxy", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.proxy_cat)) })
    }
    preferenceGroup {
        item("address", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.address,
                onValueChange = viewModel::setAddress,
                title = { Text(stringResource(Res.string.server_address)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.router, color = IconMaskColors.IconCyan)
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
                textToValue = { it.toIntOrNull() ?: SSTPBean.DEFAULT_PORT },
                icon = {
                    MaskedIcon(
                        Res.drawable.directions_boat,
                        color = IconMaskColors.IconCyan,
                    )
                },
                summary = { Text(contentOrUnset(uiState.port)) },
                valueToText = Int::toString,
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
        item("host", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.host,
                onValueChange = viewModel::setHost,
                title = { Text(stringResource(Res.string.http_host)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.domain, color = IconMaskColors.IconLightBlue)
                },
                summary = { Text(contentOrUnset(uiState.host)) },
                valueToText = { it },
            )
        }
        endpointCongestionControlPreference(
            value = uiState.congestionControl,
            onValueChange = viewModel::setCongestionControl,
        )
        item("mtu", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.mtu,
                onValueChange = viewModel::setMtu,
                title = { Text(stringResource(Res.string.mtu)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                icon = {
                    MaskedIcon(Res.drawable.public_icon, color = IconMaskColors.IconLavender)
                },
                summary = { Text(contentOrUnset(uiState.mtu)) },
                valueToText = {
                    if (it > 0) {
                        it.toString()
                    } else {
                        ""
                    }
                },
                textField = { state, onOk ->
                    UIntegerTextField(state, onOk)
                },
            )
        }
    }

    item("category_auth", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.ikev2_authentication)) })
    }
    preferenceGroup {
        item("auth_methods", PreferenceType.MULTI_SELECT_LIST) {
            MultiSelectListPreference(
                value = uiState.authMethods,
                onValueChange = viewModel::setAuthMethods,
                values = SSTPBean.AUTH_METHODS,
                title = { Text(stringResource(Res.string.sstp_auth_methods)) },
                icon = {
                    MaskedIcon(Res.drawable.security, color = IconMaskColors.IconCyan)
                },
                summary = {
                    val text = if (uiState.authMethods.isEmpty()) {
                        stringResource(Res.string.not_set)
                    } else {
                        uiState.authMethods.joinToString(", ")
                    }
                    Text(text)
                },
                valueToText = { AnnotatedString(it) },
            )
        }
        item("mppe", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.mppe,
                onValueChange = viewModel::setMppe,
                title = { Text(stringResource(Res.string.sstp_mppe)) },
                icon = {
                    MaskedIcon(Res.drawable.enhanced_encryption, color = IconMaskColors.IconLightGreen)
                },
            )
        }
        if (SSTPBean.needsCredentials(uiState.authMethods)) {
            item("username", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.username,
                    onValueChange = viewModel::setUsername,
                    title = { Text(stringResource(Res.string.username)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(Res.drawable.person, color = IconMaskColors.IconLightGreen)
                    },
                    summary = { Text(contentOrUnset(uiState.username)) },
                    valueToText = { it },
                )
            }
            item("password", PreferenceType.TEXT_FIELD) {
                PasswordPreference(
                    value = uiState.password,
                    onValueChange = viewModel::setPassword,
                    title = { Text(stringResource(Res.string.password)) },
                )
            }
        }
        if (SSTPBean.needsEapIdentity(uiState.authMethods)) {
            item("identity", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.identity,
                    onValueChange = viewModel::setIdentity,
                    title = { Text(stringResource(Res.string.sstp_eap_identity)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(Res.drawable.person, color = IconMaskColors.IconCyan)
                    },
                    summary = { Text(contentOrUnset(uiState.identity)) },
                    valueToText = { it },
                )
            }
        }
    }

    if (SSTPBean.usesEapTls(uiState.authMethods) || uiState.hasEapTlsFields()) {
        item("category_eap_tls", PreferenceType.CATEGORY) {
            PreferenceCategory(text = { Text(stringResource(Res.string.ikev2_auth_eap_tls)) })
        }
        preferenceGroup {
            item("eap_tls_server_name", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.eapTlsServerName,
                    onValueChange = viewModel::setEapTlsServerName,
                    title = { Text(stringResource(Res.string.tls_server_name)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(Res.drawable.domain, color = IconMaskColors.IconCyan)
                    },
                    summary = { Text(contentOrUnset(uiState.eapTlsServerName)) },
                    valueToText = { it },
                )
            }
            item("eap_tls_insecure", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = uiState.eapTlsInsecure,
                    onValueChange = viewModel::setEapTlsInsecure,
                    title = { Text(stringResource(Res.string.allow_insecure)) },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.lock_open,
                            color = IconMaskColors.IconCoral,
                            shape = IconMaskShapes.risk(),
                        )
                    },
                )
            }
            item("eap_tls_certificate", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.eapTlsCertificate,
                    onValueChange = viewModel::setEapTlsCertificate,
                    title = { Text(stringResource(Res.string.certificate_authority)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.lock,
                            color = IconMaskColors.IconLavender,
                            shape = IconMaskShapes.credential(),
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.eapTlsCertificate)) },
                    valueToText = { it },
                    textField = { state, onOk ->
                        MultilineTextField(state, onOk)
                    },
                )
            }
            item("eap_tls_client_certificate", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.eapTlsClientCertificate,
                    onValueChange = viewModel::setEapTlsClientCertificate,
                    title = { Text(stringResource(Res.string.client_certificate)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.lock,
                            color = IconMaskColors.IconCyan,
                            shape = IconMaskShapes.credential(),
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.eapTlsClientCertificate)) },
                    valueToText = { it },
                    textField = { state, onOk ->
                        MultilineTextField(state, onOk)
                    },
                )
            }
            item("eap_tls_client_key", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.eapTlsClientKey,
                    onValueChange = viewModel::setEapTlsClientKey,
                    title = { Text(stringResource(Res.string.client_key)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.vpn_key,
                            color = IconMaskColors.IconLightOrange,
                            shape = IconMaskShapes.credential(),
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.eapTlsClientKey)) },
                    valueToText = { it },
                    textField = { state, onOk ->
                        MultilineTextField(state, onOk)
                    },
                )
            }
        }
    }

    item("category_tls", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.security_settings)) })
    }
    preferenceGroup {
        item("sni", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.sni,
                onValueChange = viewModel::setSni,
                title = { Text(stringResource(Res.string.sni)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.copyright, color = IconMaskColors.IconCyan)
                },
                summary = { Text(contentOrUnset(uiState.sni)) },
                valueToText = { it },
            )
        }
        item("allow_insecure", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.allowInsecure,
                onValueChange = viewModel::setAllowInsecure,
                title = { Text(stringResource(Res.string.allow_insecure)) },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.lock_open,
                        color = IconMaskColors.IconCoral,
                        shape = IconMaskShapes.risk(),
                    )
                },
            )
        }
        item("alpn", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.alpn,
                onValueChange = viewModel::setAlpn,
                title = { Text(stringResource(Res.string.alpn)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.toc, color = IconMaskColors.IconLightBlue)
                },
                summary = { Text(contentOrUnset(uiState.alpn)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("certificates", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.certificates,
                onValueChange = viewModel::setCertificates,
                title = { Text(stringResource(Res.string.certificates)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.vpn_key,
                        color = IconMaskColors.IconLightOrange,
                        shape = IconMaskShapes.credential(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.certificates)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("certificate_sha256", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.certificateSha256,
                onValueChange = viewModel::setCertificateSha256,
                title = { Text(stringResource(Res.string.certificate_sha256)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.encrypted,
                        color = IconMaskColors.IconLightGreen,
                        shape = IconMaskShapes.credential(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.certificateSha256)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("cert_public_key_sha256", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.certPublicKeySha256,
                onValueChange = viewModel::setCertPublicKeySha256,
                title = { Text(stringResource(Res.string.cert_public_key_sha256)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.wb_sunny,
                        color = IconMaskColors.IconLightYellow,
                        shape = IconMaskShapes.credential(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.certPublicKeySha256)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("utls_fingerprint", PreferenceType.LIST) {
            ListPreference(
                value = uiState.utlsFingerprint,
                values = fingerprints,
                onValueChange = viewModel::setUtlsFingerprint,
                title = { Text(stringResource(Res.string.utls_fingerprint)) },
                icon = {
                    MaskedIcon(
                        Res.drawable.fingerprint,
                        color = IconMaskColors.IconCyan,
                    )
                },
                summary = { Text(contentOrUnset(uiState.utlsFingerprint)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(it) },
            )
        }
    }
    if (!PlatformInfo.isAndroid) {
        preferenceGroup {
            item("tls_spoof", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = uiState.tlsSpoof,
                    onValueChange = viewModel::setTlsSpoof,
                    title = { Text(stringResource(Res.string.tls_spoof)) },
                    textToValue = { it },
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.domino_mask,
                            color = IconMaskColors.IconWarmGray,
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.tlsSpoof)) },
                    valueToText = { it },
                )
            }
            item("tls_spoof_method", PreferenceType.LIST) {
                ListPreference(
                    value = uiState.tlsSpoofMethod,
                    values = tlsSpoofMethod,
                    onValueChange = viewModel::setTlsSpoofMethod,
                    title = { Text(stringResource(Res.string.tls_spoof_method)) },
                    enabled = uiState.tlsSpoof.isNotBlank(),
                    icon = {
                        MaskedIcon(
                            resource = Res.drawable.computer_cancel,
                            color = IconMaskColors.IconLightYellow,
                        )
                    },
                    summary = { Text(contentOrUnset(uiState.tlsSpoofMethod)) },
                    type = ListPreferenceType.DROPDOWN_MENU,
                    valueToText = { AnnotatedString(it) },
                )
            }
        }
    }
    preferenceGroup {
        item("disable_sni", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.disableSNI,
                onValueChange = viewModel::setDisableSNI,
                title = { Text(stringResource(Res.string.tuic_disable_sni)) },
                icon = {
                    MaskedIcon(Res.drawable.block, color = IconMaskColors.IconWarmGray)
                },
            )
        }
        item("tls_fragment", PreferenceType.LIST) {
            ListPreference(
                value = uiState.tlsFragment,
                values = tlsFragmentMethods,
                onValueChange = viewModel::setTlsFragment,
                title = { Text(stringResource(Res.string.tls_fragment)) },
                icon = {
                    MaskedIcon(Res.drawable.texture, color = IconMaskColors.IconLightBlue)
                },
                summary = { Text(tlsFragmentMethodLabel(uiState.tlsFragment)) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(tlsFragmentMethodLabel(it)) },
            )
        }
        item("tls_fragment_fallback_delay", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.tlsFragmentFallbackDelay,
                onValueChange = viewModel::setTlsFragmentFallbackDelay,
                title = { Text(stringResource(Res.string.tls_fragment_fallback_delay)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.timelapse, color = IconMaskColors.IconLightOrange)
                },
                enabled = uiState.tlsFragment == SingBoxConstants.TLS_FRAGMENT_SEGMENT,
                summary = { Text(contentOrUnset(uiState.tlsFragmentFallbackDelay)) },
                valueToText = { it },
                textField = { state, onOk ->
                    DurationTextField(state, onOk)
                },
            )
        }
    }

    item("category_ech", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.ech)) })
    }
    preferenceGroup {
        item("ech", PreferenceType.SWITCH) {
            SwitchPreference(
                value = uiState.ech,
                onValueChange = viewModel::setEch,
                title = { Text(stringResource(Res.string.ech)) },
                icon = {
                    MaskedIcon(Res.drawable.security, IconMaskColors.IconCoral, IconMaskShapes.risk())
                },
            )
        }
        item("ech_config", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.echConfig,
                onValueChange = viewModel::setEchConfig,
                title = { Text(stringResource(Res.string.ech_config)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        resource = Res.drawable.nfc,
                        color = IconMaskColors.IconLightYellow,
                        shape = IconMaskShapes.credential(),
                    )
                },
                enabled = uiState.ech,
                summary = { Text(contentOrUnset(uiState.echConfig)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("ech_query_server_name", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.echQueryServerName,
                onValueChange = viewModel::setEchQueryServerName,
                title = { Text(stringResource(Res.string.ech_query_server_name)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(Res.drawable.search, color = IconMaskColors.IconCyan)
                },
                enabled = uiState.ech,
                summary = { Text(contentOrUnset(uiState.echQueryServerName)) },
                valueToText = { it },
            )
        }
    }

    item("category_mtls", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.mutual_tls)) })
    }
    preferenceGroup {
        item("client_cert", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.clientCert,
                onValueChange = viewModel::setClientCert,
                title = { Text(stringResource(Res.string.client_certificate)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.lock,
                        color = IconMaskColors.IconCyan,
                        shape = IconMaskShapes.credential(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.clientCert)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
        item("client_key", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = uiState.clientKey,
                onValueChange = viewModel::setClientKey,
                title = { Text(stringResource(Res.string.client_key)) },
                textToValue = { it },
                icon = {
                    MaskedIcon(
                        Res.drawable.vpn_key,
                        color = IconMaskColors.IconCyan,
                        shape = IconMaskShapes.credential(),
                    )
                },
                summary = { Text(contentOrUnset(uiState.clientKey)) },
                valueToText = { it },
                textField = { state, onOk ->
                    MultilineTextField(state, onOk)
                },
            )
        }
    }
}
