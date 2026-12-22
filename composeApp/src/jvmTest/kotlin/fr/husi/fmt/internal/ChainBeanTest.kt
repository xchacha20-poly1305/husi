package fr.husi.fmt.internal

import fr.husi.fmt.BeanConverters
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.io.BinaryOutput
import kotlin.test.Test
import kotlin.test.assertEquals

class ChainBeanTest {

    @Test
    fun `serialize should round trip proxies and hopParameters`() {
        val bean = ChainBean().apply {
            name = "wg-chain"
            proxies = listOf(10L, 20L, 30L)
            hopParameters = listOf(
                OutboundRefParameters(peer = "jp"),
                OutboundRefParameters.EMPTY,
                OutboundRefParameters(exitNode = "us-exit"),
            )
        }

        val restored = BeanConverters.chainDeserialize(BeanConverters.serialize(bean))!!

        assertEquals(bean.name, restored.name)
        assertEquals(bean.proxies, restored.proxies)
        assertEquals(bean.hopParameters, restored.hopParameters)
        assertEquals(OutboundRefParameters(peer = "jp"), restored.hopParametersAt(0))
        assertEquals(OutboundRefParameters.EMPTY, restored.hopParametersAt(1))
        assertEquals(OutboundRefParameters(exitNode = "us-exit"), restored.hopParametersAt(2))
        assertEquals(OutboundRefParameters.EMPTY, restored.hopParametersAt(99))
    }

    @Test
    fun `deserialize should read legacy version 1 chain with empty hopParameters`() {
        val output = BinaryOutput()
        output.writeInt(1)
        output.writeInt(2)
        output.writeLong(10L)
        output.writeLong(20L)
        // AbstractBean extra metadata
        output.writeInt(4)
        output.writeString("legacy-chain")
        output.writeString("")
        output.writeString("")
        output.writeBoolean(false)
        output.writeBoolean(false)
        output.writeInt(0)
        output.writeInt(8)
        output.writeBoolean(false)
        output.writeInt(0)

        val restored = BeanConverters.chainDeserialize(output.toByteArray())!!

        assertEquals("legacy-chain", restored.name)
        assertEquals(listOf(10L, 20L), restored.proxies)
        assertEquals(emptyList(), restored.hopParameters)
        assertEquals(OutboundRefParameters.EMPTY, restored.hopParametersAt(0))
    }
}
