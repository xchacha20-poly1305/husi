package fr.husi.fmt.sstp

import fr.husi.fmt.AbstractBean
import fr.husi.fmt.TlsSpoofBean
import fr.husi.fmt.BeanConverters
import fr.husi.fmt.ValidateResult
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.ktx.listByLineOrComma
import fr.husi.resources.Res
import fr.husi.resources.warn_insecure
import kotlinx.serialization.Serializable as KxsSerializable

@KxsSerializable
class SSTPBean : AbstractBean(), TlsSpoofBean {

    companion object {
        const val DEFAULT_PORT = 443
        const val AUTH_EAP_TLS = "eap-tls"
        const val AUTH_PEAP = "peap"

        val AUTH_METHODS = listOf(
            "mschapv2",
            "eap-mschapv2",
            AUTH_PEAP,
            "mschap",
            "chap",
            "pap",
            AUTH_EAP_TLS,
            "eap-md5",
        )

        val EAP_METHODS = setOf(
            "eap-mschapv2",
            AUTH_PEAP,
            AUTH_EAP_TLS,
            "eap-md5",
        )

        val EAP_TLS_METHODS = setOf(
            AUTH_EAP_TLS,
            AUTH_PEAP,
        )

        fun parseAuthMethods(raw: String): List<String> = raw.listByLineOrComma()

        fun needsCredentials(authMethods: Collection<String>): Boolean =
            authMethods.isEmpty() || authMethods.any { it != AUTH_EAP_TLS }

        fun needsEapIdentity(authMethods: Collection<String>): Boolean =
            authMethods.isEmpty() || authMethods.any { it in EAP_METHODS }

        fun usesEapTls(authMethods: Collection<String>): Boolean =
            authMethods.any { it in EAP_TLS_METHODS }

        fun hasEapTlsFields(
            serverName: String,
            insecure: Boolean,
            certificate: String,
            clientCertificate: String,
            clientKey: String,
        ): Boolean {
            return insecure
                || serverName.isNotBlank()
                || certificate.isNotBlank()
                || clientCertificate.isNotBlank()
                || clientKey.isNotBlank()
        }

        @JvmField
        val CREATOR = object : CREATOR<SSTPBean>() {
            override fun newInstance(): SSTPBean {
                return SSTPBean()
            }

            override fun newArray(size: Int): Array<SSTPBean?> {
                return arrayOfNulls(size)
            }
        }
    }

    override val defaultPort get() = DEFAULT_PORT

    var congestionControl: String = ""
    var host: String = ""
    var mtu: Int = 0
    var authMethods: String = ""
    var username: String = ""
    var password: String = ""
    var identity: String = ""
    var mppe: Boolean = false
    var eapTlsServerName: String = ""
    var eapTlsInsecure: Boolean = false
    var eapTlsCertificate: String = ""
    var eapTlsClientCertificate: String = ""
    var eapTlsClientKey: String = ""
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
    override var tlsSpoof: String = ""
    override var tlsSpoofMethod: String = ""
    override var tlsSpoofTTL: Int = 0
    var ech: Boolean = false
    var echConfig: String = ""
    var echQueryServerName: String = ""
    var clientCert: String = ""
    var clientKey: String = ""

    fun parsedAuthMethods(): List<String> = parseAuthMethods(authMethods)

    fun hasEapTlsFields(): Boolean = hasEapTlsFields(
        serverName = eapTlsServerName,
        insecure = eapTlsInsecure,
        certificate = eapTlsCertificate,
        clientCertificate = eapTlsClientCertificate,
        clientKey = eapTlsClientKey,
    )

    fun shouldShowEapTls(): Boolean = usesEapTls(parsedAuthMethods()) || hasEapTlsFields()

    override fun initializeDefaultValues() {
        if (serverPort <= 0) {
            serverPort = DEFAULT_PORT
        }
        super.initializeDefaultValues()
        if (tlsFragmentFallbackDelay.isEmpty()) tlsFragmentFallbackDelay = "500ms"
    }

    override fun isInsecure(): ValidateResult {
        val result = super.isInsecure()
        if (shouldReturnFromInsecureCheck(result)) return result

        if (allowInsecure) return ValidateResult.Insecure(Res.string.warn_insecure)
        if (shouldShowEapTls() && eapTlsInsecure) {
            return ValidateResult.Insecure(Res.string.warn_insecure)
        }
        return ValidateResult.Secure.Continue
    }

    override fun serialize(output: BinaryOutput) {
        output.writeInt(2)
        super.serialize(output)
        output.writeString(host)
        output.writeInt(mtu)
        output.writeString(authMethods)
        output.writeString(username)
        output.writeString(password)
        output.writeString(identity)
        output.writeBoolean(mppe)
        output.writeString(eapTlsServerName)
        output.writeBoolean(eapTlsInsecure)
        output.writeString(eapTlsCertificate)
        output.writeString(eapTlsClientCertificate)
        output.writeString(eapTlsClientKey)
        output.writeString(serverName)
        output.writeString(alpn)
        output.writeString(certificates)
        output.writeString(certificateSha256)
        output.writeString(certPublicKeySha256)
        output.writeString(utlsFingerprint)
        output.writeBoolean(allowInsecure)
        output.writeBoolean(disableSNI)
        output.writeString(tlsFragment)
        output.writeString(tlsFragmentFallbackDelay)
        output.writeString(tlsSpoof)
        output.writeString(tlsSpoofMethod)
        output.writeBoolean(ech)
        output.writeString(echConfig)
        output.writeString(echQueryServerName)
        output.writeString(clientCert)
        output.writeString(clientKey)
        output.writeString(congestionControl)
        output.writeInt(tlsSpoofTTL)
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        super.deserialize(input)
        host = input.readString()
        mtu = input.readInt()
        authMethods = input.readString()
        username = input.readString()
        password = input.readString()
        identity = input.readString()
        mppe = input.readBoolean()
        eapTlsServerName = input.readString()
        eapTlsInsecure = input.readBoolean()
        eapTlsCertificate = input.readString()
        eapTlsClientCertificate = input.readString()
        eapTlsClientKey = input.readString()
        serverName = input.readString()
        alpn = input.readString()
        certificates = input.readString()
        certificateSha256 = input.readString()
        certPublicKeySha256 = input.readString()
        utlsFingerprint = input.readString()
        allowInsecure = input.readBoolean()
        disableSNI = input.readBoolean()
        tlsFragment = input.readString()
        tlsFragmentFallbackDelay = input.readString()
        tlsSpoof = input.readString()
        tlsSpoofMethod = input.readString()
        ech = input.readBoolean()
        echConfig = input.readString()
        echQueryServerName = input.readString()
        clientCert = input.readString()
        clientKey = input.readString()
        if (version >= 1) {
            congestionControl = input.readString()
        }
        if (version >= 2) {
            tlsSpoofTTL = input.readInt()
        }
    }

    override fun clone(): SSTPBean {
        return BeanConverters.deserialize(SSTPBean(), BeanConverters.serialize(this))
    }
}
