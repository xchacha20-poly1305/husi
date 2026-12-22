package fr.husi.fmt.internal

import kotlinx.serialization.Serializable as KxsSerializable
import fr.husi.fmt.BeanConverters
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.io.readList
import kotlin.math.abs

@KxsSerializable
class ChainBean : InternalBean() {

    companion object {
        @JvmField
        val CREATOR = object : CREATOR<ChainBean>() {
            override fun newInstance(): ChainBean {
                return ChainBean()
            }

            override fun newArray(size: Int): Array<ChainBean?> {
                return arrayOfNulls(size)
            }
        }
    }

    @JvmField
    var proxies: List<Long> = emptyList()

    /**
     * Per-hop outbound reference parameters, aligned by index with [proxies].
     * Missing trailing entries default to [OutboundRefParameters.EMPTY].
     */
    var hopParameters: List<OutboundRefParameters> = emptyList()

    fun hopParametersAt(index: Int): OutboundRefParameters {
        return hopParameters.getOrElse(index) { OutboundRefParameters.EMPTY }
    }

    override fun displayName(): String {
        if (name.isEmpty()) {
            return "Chain ${abs(hashCode())}"
        }
        return name
    }

    override fun serialize(output: BinaryOutput) {
        output.writeInt(2)
        output.writeInt(proxies.size)
        for (proxy in proxies) {
            output.writeLong(proxy)
        }
        output.writeInt(proxies.size)
        for (index in proxies.indices) {
            hopParametersAt(index).serialize(output)
        }
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        if (version < 1) {
            val _ = input.readString()
            val _ = input.readInt()
        }
        val length = input.readInt()
        val proxies = ArrayList<Long>(length)
        for (i in 0 until length) {
            proxies.add(input.readLong())
        }
        this.proxies = proxies
        this.hopParameters = if (version >= 2) {
            input.readList(OutboundRefParameters::deserialize)
        } else {
            emptyList()
        }
    }

    override fun clone(): ChainBean {
        return BeanConverters.deserialize(ChainBean(), BeanConverters.serialize(this))
    }
}
