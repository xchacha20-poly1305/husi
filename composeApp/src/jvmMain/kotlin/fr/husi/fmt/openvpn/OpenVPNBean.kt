package fr.husi.fmt.openvpn

import fr.husi.fmt.AbstractBean
import fr.husi.fmt.BeanConverters
import kotlinx.serialization.Serializable as KxsSerializable
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput

@KxsSerializable
class OpenVPNBean : AbstractBean() {

    var congestionControl: String = ""
    var network: String = "udp"
    var username: String = ""
    var password: String = ""
    var cipher: String = ""
    var serverName: String = ""
    var certificate: String = ""
    var clientCertificate: String = ""
    var clientKey: String = ""
    var serverNameType: String = ""
    var peerFingerprint: String = ""
    var remoteCertificateKU: String = ""
    var remoteCertificateEKU: String = ""
    var controlWrapType: String = ""
    var controlWrapKey: String = ""
    var controlWrapDirection: String = ""
    var dataCiphers: String = ""
    var auth: String = ""
    var compression: String = ""
    var redirectGateway: Boolean = false
    var mtu: Int = 1500

    override fun serialize(output: BinaryOutput) {
        output.writeInt(2)
        super.serialize(output)
        output.writeString(network)
        output.writeString(username)
        output.writeString(password)
        output.writeString(serverName)
        output.writeString(certificate)
        output.writeString(clientCertificate)
        output.writeString(clientKey)
        output.writeString(controlWrapType)
        output.writeString(controlWrapKey)
        output.writeString(controlWrapDirection)
        output.writeString(dataCiphers)
        output.writeString(auth)
        output.writeString(compression)
        output.writeBoolean(redirectGateway)
        output.writeInt(mtu)
        output.writeString(serverNameType)
        output.writeString(peerFingerprint)
        output.writeString(remoteCertificateKU)
        output.writeString(remoteCertificateEKU)

        // version 1
        output.writeString(cipher)

        // version 2
        output.writeString(congestionControl)
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        super.deserialize(input)
        network = input.readString().orEmpty()
        username = input.readString().orEmpty()
        password = input.readString().orEmpty()
        serverName = input.readString().orEmpty()
        certificate = input.readString().orEmpty()
        clientCertificate = input.readString().orEmpty()
        clientKey = input.readString().orEmpty()
        controlWrapType = input.readString().orEmpty()
        controlWrapKey = input.readString().orEmpty()
        controlWrapDirection = input.readString().orEmpty()
        dataCiphers = input.readString().orEmpty()
        auth = input.readString().orEmpty()
        compression = input.readString().orEmpty()
        redirectGateway = input.readBoolean()
        mtu = input.readInt()
        serverNameType = input.readString().orEmpty()
        peerFingerprint = input.readString().orEmpty()
        remoteCertificateKU = input.readString().orEmpty()
        remoteCertificateEKU = input.readString().orEmpty()

        if (version >= 1) {
            cipher = input.readString().orEmpty()
        }
        if (version >= 2) {
            congestionControl = input.readString()
        }
    }

    override fun initializeDefaultValues() {
        super.initializeDefaultValues()
        if (network !in setOf("tcp", "udp")) network = "udp"
    }

    override fun clone() = BeanConverters.deserialize(OpenVPNBean(), BeanConverters.serialize(this))

    override val defaultPort get() = 1194
}
