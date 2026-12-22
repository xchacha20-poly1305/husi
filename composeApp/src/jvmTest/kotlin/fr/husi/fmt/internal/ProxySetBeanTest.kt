package fr.husi.fmt.internal

import fr.husi.fmt.BeanConverters
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.io.BinaryOutput
import kotlin.test.Test
import kotlin.test.assertEquals

class ProxySetBeanTest {

    @Test
    fun `serialize should round trip every provider`() {
        val bean = ProxySetBean().apply {
            name = "set"
            management = ProxySetBean.MANAGEMENT_URLTEST
            interruptExistConnections = true
            testTolerance = 42
            providers = listOf(
                ProxySetBean.Provider.Single(7L),
                ProxySetBean.Provider.Single(8L, OutboundRefParameters(peer = "jp")),
                ProxySetBean.Provider.Group(9L, "^premium"),
                ProxySetBean.Provider.Single(11L, OutboundRefParameters(exitNode = "us-exit")),
                ProxySetBean.Provider.Members(13L),
            )
        }

        val restored = BeanConverters.proxySetDeserialize(BeanConverters.serialize(bean))!!

        assertEquals(bean.providers, restored.providers)
        assertEquals(bean.name, restored.name)
        assertEquals(bean.management, restored.management)
        assertEquals(bean.testTolerance, restored.testTolerance)
    }

    @Test
    fun `deserialize should read version 2 providers without outbound parameters`() {
        val bytes = legacyProxySetBytes(version = 2) { buffer ->
            buffer.writeInt(3)
            buffer.writeByte(ProxySetBean.Provider.TYPE_SINGLE)
            buffer.writeLong(7L)
            buffer.writeByte(ProxySetBean.Provider.TYPE_GROUP)
            buffer.writeLong(9L)
            buffer.writeString("^hk")
            buffer.writeByte(ProxySetBean.Provider.TYPE_MEMBERS)
            buffer.writeLong(11L)
        }

        val bean = BeanConverters.proxySetDeserialize(bytes)!!

        assertEquals(
            listOf(
                ProxySetBean.Provider.Single(7L),
                ProxySetBean.Provider.Group(9L, "^hk"),
                ProxySetBean.Provider.Members(11L),
            ),
            bean.providers,
        )
    }

    @Test
    fun `deserialize should migrate a legacy list proxy set`() {
        val bytes = legacyProxySetBytes(version = 0) {
            it.writeInt(0)
            it.writeInt(2)
            it.writeLong(3L)
            it.writeLong(5L)
        }

        val bean = BeanConverters.proxySetDeserialize(bytes)!!

        assertEquals(
            listOf(ProxySetBean.Provider.Single(3L), ProxySetBean.Provider.Single(5L)),
            bean.providers,
        )
    }

    @Test
    fun `deserialize should migrate a legacy group proxy set`() {
        val bytes = legacyProxySetBytes(version = 1) {
            it.writeInt(1)
            it.writeLong(13L)
            it.writeString("^keep")
        }

        val bean = BeanConverters.proxySetDeserialize(bytes)!!

        assertEquals(listOf(ProxySetBean.Provider.Group(13L, "^keep")), bean.providers)
    }

    /** Writes what [ProxySetBean.serialize] used to emit, plus the shared bean tail. */
    private fun legacyProxySetBytes(
        version: Int,
        writeMembers: (BinaryOutput) -> Unit,
    ): ByteArray {
        val buffer = BinaryOutput()

        buffer.writeInt(version)
        buffer.writeInt(ProxySetBean.MANAGEMENT_SELECTOR)
        buffer.writeBoolean(false)
        buffer.writeString("https://example.org")
        buffer.writeString("3m")
        buffer.writeString("3m")
        buffer.writeInt(50)
        writeMembers(buffer)

        buffer.writeInt(4)
        buffer.writeString("legacy")
        buffer.writeString("")
        buffer.writeString("")
        buffer.writeBoolean(false)
        buffer.writeBoolean(false)
        buffer.writeInt(0)
        buffer.writeInt(0)
        buffer.writeBoolean(false)
        buffer.writeInt(0)

        return buffer.toByteArray()
    }
}
