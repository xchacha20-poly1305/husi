package fr.husi.fmt.trusttunnel

import kotlinx.serialization.Serializable as KxsSerializable
import fr.husi.fmt.AbstractBean
import fr.husi.fmt.TlsSpoofBean
import fr.husi.fmt.BeanConverters
import fr.husi.fmt.migrateDeletedCongestionControl
import fr.husi.fmt.migrateLegacyTlsFragment
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput

@KxsSerializable
class TrustTunnelBean : AbstractBean(), TlsSpoofBean {
    companion object {
        @JvmField
        val CREATOR = object : CREATOR<TrustTunnelBean>() {
            override fun newInstance(): TrustTunnelBean {
                return TrustTunnelBean()
            }

            override fun newArray(size: Int): Array<TrustTunnelBean?> {
                return arrayOfNulls(size)
            }
        }
    }

    var username: String = ""
    var password: String = ""
    var healthCheck: Boolean = false

    var quic: Boolean = false
    var quicCongestionControl: String = "bbr"

    var serverName: String = ""
    var alpn: String = ""
    var certificates: String = ""
    var certificateSha256: String = ""
    var certPublicKeySha256: String = ""
    var utlsFingerprint: String = ""
    var allowInsecure: Boolean = false
    var tlsFragment: String = ""
    var tlsFragmentFallbackDelay: String = ""
    var ech: Boolean = false
    var echConfig: String = ""
    var echQueryServerName: String = ""
    var clientCert: String = ""
    var clientKey: String = ""
    override var tlsSpoof: String = ""
    override var tlsSpoofMethod: String = ""
    override var tlsSpoofTTL: Int = 0

    override fun serialize(output: BinaryOutput) {
        output.writeInt(4)
        super.serialize(output)
        output.writeString(username)
        output.writeString(password)
        output.writeBoolean(healthCheck)
        output.writeBoolean(quic)
        output.writeString(quicCongestionControl)
        output.writeString(serverName)
        output.writeString(alpn)
        output.writeString(certificates)
        output.writeString(certPublicKeySha256)
        output.writeString(utlsFingerprint)
        output.writeBoolean(allowInsecure)
        output.writeString(tlsFragment)
        output.writeString(tlsFragmentFallbackDelay)
        output.writeBoolean(ech)
        output.writeString(echConfig)
        output.writeString(echQueryServerName)
        output.writeString(clientCert)
        output.writeString(clientKey)

        // version 1
        output.writeString(tlsSpoof)
        output.writeString(tlsSpoofMethod)

        // version 2
        output.writeString(certificateSha256)
        output.writeInt(tlsSpoofTTL)
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        super.deserialize(input)
        username = input.readString()
        password = input.readString()
        healthCheck = input.readBoolean()
        quic = input.readBoolean()
        quicCongestionControl = migrateDeletedCongestionControl(input.readString())
        serverName = input.readString()
        alpn = input.readString()
        certificates = input.readString()
        certPublicKeySha256 = input.readString()
        utlsFingerprint = input.readString()
        allowInsecure = input.readBoolean()
        if (version >= 3) {
            tlsFragment = input.readString()
            tlsFragmentFallbackDelay = input.readString()
        } else {
            val legacyFragment = input.readBoolean()
            tlsFragmentFallbackDelay = input.readString()
            val legacyRecordFragment = input.readBoolean()
            tlsFragment = migrateLegacyTlsFragment(legacyFragment, legacyRecordFragment)
        }
        ech = input.readBoolean()
        echConfig = input.readString()
        echQueryServerName = input.readString()
        clientCert = input.readString()
        clientKey = input.readString()

        if (version >= 1) {
            tlsSpoof = input.readString()
            tlsSpoofMethod = input.readString()
        }

        if (version >= 2) {
            certificateSha256 = input.readString()
        }
        if (version >= 4) {
            tlsSpoofTTL = input.readInt()
        }
    }

    override fun clone(): TrustTunnelBean {
        return BeanConverters.deserialize(TrustTunnelBean(), BeanConverters.serialize(this))
    }

    override fun applyFeatureSettings(other: AbstractBean) {
        if (other !is TrustTunnelBean) return
        other.allowInsecure = allowInsecure
        other.utlsFingerprint = utlsFingerprint
        other.ech = ech
        other.echConfig = echConfig
        other.tlsFragment = tlsFragment
        other.tlsFragmentFallbackDelay = tlsFragmentFallbackDelay
        other.tlsSpoofTTL = tlsSpoofTTL
        other.healthCheck = healthCheck
        other.quicCongestionControl = quicCongestionControl
    }

    override val defaultPort get() = 443
}
