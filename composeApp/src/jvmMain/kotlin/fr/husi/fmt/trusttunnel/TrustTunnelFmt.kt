package fr.husi.fmt.trusttunnel

import fr.husi.fmt.applyTlsSpoof
import fr.husi.fmt.readTlsSpoof
import fr.husi.fmt.parseBoxOutbound
import fr.husi.fmt.parseBoxTLS
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.TLSFragment
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.JSONMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.decodePemBlocks
import fr.husi.ktx.emptyAsNull
import fr.husi.ktx.encodePemBlock
import fr.husi.ktx.joinAddress
import fr.husi.ktx.listByLineOrComma
import fr.husi.ktx.splitAddress
import fr.husi.ktx.toPortOrNull
import java.io.IOException
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.bouncycastle.asn1.ASN1Encoding
import org.bouncycastle.asn1.ASN1InputStream
import org.bouncycastle.asn1.ASN1Sequence

fun parseTrustTunnel(link: String): TrustTunnelBean {
    val url = TrustTunnelLink.parse(link)
    val (host, port) = checkNotNull(splitAddress(url.addresses.first()))
    return TrustTunnelBean().apply {
        serverAddress = host
        serverPort = checkNotNull(port.toPortOrNull())
        serverName = url.customSni
        username = url.username
        password = url.password
        allowInsecure = url.skipVerification
        certificates = if (url.certificate.size > 0) certificateChainToPem(url.certificate) else ""
        quic = url.http3
        utlsFingerprint = url.tlsProfile.toUtlsFingerprint()
        name = url.name
    }
}

fun TrustTunnelBean.toUri(): String {
    return TrustTunnelLink(
        hostname = serverName.ifEmpty { serverAddress },
        addresses = listOf(joinAddress(serverAddress, serverPort)),
        customSni = serverName,
        username = username,
        password = password,
        skipVerification = allowInsecure,
        certificate = certificates.blankAsNull()?.let(::pemToCertificateChain) ?: ByteString.EMPTY,
        http3 = quic,
        tlsProfile = utlsFingerprint.toTlsProfile(),
        name = name,
    ).build()
}

fun buildSingBoxOutboundTrustTunnelBean(bean: TrustTunnelBean): SingBoxOptions.Outbound_TrustTunnelOptions {
    return SingBoxOptions.Outbound_TrustTunnelOptions().apply {
        type = SingBoxConstants.TYPE_TRUST_TUNNEL
        server = bean.serverAddress
        server_port = bean.serverPort
        username = bean.username
        password = bean.password
        if (bean.healthCheck) health_check = true
        if (bean.quic) {
            quic = true
            quic_congestion_control = bean.quicCongestionControl.emptyAsNull()
        }

        tls = SingBoxOptions.OutboundTLSOptions().apply {
            enabled = true
            server_name = bean.serverName.blankAsNull()
            if (bean.allowInsecure) insecure = true
            alpn = bean.alpn.blankAsNull()?.listByLineOrComma()?.toListable()
            certificate = bean.certificates.blankAsNull()?.lines()?.toListable()
            certificate_sha256 = bean.certificateSha256
                .blankAsNull()
                ?.lines()
                ?.toListable()
            certificate_public_key_sha256 = bean.certPublicKeySha256
                .blankAsNull()
                ?.lines()
                ?.toListable()
            client_certificate = bean.clientCert.blankAsNull()?.listByLineOrComma()?.toListable()
            client_key = bean.clientKey.blankAsNull()?.listByLineOrComma()?.toListable()
            if (!bean.quic) {
                fragment = bean.tlsFragment.blankAsNull()?.let(::TLSFragment)
                if (bean.tlsFragment == SingBoxConstants.TLS_FRAGMENT_SEGMENT) {
                    fragment_fallback_delay = bean.tlsFragmentFallbackDelay.blankAsNull()
                }
                applyTlsSpoof(bean)
            }
            bean.utlsFingerprint.blankAsNull()?.let {
                utls = SingBoxOptions.OutboundUTLSOptions().apply {
                    enabled = true
                    fingerprint = it
                }
            }
            if (bean.ech) {
                ech = SingBoxOptions.OutboundECHOptions().apply {
                    enabled = true
                    config = bean.echConfig.blankAsNull()?.lines()?.toListable()
                    query_server_name = bean.echQueryServerName.blankAsNull()
                }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
fun parseTrustTunnelOutbound(json: JSONMap): TrustTunnelBean = TrustTunnelBean().apply {
    parseBoxOutbound(json) { key, value ->
        when (key) {
            "username" -> username = value.toString()
            "password" -> password = value.toString()
            "health_check" -> healthCheck = value.toString().toBoolean()
            "quic" -> quic = value.toString().toBoolean()
            "quic_congestion_control" -> quicCongestionControl = value.toString()
            "tls" -> {
                val tlsField = value as? JSONMap ?: return@parseBoxOutbound
                val tls = parseBoxTLS(tlsField)
                serverName = tls.server_name.orEmpty()
                allowInsecure = tls.insecure == true
                alpn = tls.alpn?.joinToString(",").orEmpty()
                certificates = tls.certificate?.joinToString("\n").orEmpty()
                clientCert = tls.client_certificate?.joinToString("\n").orEmpty()
                clientKey = tls.client_key?.joinToString("\n").orEmpty()
                certificateSha256 = tls.certificate_sha256?.joinToString("\n").orEmpty()
                certPublicKeySha256 =
                    tls.certificate_public_key_sha256?.joinToString("\n").orEmpty()
                utlsFingerprint = tls.utls?.fingerprint.orEmpty()
                tlsFragment = tls.fragment?.method.orEmpty()
                tlsFragmentFallbackDelay = tls.fragment_fallback_delay.orEmpty()
                readTlsSpoof(tls)
                tls.ech?.let {
                    ech = it.enabled == true
                    echConfig = it.config?.joinToString("\n").orEmpty()
                    echQueryServerName = it.query_server_name.orEmpty()
                }
            }
        }
    }
}

private const val PEM_TYPE_CERTIFICATE = "CERTIFICATE"

internal fun certificateChainToPem(chain: ByteString): String = buildString {
    ASN1InputStream(chain.toByteArray()).use { input ->
        while (true) {
            val primitive = try {
                input.readObject()
            } catch (e: IOException) {
                throw IllegalArgumentException("invalid DER certificate", e)
            } ?: break
            require(primitive is ASN1Sequence) { "DER certificate is not an ASN.1 SEQUENCE" }
            val encoded = try {
                primitive.getEncoded(ASN1Encoding.DER)
            } catch (e: IOException) {
                throw IllegalArgumentException("invalid DER certificate", e)
            }
            append(encodePemBlock(PEM_TYPE_CERTIFICATE, encoded.toByteString()))
        }
    }
}

internal fun pemToCertificateChain(pem: String): ByteString {
    val certificates = decodePemBlocks(pem)
    require(certificates.isNotEmpty()) { "no PEM block in certificate" }
    val chain = Buffer()
    for (certificate in certificates) {
        chain.write(certificate)
    }
    return chain.readByteString()
}

private fun TrustTunnelTlsProfile?.toUtlsFingerprint(): String = when (this) {
    TrustTunnelTlsProfile.CHROME, TrustTunnelTlsProfile.CHROME_CANARY -> SingBoxConstants.FINGERPRINT_CHROME
    TrustTunnelTlsProfile.SAFARI -> SingBoxConstants.FINGERPRINT_SAFARI
    TrustTunnelTlsProfile.FIREFOX -> SingBoxConstants.FINGERPRINT_FIREFOX
    TrustTunnelTlsProfile.OKHTTP -> SingBoxConstants.FINGERPRINT_ANDROID
    TrustTunnelTlsProfile.OPENSSL, TrustTunnelTlsProfile.BORINGSSL, null -> ""
}

private fun String.toTlsProfile(): TrustTunnelTlsProfile? = when (this) {
    SingBoxConstants.FINGERPRINT_CHROME -> TrustTunnelTlsProfile.CHROME
    SingBoxConstants.FINGERPRINT_SAFARI -> TrustTunnelTlsProfile.SAFARI
    SingBoxConstants.FINGERPRINT_FIREFOX -> TrustTunnelTlsProfile.FIREFOX
    SingBoxConstants.FINGERPRINT_ANDROID -> TrustTunnelTlsProfile.OKHTTP
    else -> null
}
