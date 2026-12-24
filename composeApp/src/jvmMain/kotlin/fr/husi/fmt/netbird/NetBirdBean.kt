package fr.husi.fmt.netbird

import fr.husi.fmt.AbstractBean
import fr.husi.fmt.BeanConverters
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import kotlinx.serialization.Serializable

@Serializable
class NetBirdBean : AbstractBean() {
    var managementUrl: String = ""
    var setupKey: String = ""
    var hostname: String = ""
    var stateDirectory: String = ""
    var exitNode: String = ""

    override fun serialize(output: BinaryOutput) {
        output.writeInt(0)
        super.serialize(output)
        output.writeString(managementUrl)
        output.writeString(setupKey)
        output.writeString(hostname)
        output.writeString(stateDirectory)
        output.writeString(exitNode)
    }

    override fun deserialize(input: BinaryInput) {
        val _ = input.readInt()
        super.deserialize(input)
        managementUrl = input.readString()
        setupKey = input.readString()
        hostname = input.readString()
        stateDirectory = input.readString()
        exitNode = input.readString()
    }

    override fun displayName(): String = name.ifBlank {
        hostname.ifBlank { "NetBird" }
    }

    override fun displayAddress(): String = managementUrl

    override val canICMPing get() = false
    override val canTCPing get() = false

    override fun clone(): NetBirdBean = BeanConverters.deserialize(NetBirdBean(), BeanConverters.serialize(this))
}
