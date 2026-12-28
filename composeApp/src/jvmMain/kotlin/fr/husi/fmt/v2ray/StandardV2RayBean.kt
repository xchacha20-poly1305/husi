package fr.husi.fmt.v2ray

import fr.husi.fmt.AbstractBean
import fr.husi.fmt.TlsSpoofBean
import fr.husi.fmt.ValidateResult
import fr.husi.fmt.migrateLegacyTlsFragment
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.resources.Res
import fr.husi.resources.warn_insecure
import fr.husi.resources.warn_not_encrypted
import kotlinx.serialization.Serializable as KxsSerializable

@KxsSerializable
abstract class StandardV2RayBean : AbstractBean(), TlsSpoofBean {

    companion object {
        const val PACKET_ENCODING_NONE = 0
        const val PACKET_ENCODING_PACKETADDR = 1
        const val PACKET_ENCODING_XUDP = 2
    }

    var uuid: String = ""
    var encryption: String = ""

    // "V2Ray Transport" tcp/http/ws/quic/grpc/httpupgrade
    var v2rayTransport: String = ""
    var host: String = ""
    var path: String = ""
    var headers: String = ""
    var httpMethod: String = ""
    var security: String = ""
    var sni: String = ""
    var alpn: String = ""
    var utlsFingerprint: String = ""
    var allowInsecure: Boolean = false
    var disableSNI: Boolean = false
    var fragment: String = ""
    var fragmentFallbackDelay: String = "500ms"
    override var tlsSpoof: String = ""
    override var tlsSpoofMethod: String = ""
    override var tlsSpoofTTL: Int = 0
    var certificates: String = ""
    var certificateSha256: String = ""
    var certPublicKeySha256: String = ""
    var clientCert: String = ""
    var clientKey: String = ""
    var realityPublicKey: String = ""
    var realityShortID: String = ""
    var ech: Boolean = false
    var echConfig: String = ""
    var echQueryServerName: String = ""
    var wsMaxEarlyData: Int = 0
    var earlyDataHeaderName: String = ""
    var packetEncoding: Int = PACKET_ENCODING_NONE

    override fun initializeDefaultValues() {
        super.initializeDefaultValues()

        if (v2rayTransport == "tcp") v2rayTransport = ""
        if (v2rayTransport == "h2") v2rayTransport = "http"
        v2rayTransport = v2rayTransport.lowercase()

        if (fragmentFallbackDelay.isEmpty()) fragmentFallbackDelay = "500ms"
    }

    override fun serialize(output: BinaryOutput) {
        output.writeInt(16)
        super.serialize(output)

        output.writeString(uuid)
        output.writeString(encryption)
        when (this) {
            is VMessBean -> output.writeInt(alterId)
            is VLESSBean -> output.writeString(flow)
        }

        output.writeString(v2rayTransport)
        when (v2rayTransport) {
            "", "tcp", "quic" -> {}

            "ws" -> {
                output.writeString(host)
                output.writeString(path)
                output.writeInt(wsMaxEarlyData)
                output.writeString(earlyDataHeaderName)
                output.writeString(headers)
            }

            "http" -> {
                output.writeString(host)
                output.writeString(path)
                output.writeString(headers)
                output.writeString(httpMethod)
            }

            "grpc" -> {
                output.writeString(path)
                output.writeString(host)
                output.writeString(path)
                output.writeString(headers)
            }

            "httpupgrade" -> {
                output.writeString(host)
                output.writeString(path)
                output.writeString(headers)
            }
        }

        output.writeString(security)
        if (security == "tls") {
            output.writeString(sni)
            output.writeString(alpn)
            output.writeString(certificates)
            output.writeBoolean(allowInsecure)
            output.writeString(utlsFingerprint)
            output.writeString(realityPublicKey)
            output.writeString(realityShortID)
            output.writeBoolean(ech)
            output.writeString(echConfig)
            output.writeString(fragment)
            output.writeString(fragmentFallbackDelay)
            output.writeBoolean(disableSNI)

            output.writeString(certPublicKeySha256)
            output.writeString(clientCert)
            output.writeString(clientKey)
            output.writeString(echQueryServerName)
            output.writeString(tlsSpoof)
            output.writeString(tlsSpoofMethod)
            output.writeString(certificateSha256)
        }

        output.writeInt(packetEncoding)

        if (this is VMessBean) {
            output.writeBoolean(authenticatedLength)
        }
        output.writeInt(tlsSpoofTTL)
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        super.deserialize(input)
        uuid = input.readString()
        encryption = input.readString()
        if (this is VMessBean) {
            alterId = input.readInt()
        }
        if (version >= 9 && this is VLESSBean) {
            flow = input.readString()
        }

        v2rayTransport = input.readString()
        when (v2rayTransport) {
            "", "tcp" -> v2rayTransport = ""
        }
        when (v2rayTransport) {
            "", "quic" -> {}

            "ws" -> {
                host = input.readString()
                path = input.readString()
                wsMaxEarlyData = input.readInt()
                earlyDataHeaderName = input.readString()
                if (version >= 5) headers = input.readString()
            }

            "http" -> {
                host = input.readString()
                path = input.readString()
                if (version >= 5) headers = input.readString()
                if (version >= 14) httpMethod = input.readString()
            }

            "grpc" -> {
                path = input.readString()
                host = input.readString()
                path = input.readString()
                if (version >= 5) headers = input.readString()
            }

            "httpupgrade" -> {
                host = input.readString()
                path = input.readString()
                if (version >= 5) headers = input.readString()
            }
        }

        security = input.readString()
        if (security == "tls") {
            sni = input.readString()
            alpn = input.readString()
            certificates = input.readString()
            allowInsecure = input.readBoolean()
            utlsFingerprint = input.readString()
            if (version < 4 && utlsFingerprint.startsWith("chrome")) {
                utlsFingerprint = "chrome"
            }
            realityPublicKey = input.readString()
            realityShortID = input.readString()
            ech = input.readBoolean()
            echConfig = input.readString()

            if (version >= 15) {
                fragment = input.readString()
                fragmentFallbackDelay = input.readString()
            } else if (version >= 6) {
                val legacyFragment = input.readBoolean()
                fragmentFallbackDelay = input.readString()
                val legacyRecordFragment = input.readBoolean()
                fragment = migrateLegacyTlsFragment(legacyFragment, legacyRecordFragment)
            }

            if (version >= 7) {
                disableSNI = input.readBoolean()
            }

            if (version >= 8) {
                certPublicKeySha256 = input.readString()
            }

            if (version >= 10) {
                clientCert = input.readString()
                clientKey = input.readString()
            }

            if (version >= 11) {
                echQueryServerName = input.readString()
            }

            if (version >= 12) {
                tlsSpoof = input.readString()
                tlsSpoofMethod = input.readString()
            }

            if (version >= 13) {
                certificateSha256 = input.readString()
            }
        }

        packetEncoding = input.readInt()

        if (this is VMessBean) {
            if (version >= 1) authenticatedLength = input.readBoolean()
        }

        if (version < 3) {
            val _ = input.readInt()
            return
        }
        if (version >= 16) {
            tlsSpoofTTL = input.readInt()
        }
    }

    override fun applyFeatureSettings(other: AbstractBean) {
        if (other !is StandardV2RayBean) return
        other.allowInsecure = allowInsecure
        other.disableSNI = disableSNI
        other.utlsFingerprint = utlsFingerprint
        other.packetEncoding = packetEncoding
        other.ech = ech
        other.echConfig = echConfig
        other.fragment = fragment
        other.fragmentFallbackDelay = fragmentFallbackDelay
        other.tlsSpoofTTL = tlsSpoofTTL
    }

    protected fun validateTLSSettings(
        requireTLS: Boolean,
        warnAllowInsecure: Boolean,
    ): ValidateResult {
        if (requireTLS && !isTLS) return ValidateResult.Insecure(Res.string.warn_not_encrypted)
        if (warnAllowInsecure && allowInsecure) return ValidateResult.Insecure(Res.string.warn_insecure)
        return ValidateResult.Secure.Continue
    }

    override val canTCPing get() = v2rayTransport != "quic"

    val isTLS get() = security == "tls"
}
