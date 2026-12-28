package fr.husi.fmt.anytls

import kotlinx.serialization.Serializable as KxsSerializable
import fr.husi.fmt.AbstractBean
import fr.husi.fmt.TlsSpoofBean
import fr.husi.fmt.BeanConverters
import fr.husi.fmt.ValidateResult
import fr.husi.fmt.migrateLegacyTlsFragment
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.resources.Res
import fr.husi.resources.warn_insecure

@KxsSerializable
class AnyTLSBean : AbstractBean(), TlsSpoofBean {

    companion object {
        @JvmField
        val CREATOR = object : CREATOR<AnyTLSBean>() {
            override fun newInstance(): AnyTLSBean {
                return AnyTLSBean()
            }

            override fun newArray(size: Int): Array<AnyTLSBean?> {
                return arrayOfNulls(size)
            }
        }
    }

    var password: String = ""
    var idleSessionCheckInterval: String = "30s"
    var idleSessionTimeout: String = "30s"
    var minIdleSession: Int = 0
    var disableReuse: Boolean = false // TODO: add it one day
    var clientMetadata: String = ""
    var serverName: String = ""
    var alpn: String = ""
    var certificates: String = ""
    var certificateSha256: String = ""
    var certPublicKeySha256: String = ""
    var utlsFingerprint: String = ""
    var allowInsecure: Boolean = false
    var disableSNI: Boolean = false
    var tlsFragment: String = ""
    var tlsFragmentFallbackDelay: String = "500ms"
    var ech: Boolean = false
    var echConfig: String = ""
    var echQueryServerName: String = ""
    var clientCert: String = ""
    var clientKey: String = ""
    override var tlsSpoof: String = ""
    override var tlsSpoofMethod: String = ""
    override var tlsSpoofTTL: Int = 0

    override fun initializeDefaultValues() {
        super.initializeDefaultValues()
        if (idleSessionCheckInterval.isEmpty()) idleSessionCheckInterval = "30s"
        if (idleSessionTimeout.isEmpty()) idleSessionTimeout = "30s"
        if (tlsFragmentFallbackDelay.isEmpty()) tlsFragmentFallbackDelay = "500ms"
    }

    override fun isInsecure(): ValidateResult {
        val result = super.isInsecure()
        if (shouldReturnFromInsecureCheck(result)) return result

        if (allowInsecure) return ValidateResult.Insecure(Res.string.warn_insecure)
        return ValidateResult.Secure.Continue
    }

    override fun serialize(output: BinaryOutput) {
        output.writeInt(12)

        // version 0
        super.serialize(output)
        output.writeString(password)
        output.writeString(serverName)
        output.writeString(alpn)
        output.writeString(certificates)
        output.writeString(utlsFingerprint)
        output.writeBoolean(allowInsecure)
        output.writeString(echConfig)

        // version 1
        output.writeString(idleSessionCheckInterval)
        output.writeString(idleSessionTimeout)
        output.writeInt(minIdleSession)

        // version 2
        output.writeBoolean(ech)

        // version 3 / 11
        output.writeString(tlsFragment)
        output.writeString(tlsFragmentFallbackDelay)

        // version 4
        output.writeBoolean(disableSNI)

        // version 5
        output.writeString(certPublicKeySha256)

        // version 6
        output.writeString(clientCert)
        output.writeString(clientKey)

        // version 7
        output.writeString(echQueryServerName)

        // version 8
        output.writeString(tlsSpoof)
        output.writeString(tlsSpoofMethod)

        // version 9
        output.writeBoolean(disableReuse)
        output.writeString(clientMetadata)

        // version 10
        output.writeString(certificateSha256)
        output.writeInt(tlsSpoofTTL)
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        super.deserialize(input)
        password = input.readString()
        serverName = input.readString()
        alpn = input.readString()
        certificates = input.readString()
        utlsFingerprint = input.readString()
        allowInsecure = input.readBoolean()
        echConfig = input.readString()

        if (version >= 1) {
            idleSessionCheckInterval = input.readString()
            idleSessionTimeout = input.readString()
            minIdleSession = input.readInt()
        }

        if (version >= 2) {
            ech = input.readBoolean()
        }

        if (version >= 11) {
            tlsFragment = input.readString()
            tlsFragmentFallbackDelay = input.readString()
        } else if (version >= 3) {
            val legacyFragment = input.readBoolean()
            tlsFragmentFallbackDelay = input.readString()
            val legacyRecordFragment = input.readBoolean()
            tlsFragment = migrateLegacyTlsFragment(legacyFragment, legacyRecordFragment)
        }

        if (version >= 4) {
            disableSNI = input.readBoolean()
        }

        if (version >= 5) {
            certPublicKeySha256 = input.readString()
        }

        if (version >= 6) {
            clientCert = input.readString()
            clientKey = input.readString()
        }

        if (version >= 7) {
            echQueryServerName = input.readString()
        }

        if (version >= 8) {
            tlsSpoof = input.readString()
            tlsSpoofMethod = input.readString()
        }

        if (version >= 9) {
            disableReuse = input.readBoolean()
            clientMetadata = input.readString()
        }

        if (version >= 10) {
            certificateSha256 = input.readString()
        }
        if (version >= 12) {
            tlsSpoofTTL = input.readInt()
        }
    }

    override fun clone(): AnyTLSBean {
        return BeanConverters.deserialize(AnyTLSBean(), BeanConverters.serialize(this))
    }

    override fun applyFeatureSettings(other: AbstractBean) {
        if (other !is AnyTLSBean) return
        other.allowInsecure = allowInsecure
        other.disableSNI = disableSNI
        other.utlsFingerprint = utlsFingerprint
        other.ech = ech
        other.echConfig = echConfig
        other.tlsFragment = tlsFragment
        other.tlsFragmentFallbackDelay = tlsFragmentFallbackDelay
        other.tlsSpoofTTL = tlsSpoofTTL
        other.idleSessionCheckInterval = idleSessionCheckInterval
        other.idleSessionTimeout = idleSessionTimeout
        other.minIdleSession = minIdleSession
        other.disableReuse = disableReuse
        other.clientMetadata = clientMetadata
    }

    override val defaultPort get() = 443
}
