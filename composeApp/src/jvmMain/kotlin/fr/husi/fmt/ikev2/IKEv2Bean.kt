package fr.husi.fmt.ikev2

import fr.husi.fmt.AbstractBean
import fr.husi.fmt.BeanConverters
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import kotlinx.serialization.Serializable as KxsSerializable

@KxsSerializable
class IKEv2Bean : AbstractBean() {

    companion object {
        const val AUTH_PSK = 0
        const val AUTH_PASSWORD = 1
        const val AUTH_CERT = 2
        const val AUTH_EAP_TLS = 3

        const val DEFAULT_PORT = 500
        const val DEFAULT_NAT_TRAVERSAL_PORT = 4500

        const val TRANSPORT_AUTO = ""
        const val TRANSPORT_UDP = "udp"
        const val TRANSPORT_UDP_ENCAPSULATION = "udp_encapsulation"
        const val TRANSPORT_TCP = "tcp"

        const val POST_QUANTUM_OFF = ""
        const val POST_QUANTUM_PREFERRED = "preferred"
        const val POST_QUANTUM_REQUIRED = "required"

        @JvmField
        val CREATOR = object : CREATOR<IKEv2Bean>() {
            override fun newInstance(): IKEv2Bean {
                return IKEv2Bean()
            }

            override fun newArray(size: Int): Array<IKEv2Bean?> {
                return arrayOfNulls(size)
            }
        }
    }

    override val defaultPort get() = DEFAULT_PORT

    var congestionControl: String = ""
    var localId: String = ""
    var remoteId: String = ""
    var authType: Int = AUTH_PSK
    var preSharedKey: String = ""
    var username: String = ""
    var password: String = ""
    var certificate: String = ""
    var clientCertificate: String = ""
    var clientKey: String = ""
    var eapTlsIdentity: String = ""
    var eapTlsServerName: String = ""
    var eapTlsCertificate: String = ""
    var eapTlsClientCertificate: String = ""
    var eapTlsClientKey: String = ""
    var transport: String = TRANSPORT_AUTO
    var natTraversalPort: Int = 0
    var tcpFallback: Boolean = false
    var tcpFallbackPort: Int = 0
    var mtu: Int = 0
    var postQuantum: String = POST_QUANTUM_OFF

    override fun initializeDefaultValues() {
        if (serverPort <= 0) {
            serverPort = DEFAULT_PORT
        }
        super.initializeDefaultValues()
        if (authType !in AUTH_PSK..AUTH_EAP_TLS) {
            authType = AUTH_PSK
        }
    }

    override fun serialize(output: BinaryOutput) {
        output.writeInt(1)
        super.serialize(output)
        output.writeString(localId)
        output.writeString(remoteId)
        output.writeInt(authType)
        output.writeString(preSharedKey)
        output.writeString(username)
        output.writeString(password)
        output.writeString(certificate)
        output.writeString(clientCertificate)
        output.writeString(clientKey)
        output.writeString(eapTlsIdentity)
        output.writeString(eapTlsServerName)
        output.writeString(eapTlsCertificate)
        output.writeString(eapTlsClientCertificate)
        output.writeString(eapTlsClientKey)
        output.writeString(transport)
        output.writeInt(natTraversalPort)
        output.writeBoolean(tcpFallback)
        output.writeInt(tcpFallbackPort)
        output.writeInt(mtu)
        output.writeString(postQuantum)
        output.writeString(congestionControl)
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        super.deserialize(input)
        localId = input.readString()
        remoteId = input.readString()
        authType = input.readInt()
        preSharedKey = input.readString()
        username = input.readString()
        password = input.readString()
        certificate = input.readString()
        clientCertificate = input.readString()
        clientKey = input.readString()
        eapTlsIdentity = input.readString()
        eapTlsServerName = input.readString()
        eapTlsCertificate = input.readString()
        eapTlsClientCertificate = input.readString()
        eapTlsClientKey = input.readString()
        transport = input.readString()
        natTraversalPort = input.readInt()
        tcpFallback = input.readBoolean()
        tcpFallbackPort = input.readInt()
        mtu = input.readInt()
        postQuantum = input.readString()
        if (version >= 1) {
            congestionControl = input.readString()
        }
    }

    override fun clone(): IKEv2Bean {
        return BeanConverters.deserialize(IKEv2Bean(), BeanConverters.serialize(this))
    }
}
