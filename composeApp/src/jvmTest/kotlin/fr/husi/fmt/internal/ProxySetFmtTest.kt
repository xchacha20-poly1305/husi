package fr.husi.fmt.internal

import fr.husi.fmt.FmtTestConstant
import fr.husi.fmt.SingBoxConstants
import fr.husi.fmt.SingBoxOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest

class ProxySetFmtTest {

    @Test
    fun `buildSingBoxOutboundProxySetBean should build selector outbound`() = runTest {
        val bean = ProxySetBean().apply {
            management = ProxySetBean.MANAGEMENT_SELECTOR
            interruptExistConnections = true
        }

        val outbounds = listOf("proxy-1", "proxy-2")
        val outbound = buildSingBoxOutboundProxySetBean(bean, outbounds)

        val selector = assertIs<SingBoxOptions.Outbound_SelectorOptions>(outbound)
        assertEquals(SingBoxConstants.TYPE_SELECTOR, selector.type)
        assertEquals(outbounds, selector.outbounds?.toList())
        assertEquals(true, selector.interrupt_exist_connections)
    }

    @Test
    fun `buildSingBoxOutboundProxySetBean should build urltest outbound`() = runTest {
        val bean = ProxySetBean().apply {
            management = ProxySetBean.MANAGEMENT_URLTEST
            testURL = FmtTestConstant.URLTEST_URL
            interval = "3m"
            testIdleTimeout = "10m"
            testTolerance = 50
            interruptExistConnections = false
        }

        val outbounds = listOf("proxy-1", "proxy-2", "proxy-3")
        val outbound = buildSingBoxOutboundProxySetBean(bean, outbounds)

        val urltest = assertIs<SingBoxOptions.Outbound_URLTestOptions>(outbound)
        assertEquals(SingBoxConstants.TYPE_URLTEST, urltest.type)
        assertEquals(outbounds, urltest.outbounds?.toList())
        assertEquals(FmtTestConstant.URLTEST_URL, urltest.url)
        assertEquals("3m", urltest.interval)
        assertEquals("10m", urltest.idle_timeout)
        assertEquals(50, urltest.tolerance)
    }

    @Test
    fun `buildSingBoxOutboundProxySetBean should build random outbound`() = runTest {
        val bean = ProxySetBean().apply {
            management = ProxySetBean.MANAGEMENT_BALANCER
            interval = "30s"
        }

        val outbounds = listOf("proxy-1", "proxy-2")
        val outbound = buildSingBoxOutboundProxySetBean(bean, outbounds)

        val random = assertIs<SingBoxOptions.Outbound_BalancerOptions>(outbound)
        assertEquals(SingBoxConstants.TYPE_BALANCER, random.type)
        assertEquals(outbounds, random.outbounds?.toList())
        assertEquals("30s", random.interval)
    }

}
