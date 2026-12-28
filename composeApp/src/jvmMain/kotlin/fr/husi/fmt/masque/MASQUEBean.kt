package fr.husi.fmt.masque

import fr.husi.fmt.AbstractBean
import fr.husi.fmt.TlsSpoofBean
import fr.husi.fmt.BeanConverters
import fr.husi.fmt.HttpVersion
import fr.husi.fmt.ValidateResult
import fr.husi.fmt.migrateLegacyTlsFragment
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.resources.Res
import fr.husi.resources.warn_insecure
import fr.husi.resources.warn_not_encrypted
import kotlinx.serialization.Serializable as KxsSerializable

@KxsSerializable
class MASQUEBean : AbstractBean(), TlsSpoofBean {

    companion object {
        const val DEFAULT_MTU = 1280

        @JvmField
        val CREATOR = object : CREATOR<MASQUEBean>() {
            override fun newInstance(): MASQUEBean {
                return MASQUEBean()
            }

            override fun newArray(size: Int): Array<MASQUEBean?> {
                return arrayOfNulls(size)
            }
        }
    }

    var congestionControl: String = ""
    var username: String = ""
    var password: String = ""
    var path: String = ""
    var headers: String = ""
    var httpVersion: Int = HttpVersion.HTTP_3
    var disableVersionFallback: Boolean = false
    var connectionRotationInterval: String = ""
    var enableTLS: Boolean = true
    var serverName: String = ""
    var alpn: String = ""
    var certificates: String = ""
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
    var localAddress: String = ""
    var warp: Boolean = false
    var mtu: Int = DEFAULT_MTU

    override fun initializeDefaultValues() {
        super.initializeDefaultValues()
        if (!HttpVersion.isValid(httpVersion)) {
            httpVersion = HttpVersion.HTTP_3
        }
        if (!enableTLS) {
            if (httpVersion > HttpVersion.HTTP_2) {
                httpVersion = HttpVersion.HTTP_2
            }
            warp = false
        }
        if (tlsFragmentFallbackDelay.isEmpty()) tlsFragmentFallbackDelay = "500ms"
    }

    override fun isInsecure(): ValidateResult {
        val result = super.isInsecure()
        if (shouldReturnFromInsecureCheck(result)) return result

        if (!enableTLS) return ValidateResult.Insecure(Res.string.warn_not_encrypted)
        if (allowInsecure) return ValidateResult.Insecure(Res.string.warn_insecure)
        return ValidateResult.Secure.Continue
    }

    override fun serialize(output: BinaryOutput) {
        output.writeInt(5)

        // version 0
        super.serialize(output)
        output.writeString(username)
        output.writeString(password)
        output.writeString(path)
        output.writeString(headers)
        output.writeInt(httpVersion)
        output.writeBoolean(disableVersionFallback)
        output.writeBoolean(enableTLS)
        output.writeString(serverName)
        output.writeString(alpn)
        output.writeString(certificates)
        output.writeString(certPublicKeySha256)
        output.writeString(utlsFingerprint)
        output.writeBoolean(allowInsecure)
        output.writeBoolean(disableSNI)
        output.writeString(tlsFragment)
        output.writeString(tlsFragmentFallbackDelay)
        output.writeBoolean(ech)
        output.writeString(echConfig)
        output.writeString(echQueryServerName)
        output.writeString(clientCert)
        output.writeString(clientKey)
        output.writeString(tlsSpoof)
        output.writeString(tlsSpoofMethod)
        output.writeInt(mtu)

        // version 1
        output.writeString(localAddress)
        output.writeBoolean(warp)

        // version 3
        output.writeString(connectionRotationInterval)

        // version 4
        output.writeString(congestionControl)
        output.writeInt(tlsSpoofTTL)
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        super.deserialize(input)
        username = input.readString()
        password = input.readString()
        path = input.readString()
        headers = input.readString()
        httpVersion = input.readInt()
        disableVersionFallback = input.readBoolean()
        enableTLS = input.readBoolean()
        serverName = input.readString()
        alpn = input.readString()
        certificates = input.readString()
        certPublicKeySha256 = input.readString()
        utlsFingerprint = input.readString()
        allowInsecure = input.readBoolean()
        disableSNI = input.readBoolean()
        if (version >= 2) {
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
        tlsSpoof = input.readString()
        tlsSpoofMethod = input.readString()
        mtu = input.readInt()

        if (version >= 1) {
            localAddress = input.readString()
            warp = input.readBoolean()
        }
        if (version >= 3) {
            connectionRotationInterval = input.readString()
        }
        if (version >= 4) {
            congestionControl = input.readString()
        }
        if (version >= 5) {
            tlsSpoofTTL = input.readInt()
        }
    }

    override fun clone(): MASQUEBean {
        return BeanConverters.deserialize(MASQUEBean(), BeanConverters.serialize(this))
    }

    override fun applyFeatureSettings(other: AbstractBean) {
        if (other !is MASQUEBean) return
        other.enableTLS = enableTLS
        other.httpVersion = httpVersion
        other.disableVersionFallback = disableVersionFallback
        other.connectionRotationInterval = connectionRotationInterval
        other.warp = warp
        other.mtu = mtu
        other.congestionControl = congestionControl
        other.allowInsecure = allowInsecure
        other.disableSNI = disableSNI
        other.utlsFingerprint = utlsFingerprint
        other.ech = ech
        other.echConfig = echConfig
        other.tlsFragment = tlsFragment
        other.tlsFragmentFallbackDelay = tlsFragmentFallbackDelay
        other.tlsSpoofTTL = tlsSpoofTTL
    }

    override val defaultPort get() = 443
}
