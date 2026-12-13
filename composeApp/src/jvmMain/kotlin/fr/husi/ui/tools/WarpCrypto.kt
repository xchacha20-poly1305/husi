package fr.husi.ui.tools

import fr.husi.ktx.b64Decode
import fr.husi.ktx.b64EncodeOneLine
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.decodePemBlocks
import fr.husi.ktx.encodePemBlock
import fr.husi.ktx.isIPv4
import fr.husi.ktx.isIPv6
import fr.husi.ktx.isIpAddress
import fr.husi.ktx.joinAddress
import fr.husi.ktx.splitAddress
import fr.husi.ktx.toPortOrNull
import fr.husi.ktx.unwrapIPV6Host
import okio.ByteString.Companion.toByteString
import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.ASN1Encoding
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.DERBitString
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.asn1.x509.Time
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator
import org.bouncycastle.asn1.x9.X9ObjectIdentifiers
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import java.math.BigInteger
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

internal data class WireGuardKeyPair(
    val privateKey: String,
    val publicKey: String,
)

internal data class MasqueKeyPair(
    val privateKeyPem: String,
    val publicKeyBase64: String,
    val clientCertPem: String,
)

internal data class WarpEndpointAddress(
    val host: String,
    val port: Int,
    val addressBytes: ByteArray? = null,
) {
    fun format(): String = joinAddress(host, port)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as WarpEndpointAddress

        if (port != other.port) return false
        if (host != other.host) return false
        if (!addressBytes.contentEquals(other.addressBytes)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = port
        result = 31 * result + host.hashCode()
        result = 31 * result + (addressBytes?.contentHashCode() ?: 0)
        return result
    }
}

internal object WarpCrypto {

    private const val WIREGUARD_KEY_SIZE = 32
    private const val EC_CURVE_P256 = "secp256r1"
    private const val ECDSA_WITH_SHA256 = "SHA256withECDSA"
    private const val PEM_TYPE_PRIVATE_KEY = "PRIVATE KEY"
    private const val PEM_TYPE_CERTIFICATE = "CERTIFICATE"
    private val WARP_CERT_BACKDATE = 5.minutes
    private val WARP_CERT_LIFETIME = 3650.days

    private val secureRandom = SecureRandom()

    fun generateWireGuardKeyPair(): WireGuardKeyPair {
        val privateBytes = ByteArray(WIREGUARD_KEY_SIZE)
        secureRandom.nextBytes(privateBytes)
        // Clamp per RFC 7748 / WireGuard specification.
        privateBytes[0] = (privateBytes[0].toInt() and 248).toByte()
        privateBytes[31] = ((privateBytes[31].toInt() and 127) or 64).toByte()
        val publicBytes = X25519PrivateKeyParameters(privateBytes, 0)
            .generatePublicKey()
            .encoded
        return WireGuardKeyPair(
            privateKey = privateBytes.b64EncodeOneLine(),
            publicKey = publicBytes.b64EncodeOneLine(),
        )
    }

    fun generateMasqueKeyPair(nowMillis: Long = System.currentTimeMillis()): MasqueKeyPair {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec(EC_CURVE_P256), secureRandom)
        val keyPair = generator.generateKeyPair()
        val privateDer = keyPair.private.encoded
        val publicDer = keyPair.public.encoded
        val certDer = buildSelfSignedCertificateDer(
            publicKeyInfo = SubjectPublicKeyInfo.getInstance(publicDer),
            privateKey = keyPair.private,
            nowMillis = nowMillis,
        )
        return MasqueKeyPair(
            privateKeyPem = encodePemBlock(PEM_TYPE_PRIVATE_KEY, privateDer.toByteString()).trimEnd(),
            publicKeyBase64 = publicDer.b64EncodeOneLine(),
            clientCertPem = encodePemBlock(PEM_TYPE_CERTIFICATE, certDer.toByteString()).trimEnd(),
        )
    }

    fun generateSerialHex(): String {
        val bytes = ByteArray(8)
        secureRandom.nextBytes(bytes)
        return bytes.toHexString()
    }

    fun peerPublicKeySha256Base64(input: String): String {
        val trimmed = input.trim()
        require(trimmed.isNotEmpty()) { "Empty WARP peer public key" }
        val der = if (trimmed.startsWith("-----BEGIN ")) {
            val blocks = decodePemBlocks(trimmed)
            require(blocks.size == 1) { "Invalid PEM peer public key" }
            blocks.single().toByteArray()
        } else {
            runCatching { trimmed.b64Decode() }
                .getOrElse { throw IllegalArgumentException("Invalid base64 peer public key", it) }
        }
        val spki = runCatching { SubjectPublicKeyInfo.getInstance(der) }
            .getOrElse { throw IllegalArgumentException("Invalid PKIX peer public key", it) }
        return spki.getEncoded(ASN1Encoding.DER).toByteString().sha256().base64()
    }

    fun validateWireGuardKey(input: String): String {
        val decoded = runCatching { input.trim().b64Decode() }
            .getOrElse { throw IllegalArgumentException("Invalid WireGuard key", it) }
        require(decoded.size == WIREGUARD_KEY_SIZE && decoded.any { it != 0.toByte() }) {
            "Invalid WireGuard key"
        }
        return decoded.b64EncodeOneLine()
    }

    fun validateClientIdReserved(rawClientId: String): String {
        val trimmed = rawClientId.blankAsNull() ?: return ""
        val decoded = runCatching { trimmed.b64Decode() }
            .getOrElse { throw IllegalArgumentException("Invalid client_id in WARP WireGuard response", it) }
        require(decoded.size == 3) { "Invalid client_id in WARP WireGuard response" }
        return decoded.b64EncodeOneLine()
    }

    fun parseEndpointAddress(
        raw: String,
        wantIpv6: Boolean,
        defaultPort: Int,
    ): WarpEndpointAddress {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Empty endpoint address" }

        val split = splitAddress(trimmed)
        val hostPart = split?.host ?: trimmed.unwrapIPV6Host()
        val port = split?.port?.let { rawPort ->
            if (rawPort == "0") {
                defaultPort
            } else {
                rawPort.toPortOrNull()
                    ?: throw IllegalArgumentException("Invalid endpoint port: $rawPort")
            }
        } ?: defaultPort

        require(!hostPart.contains('%')) { "Invalid IP endpoint: $raw" }
        require(
            if (wantIpv6) {
                hostPart.isIPv6()
            } else {
                hostPart.isIPv4()
            },
        ) {
            if (wantIpv6) {
                "Expected IPv6 endpoint: $raw"
            } else {
                "Expected IPv4 endpoint: $raw"
            }
        }
        val address = InetAddress.getByName(hostPart)
        require(!address.isAnyLocalAddress) { "Invalid IP endpoint: $raw" }
        return WarpEndpointAddress(
            host = address.hostAddress!!,
            port = port,
            addressBytes = address.address,
        )
    }

    fun parseEndpointHost(raw: String, defaultPort: Int): WarpEndpointAddress {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Empty endpoint host" }
        val split = splitAddress(trimmed)
        val host = split?.host ?: trimmed
        val port = split?.port?.let { rawPort ->
            if (rawPort == "0") {
                defaultPort
            } else {
                rawPort.toPortOrNull()
                    ?: throw IllegalArgumentException("Invalid endpoint port: $rawPort")
            }
        } ?: defaultPort
        require(host.isNotEmpty() && ':' !in host && '[' !in host && ']' !in host && !host.isIpAddress()) {
            "Invalid endpoint hostname: $raw"
        }
        return WarpEndpointAddress(host = host, port = port)
    }

    fun parseInterfaceAddresses(v4: String?, v6: String?): List<String> = buildList {
        v4.blankAsNull()?.trim()?.let { rawV4 ->
            require(rawV4.isIPv4()) { "Invalid IPv4 interface address in API response" }
            val address = InetAddress.getByName(rawV4)
            require(address is Inet4Address && !address.isAnyLocalAddress) {
                "Invalid IPv4 interface address in API response"
            }
            add("${address.hostAddress}/32")
        }
        v6.blankAsNull()?.trim()?.let { rawV6 ->
            require(!rawV6.contains('%') && rawV6.isIPv6()) {
                "Invalid IPv6 interface address in API response"
            }
            val address = InetAddress.getByName(rawV6)
            require(address is Inet6Address && !address.isAnyLocalAddress) {
                "Invalid IPv6 interface address in API response"
            }
            add("${address.hostAddress}/128")
        }
        require(isNotEmpty()) { "API response missing interface IPv4/IPv6 addresses" }
    }

    private fun buildSelfSignedCertificateDer(
        publicKeyInfo: SubjectPublicKeyInfo,
        privateKey: PrivateKey,
        nowMillis: Long,
    ): ByteArray {
        val signatureAlgorithm = AlgorithmIdentifier(X9ObjectIdentifiers.ecdsa_with_SHA256)
        val subject = X500Name("CN=WARP")
        val tbsGenerator = V3TBSCertificateGenerator()
        tbsGenerator.setSerialNumber(ASN1Integer(BigInteger.ONE))
        tbsGenerator.setSignature(signatureAlgorithm)
        tbsGenerator.setIssuer(subject)
        tbsGenerator.setSubject(subject)
        tbsGenerator.setStartDate(Time(Date(nowMillis - WARP_CERT_BACKDATE.inWholeMilliseconds)))
        tbsGenerator.setEndDate(Time(Date(nowMillis + WARP_CERT_LIFETIME.inWholeMilliseconds)))
        tbsGenerator.setSubjectPublicKeyInfo(publicKeyInfo)
        val tbsCertificate = tbsGenerator.generateTBSCertificate()
        val tbsDer = tbsCertificate.getEncoded(ASN1Encoding.DER)

        val signer = Signature.getInstance(ECDSA_WITH_SHA256)
        signer.initSign(privateKey, secureRandom)
        signer.update(tbsDer)

        val certificateVector = ASN1EncodableVector()
        certificateVector.add(tbsCertificate)
        certificateVector.add(signatureAlgorithm)
        certificateVector.add(DERBitString(signer.sign()))
        return DERSequence(certificateVector).getEncoded(ASN1Encoding.DER)
    }
}
