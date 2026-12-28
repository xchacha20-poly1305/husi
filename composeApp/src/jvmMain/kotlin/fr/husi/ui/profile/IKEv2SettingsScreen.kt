package fr.husi.ui.profile

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import fr.husi.compose.IconMaskColors
import fr.husi.compose.IconMaskShapes
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.MultilineTextField
import fr.husi.compose.PasswordPreference
import fr.husi.compose.PreferenceCategory
import fr.husi.compose.PreferenceType
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
import fr.husi.compose.UIntegerTextField
import fr.husi.compose.material3.Text
import fr.husi.compose.preferenceGroup
import fr.husi.fmt.ikev2.IKEv2Bean
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.auto
import fr.husi.resources.certificate_authority
import fr.husi.resources.client_certificate
import fr.husi.resources.client_key
import fr.husi.resources.directions_boat
import fr.husi.resources.domain
import fr.husi.resources.emoji_symbols
import fr.husi.resources.enhanced_encryption
import fr.husi.resources.ikev2_auth_cert
import fr.husi.resources.ikev2_auth_eap_tls
import fr.husi.resources.ikev2_auth_password
import fr.husi.resources.ikev2_auth_psk
import fr.husi.resources.ikev2_auth_type
import fr.husi.resources.ikev2_authentication
import fr.husi.resources.ikev2_eap_tls_certificate
import fr.husi.resources.ikev2_eap_tls_identity
import fr.husi.resources.ikev2_eap_tls_server_name
import fr.husi.resources.ikev2_local_id
import fr.husi.resources.ikev2_nat_traversal_port
import fr.husi.resources.ikev2_post_quantum
import fr.husi.resources.ikev2_post_quantum_preferred
import fr.husi.resources.ikev2_post_quantum_required
import fr.husi.resources.ikev2_pre_shared_key
import fr.husi.resources.ikev2_remote_id
import fr.husi.resources.ikev2_tcp_fallback
import fr.husi.resources.ikev2_tcp_fallback_port
import fr.husi.resources.ikev2_transport
import fr.husi.resources.ikev2_transport_tcp
import fr.husi.resources.ikev2_transport_udp
import fr.husi.resources.ikev2_transport_udp_encapsulation
import fr.husi.resources.lock
import fr.husi.resources.mtu
import fr.husi.resources.off
import fr.husi.resources.password
import fr.husi.resources.person
import fr.husi.resources.profile_config
import fr.husi.resources.profile_name
import fr.husi.resources.proxy_cat
import fr.husi.resources.public_icon
import fr.husi.resources.router
import fr.husi.resources.security
import fr.husi.resources.security_settings
import fr.husi.resources.server_address
import fr.husi.resources.server_port
import fr.husi.resources.username
import fr.husi.resources.vpn_key
import fr.husi.resources.wifi
import fr.husi.ui.NavRoutes
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource

@Composable
fun IKEv2SettingsScreen(
    profileId: Long,
    isSubscription: Boolean,
    onResult: (Boolean) -> Unit,
    onOpenConfigEditor: (NavRoutes.ConfigEditor) -> Unit,
) {
    val viewModel = profileEditorViewModel(profileId, isSubscription) {
        IKEv2SettingsViewModel()
    }
    ProfileSettingsScreenScaffold(
        Res.string.profile_config,
        viewModel,
        onResult,
        onOpenConfigEditor,
    ) { state, _ ->
        ikev2Settings(state as IKEv2UiState, viewModel)
    }
}

private fun LazyListScope.ikev2Settings(
    state: IKEv2UiState,
    viewModel: IKEv2SettingsViewModel,
) {
    val authTypes = listOf(
        IKEv2Bean.AUTH_PSK,
        IKEv2Bean.AUTH_PASSWORD,
        IKEv2Bean.AUTH_CERT,
        IKEv2Bean.AUTH_EAP_TLS,
    )
    val transports = listOf(
        IKEv2Bean.TRANSPORT_AUTO,
        IKEv2Bean.TRANSPORT_UDP,
        IKEv2Bean.TRANSPORT_UDP_ENCAPSULATION,
        IKEv2Bean.TRANSPORT_TCP,
    )
    val postQuantumModes = listOf(
        IKEv2Bean.POST_QUANTUM_OFF,
        IKEv2Bean.POST_QUANTUM_PREFERRED,
        IKEv2Bean.POST_QUANTUM_REQUIRED,
    )

    preferenceGroup {
        item("name", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = state.name,
                onValueChange = viewModel::setName,
                title = { Text(stringResource(Res.string.profile_name)) },
                textToValue = { it },
                valueToText = { it },
                summary = { Text(contentOrUnset(state.name)) },
                icon = { MaskedIcon(Res.drawable.emoji_symbols, IconMaskColors.IconCyan) },
            )
        }
    }

    item("category_proxy", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.proxy_cat)) })
    }
    preferenceGroup {
        item("server_address", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = state.address,
                onValueChange = viewModel::setAddress,
                title = { Text(stringResource(Res.string.server_address)) },
                textToValue = { it },
                valueToText = { it },
                summary = { Text(contentOrUnset(state.address)) },
                icon = { MaskedIcon(Res.drawable.router, IconMaskColors.IconLightBlue) },
            )
        }
        item("server_port", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = state.port,
                onValueChange = viewModel::setPort,
                title = { Text(stringResource(Res.string.server_port)) },
                textToValue = { it.toIntOrNull() ?: IKEv2Bean.DEFAULT_PORT },
                valueToText = Int::toString,
                summary = { Text(contentOrUnset(state.port)) },
                textField = { fieldState, ok ->
                    UIntegerTextField(fieldState, ok)
                },
                icon = { MaskedIcon(Res.drawable.directions_boat, IconMaskColors.IconLightOrange) },
            )
        }
        item("local_id", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = state.localId,
                onValueChange = viewModel::setLocalId,
                title = { Text(stringResource(Res.string.ikev2_local_id)) },
                textToValue = { it },
                valueToText = { it },
                summary = { Text(contentOrUnset(state.localId)) },
                icon = { MaskedIcon(Res.drawable.person, IconMaskColors.IconLightGreen) },
            )
        }
        item("remote_id", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = state.remoteId,
                onValueChange = viewModel::setRemoteId,
                title = { Text(stringResource(Res.string.ikev2_remote_id)) },
                textToValue = { it },
                valueToText = { it },
                summary = { Text(contentOrUnset(state.remoteId)) },
                icon = { MaskedIcon(Res.drawable.domain, IconMaskColors.IconCyan) },
            )
        }
        endpointCongestionControlPreference(
            value = state.congestionControl,
            onValueChange = viewModel::setCongestionControl,
        )
        item("mtu", PreferenceType.TEXT_FIELD) {
            TextFieldPreference(
                value = state.mtu,
                onValueChange = viewModel::setMtu,
                title = { Text(stringResource(Res.string.mtu)) },
                textToValue = { it.toIntOrNull() ?: 0 },
                valueToText = {
                    if (it > 0) {
                        it.toString()
                    } else {
                        ""
                    }
                },
                summary = { Text(contentOrUnset(state.mtu)) },
                textField = { fieldState, ok ->
                    UIntegerTextField(fieldState, ok)
                },
                icon = { MaskedIcon(Res.drawable.public_icon, IconMaskColors.IconLavender) },
            )
        }
    }

    item("category_auth", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.ikev2_authentication)) })
    }
    preferenceGroup {
        item("auth_type", PreferenceType.LIST) {
            val pskLabel = stringResource(Res.string.ikev2_auth_psk)
            val passwordLabel = stringResource(Res.string.ikev2_auth_password)
            val certLabel = stringResource(Res.string.ikev2_auth_cert)
            val eapTlsLabel = stringResource(Res.string.ikev2_auth_eap_tls)
            fun authTypeLabel(type: Int): String = when (type) {
                IKEv2Bean.AUTH_PSK -> pskLabel
                IKEv2Bean.AUTH_PASSWORD -> passwordLabel
                IKEv2Bean.AUTH_CERT -> certLabel
                IKEv2Bean.AUTH_EAP_TLS -> eapTlsLabel
                else -> pskLabel
            }

            ListPreference(
                value = state.authType,
                onValueChange = viewModel::setAuthType,
                values = authTypes,
                title = { Text(stringResource(Res.string.ikev2_auth_type)) },
                summary = { Text(authTypeLabel(state.authType)) },
                icon = { MaskedIcon(Res.drawable.security, IconMaskColors.IconCyan) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(authTypeLabel(it)) },
            )
        }

        when (state.authType) {
            IKEv2Bean.AUTH_PSK -> {
                item("pre_shared_key", PreferenceType.TEXT_FIELD) {
                    PasswordPreference(
                        value = state.preSharedKey,
                        onValueChange = viewModel::setPreSharedKey,
                        title = { Text(stringResource(Res.string.ikev2_pre_shared_key)) },
                    )
                }
            }

            IKEv2Bean.AUTH_PASSWORD -> {
                item("username", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.username,
                        onValueChange = viewModel::setUsername,
                        title = { Text(stringResource(Res.string.username)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.username)) },
                        icon = { MaskedIcon(Res.drawable.person, IconMaskColors.IconLightGreen) },
                    )
                }
                item("password", PreferenceType.TEXT_FIELD) {
                    PasswordPreference(
                        value = state.password,
                        onValueChange = viewModel::setPassword,
                        title = { Text(stringResource(Res.string.password)) },
                    )
                }
                item("certificate", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.certificate,
                        onValueChange = viewModel::setCertificate,
                        title = { Text(stringResource(Res.string.certificate_authority)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.certificate)) },
                        textField = { fieldState, ok -> MultilineTextField(fieldState, ok) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.lock,
                                IconMaskColors.IconLightGreen,
                                shape = IconMaskShapes.credential(),
                            )
                        },
                    )
                }
            }

            IKEv2Bean.AUTH_CERT -> {
                item("certificate", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.certificate,
                        onValueChange = viewModel::setCertificate,
                        title = { Text(stringResource(Res.string.certificate_authority)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.certificate)) },
                        textField = { fieldState, ok -> MultilineTextField(fieldState, ok) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.lock,
                                IconMaskColors.IconLightGreen,
                                shape = IconMaskShapes.credential(),
                            )
                        },
                    )
                }
                item("client_certificate", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.clientCertificate,
                        onValueChange = viewModel::setClientCertificate,
                        title = { Text(stringResource(Res.string.client_certificate)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.clientCertificate)) },
                        textField = { fieldState, ok -> MultilineTextField(fieldState, ok) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.lock,
                                IconMaskColors.IconCyan,
                                shape = IconMaskShapes.credential(),
                            )
                        },
                    )
                }
                item("client_key", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.clientKey,
                        onValueChange = viewModel::setClientKey,
                        title = { Text(stringResource(Res.string.client_key)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.clientKey)) },
                        textField = { fieldState, ok -> MultilineTextField(fieldState, ok) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.vpn_key,
                                IconMaskColors.IconLightOrange,
                                shape = IconMaskShapes.credential(),
                            )
                        },
                    )
                }
            }

            IKEv2Bean.AUTH_EAP_TLS -> {
                item("certificate", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.certificate,
                        onValueChange = viewModel::setCertificate,
                        title = { Text(stringResource(Res.string.certificate_authority)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.certificate)) },
                        textField = { fieldState, ok -> MultilineTextField(fieldState, ok) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.lock,
                                IconMaskColors.IconLightGreen,
                                shape = IconMaskShapes.credential(),
                            )
                        },
                    )
                }
                item("eap_tls_identity", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.eapTlsIdentity,
                        onValueChange = viewModel::setEapTlsIdentity,
                        title = { Text(stringResource(Res.string.ikev2_eap_tls_identity)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.eapTlsIdentity)) },
                        icon = { MaskedIcon(Res.drawable.person, IconMaskColors.IconLightGreen) },
                    )
                }
                item("eap_tls_server_name", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.eapTlsServerName,
                        onValueChange = viewModel::setEapTlsServerName,
                        title = { Text(stringResource(Res.string.ikev2_eap_tls_server_name)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.eapTlsServerName)) },
                        icon = { MaskedIcon(Res.drawable.domain, IconMaskColors.IconCyan) },
                    )
                }
                item("eap_tls_certificate", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.eapTlsCertificate,
                        onValueChange = viewModel::setEapTlsCertificate,
                        title = { Text(stringResource(Res.string.ikev2_eap_tls_certificate)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.eapTlsCertificate)) },
                        textField = { fieldState, ok -> MultilineTextField(fieldState, ok) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.lock,
                                IconMaskColors.IconLavender,
                                shape = IconMaskShapes.credential(),
                            )
                        },
                    )
                }
                item("eap_tls_client_certificate", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.eapTlsClientCertificate,
                        onValueChange = viewModel::setEapTlsClientCertificate,
                        title = { Text(stringResource(Res.string.client_certificate)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.eapTlsClientCertificate)) },
                        textField = { fieldState, ok -> MultilineTextField(fieldState, ok) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.lock,
                                IconMaskColors.IconCyan,
                                shape = IconMaskShapes.credential(),
                            )
                        },
                    )
                }
                item("eap_tls_client_key", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.eapTlsClientKey,
                        onValueChange = viewModel::setEapTlsClientKey,
                        title = { Text(stringResource(Res.string.client_key)) },
                        textToValue = { it },
                        valueToText = { it },
                        summary = { Text(contentOrUnset(state.eapTlsClientKey)) },
                        textField = { fieldState, ok -> MultilineTextField(fieldState, ok) },
                        icon = {
                            MaskedIcon(
                                Res.drawable.vpn_key,
                                IconMaskColors.IconLightOrange,
                                shape = IconMaskShapes.credential(),
                            )
                        },
                    )
                }
            }
        }
    }

    item("category_security", PreferenceType.CATEGORY) {
        PreferenceCategory(text = { Text(stringResource(Res.string.security_settings)) })
    }
    preferenceGroup {
        item("transport", PreferenceType.LIST) {
            val autoLabel = stringResource(Res.string.auto)
            val udpLabel = stringResource(Res.string.ikev2_transport_udp)
            val udpEncapLabel = stringResource(Res.string.ikev2_transport_udp_encapsulation)
            val tcpLabel = stringResource(Res.string.ikev2_transport_tcp)
            fun transportLabel(value: String): String = when (value) {
                IKEv2Bean.TRANSPORT_UDP -> udpLabel
                IKEv2Bean.TRANSPORT_UDP_ENCAPSULATION -> udpEncapLabel
                IKEv2Bean.TRANSPORT_TCP -> tcpLabel
                else -> autoLabel
            }

            ListPreference(
                value = state.transport,
                onValueChange = viewModel::setTransport,
                values = transports,
                title = { Text(stringResource(Res.string.ikev2_transport)) },
                summary = { Text(transportLabel(state.transport)) },
                icon = { MaskedIcon(Res.drawable.wifi, IconMaskColors.IconLavender) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(transportLabel(it)) },
            )
        }

        if (state.transport != IKEv2Bean.TRANSPORT_TCP) {
            item("nat_traversal_port", PreferenceType.TEXT_FIELD) {
                TextFieldPreference(
                    value = state.natTraversalPort,
                    onValueChange = viewModel::setNatTraversalPort,
                    title = { Text(stringResource(Res.string.ikev2_nat_traversal_port)) },
                    textToValue = { it.toIntOrNull() ?: 0 },
                    valueToText = {
                        if (it > 0) {
                            it.toString()
                        } else {
                            ""
                        }
                    },
                    summary = { Text(contentOrUnset(state.natTraversalPort)) },
                    textField = { fieldState, ok ->
                        UIntegerTextField(fieldState, ok)
                    },
                    icon = { MaskedIcon(Res.drawable.directions_boat, IconMaskColors.IconLightOrange) },
                )
            }
            item("tcp_fallback", PreferenceType.SWITCH) {
                SwitchPreference(
                    value = state.tcpFallback,
                    onValueChange = viewModel::setTcpFallback,
                    title = { Text(stringResource(Res.string.ikev2_tcp_fallback)) },
                    icon = { MaskedIcon(Res.drawable.wifi, IconMaskColors.IconLightBlue) },
                )
            }
            if (state.tcpFallback) {
                item("tcp_fallback_port", PreferenceType.TEXT_FIELD) {
                    TextFieldPreference(
                        value = state.tcpFallbackPort,
                        onValueChange = viewModel::setTcpFallbackPort,
                        title = { Text(stringResource(Res.string.ikev2_tcp_fallback_port)) },
                        textToValue = { it.toIntOrNull() ?: 0 },
                        valueToText = {
                            if (it > 0) {
                                it.toString()
                            } else {
                                ""
                            }
                        },
                        summary = { Text(contentOrUnset(state.tcpFallbackPort)) },
                        textField = { fieldState, ok ->
                            UIntegerTextField(fieldState, ok)
                        },
                        icon = { MaskedIcon(Res.drawable.directions_boat, IconMaskColors.IconLightOrange) },
                    )
                }
            }
        }

        item("post_quantum", PreferenceType.LIST) {
            val offLabel = stringResource(Res.string.off)
            val pqPreferredLabel = stringResource(Res.string.ikev2_post_quantum_preferred)
            val pqRequiredLabel = stringResource(Res.string.ikev2_post_quantum_required)
            fun postQuantumLabel(value: String): String = when (value) {
                IKEv2Bean.POST_QUANTUM_PREFERRED -> pqPreferredLabel
                IKEv2Bean.POST_QUANTUM_REQUIRED -> pqRequiredLabel
                else -> offLabel
            }

            ListPreference(
                value = state.postQuantum,
                onValueChange = viewModel::setPostQuantum,
                values = postQuantumModes,
                title = { Text(stringResource(Res.string.ikev2_post_quantum)) },
                summary = { Text(postQuantumLabel(state.postQuantum)) },
                icon = { MaskedIcon(Res.drawable.enhanced_encryption, IconMaskColors.IconLightGreen) },
                type = ListPreferenceType.DROPDOWN_MENU,
                valueToText = { AnnotatedString(postQuantumLabel(it)) },
            )
        }
    }
}
