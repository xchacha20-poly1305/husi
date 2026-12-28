package fr.husi.fmt.wireguard

import kotlinx.serialization.Serializable as KxsSerializable
import fr.husi.fmt.AbstractBean
import fr.husi.fmt.BeanConverters
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.ktx.joinAddress
import fr.husi.ktx.unwrapIPV6Host

const val DEFAULT_WIREGUARD_PORT = 51820

@KxsSerializable
data class WireGuardPeer(
    var address: String = "",
    var port: Int = DEFAULT_WIREGUARD_PORT,
    var publicKey: String = "",
    var preSharedKey: String = "",
    var reserved: String = "",
    var persistentKeepaliveInterval: Int = 0,
    var tag: String = "",
) {
    fun displayAddress(): String {
        return if (address.isNotBlank()) joinAddress(address, port) else ""
    }
}

@KxsSerializable
class WireGuardBean : AbstractBean() {

    companion object {
        private const val DEFAULT_MTU = 1420
        private const val FALLBACK_SERVER_ADDRESS = "127.0.0.1"

        @JvmField
        val CREATOR = object : CREATOR<WireGuardBean>() {
            override fun newInstance(): WireGuardBean {
                return WireGuardBean()
            }

            override fun newArray(size: Int): Array<WireGuardBean?> {
                return arrayOfNulls(size)
            }
        }
    }

    var congestionControl: String = ""
    var localAddress: String = ""
    var privateKey: String = ""
    var mtu: Int = DEFAULT_MTU

    /**
     * Enable listen if it > 0
     */
    var listenPort: Int = 0
    var peers: MutableList<WireGuardPeer> = mutableListOf()

    override fun displayAddress(): String {
        return when (peers.size) {
            0 -> ""
            1 -> peers.first().displayAddress()
            else -> "${peers.size} peers"
        }
    }

    override val canICMPing get() = peers.size == 1 && peers.first().address.isNotBlank()

    override fun initializeDefaultValues() {
        for (peer in peers) {
            if (peer.address.startsWith("[") && peer.address.endsWith("]")) {
                peer.address = peer.address.unwrapIPV6Host()
            }
            if (peer.port !in 1..65535) {
                peer.port = defaultPort
            }
        }
        val singlePeer = peers.singleOrNull()
        if (singlePeer != null) {
            serverAddress = singlePeer.address
            serverPort = singlePeer.port
        } else {
            serverAddress = FALLBACK_SERVER_ADDRESS
            serverPort = defaultPort
        }
        super.initializeDefaultValues()
        if (mtu !in 1000..65535) mtu = DEFAULT_MTU
    }

    override fun serialize(output: BinaryOutput) {
        output.writeInt(5)
        super.serialize(output)
        output.writeString(localAddress)
        output.writeString(privateKey)
        output.writeInt(mtu)
        output.writeInt(listenPort)
        output.writeInt(peers.size)
        for (peer in peers) {
            output.writeString(peer.address)
            output.writeInt(peer.port)
            output.writeString(peer.publicKey)
            output.writeString(peer.preSharedKey)
            output.writeString(peer.reserved)
            output.writeInt(peer.persistentKeepaliveInterval)
            output.writeString(peer.tag)
        }
        output.writeString(congestionControl)
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        super.deserialize(input)
        if (version >= 3) {
            localAddress = input.readString()
            privateKey = input.readString()
            mtu = input.readInt()
            listenPort = input.readInt()
            val peerCount = input.readInt()
            peers = MutableList(peerCount) {
                WireGuardPeer(
                    address = input.readString(),
                    port = input.readInt(),
                    publicKey = input.readString(),
                    preSharedKey = input.readString(),
                    reserved = input.readString(),
                    persistentKeepaliveInterval = input.readInt(),
                    tag = if (version >= 4) {
                        input.readString()
                    } else {
                        ""
                    },
                )
            }
        } else {
            localAddress = input.readString()
            privateKey = input.readString()
            val legacyPublicKey = input.readString()
            val legacyPreSharedKey = input.readString()
            mtu = input.readInt()
            val legacyReserved = input.readString()
            if (version >= 1) {
                listenPort = input.readInt()
            }
            val legacyKeepalive = if (version >= 2) {
                input.readInt()
            } else {
                0
            }
            peers = mutableListOf(
                WireGuardPeer(
                    address = serverAddress,
                    port = serverPort,
                    publicKey = legacyPublicKey,
                    preSharedKey = legacyPreSharedKey,
                    reserved = legacyReserved,
                    persistentKeepaliveInterval = legacyKeepalive,
                ),
            )
        }
        if (version >= 5) {
            congestionControl = input.readString()
        }
    }

    override val canTCPing = false

    override fun clone(): WireGuardBean {
        return BeanConverters.deserialize(WireGuardBean(), BeanConverters.serialize(this))
    }

    override val defaultPort = DEFAULT_WIREGUARD_PORT
}
