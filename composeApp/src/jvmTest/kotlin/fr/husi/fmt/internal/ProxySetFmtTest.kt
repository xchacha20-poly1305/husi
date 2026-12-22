package fr.husi.fmt.internal

import fr.husi.database.DataStore
import fr.husi.database.ProxyEntity
import fr.husi.database.ProxyGroup
import fr.husi.database.SagerDatabase
import fr.husi.database.preference.reset
import fr.husi.fmt.FmtTestConstant
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.fmt.singbox.OutboundReference
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.fmt.tailscale.TailscaleBean
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.ktx.applyDefaultValues
import fr.husi.test.HusiKoinTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest

class ProxySetFmtTest : HusiKoinTest() {

    override suspend fun postStartKoin() {
        DataStore.configurationStore.reset()
        SagerDatabase.proxyDao.reset()
        SagerDatabase.groupDao.reset()
    }

    @Test
    fun `buildSingBoxOutboundProxySetBean should build selector outbound`() = runTest {
        val bean = ProxySetBean().apply {
            management = ProxySetBean.MANAGEMENT_SELECTOR
            interruptExistConnections = true
        }

        val outbounds = listOf(
            OutboundReference("proxy-1"),
            OutboundReference.of("wg", OutboundRefParameters(peer = "jp")),
        )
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

        val outbounds = listOf(
            OutboundReference("proxy-1"),
            OutboundReference.of("ts", OutboundRefParameters(exitNode = "us-exit")),
            OutboundReference("proxy-3"),
        )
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
    fun `buildSingBoxOutboundProxySetBean should build balancer outbound`() = runTest {
        val bean = ProxySetBean().apply {
            management = ProxySetBean.MANAGEMENT_BALANCER
            interval = "30s"
        }

        val outbounds = listOf(
            OutboundReference("proxy-1"),
            OutboundReference.of("wg", OutboundRefParameters(peer = "jp")),
        )
        val outbound = buildSingBoxOutboundProxySetBean(bean, outbounds)

        val balancer = assertIs<SingBoxOptions.Outbound_BalancerOptions>(outbound)
        assertEquals(SingBoxConstants.TYPE_BALANCER, balancer.type)
        assertEquals(outbounds, balancer.outbounds?.toList())
        assertEquals("30s", balancer.interval)
    }

    @Test
    fun `resolveMemberReferences preserves distinct parameters and propagates through Members`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)

            val wg = createWireGuard(group.id, "wg", listOf("p0", "p1", "p2"))
            val ts = createTailscale(group.id, "ts")
            val socks = createSocks(group.id, "socks")

            val innerSet = ProxyEntity(groupId = group.id).putBean(
                ProxySetBean().apply {
                    name = "inner"
                    providers = listOf(
                        ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "p1")),
                        ProxySetBean.Provider.Single(ts.id, OutboundRefParameters(exitNode = "us")),
                        ProxySetBean.Provider.Single(socks.id, OutboundRefParameters(peer = "stale")),
                    )
                }.applyDefaultValues(),
            )
            innerSet.id = SagerDatabase.proxyDao.addProxy(innerSet)

            val outerBean = ProxySetBean().apply {
                name = "outer"
                providers = listOf(
                    ProxySetBean.Provider.Members(innerSet.id),
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "p2")),
                    ProxySetBean.Provider.Single(ts.id, OutboundRefParameters(exitNode = "jp")),
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "p1")),
                )
            }

            val resolved = outerBean.resolveMemberReferences(selfId = 999L, strict = true)

            assertEquals(
                listOf(
                    wg.id to OutboundRefParameters(peer = "p1"),
                    ts.id to OutboundRefParameters(exitNode = "us"),
                    socks.id to OutboundRefParameters.EMPTY,
                    wg.id to OutboundRefParameters(peer = "p2"),
                    ts.id to OutboundRefParameters(exitNode = "jp"),
                ),
                resolved.map { it.entity.id to it.parameters },
            )
        }

    @Test
    fun `resolveMemberReferences deduplicates WireGuard peer 0 collision with plain reference`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val wg = createWireGuard(group.id, "wg", listOf("p0", "p1"))

            val plainFirst = ProxySetBean().apply {
                providers = listOf(
                    ProxySetBean.Provider.Single(wg.id),
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "p0")),
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "p1")),
                )
            }
            assertEquals(
                listOf(
                    wg.id to OutboundRefParameters.EMPTY,
                    wg.id to OutboundRefParameters(peer = "p1"),
                ),
                plainFirst.resolveMemberReferences(selfId = 999L, strict = true)
                    .map { it.entity.id to it.parameters },
            )

            val peerZeroOnly = ProxySetBean().apply {
                providers = listOf(
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "p0")),
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "p1")),
                )
            }
            assertEquals(
                listOf(
                    wg.id to OutboundRefParameters(peer = "p0"),
                    wg.id to OutboundRefParameters(peer = "p1"),
                ),
                peerZeroOnly.resolveMemberReferences(selfId = 999L, strict = true)
                    .map { it.entity.id to it.parameters },
            )
        }

    private suspend fun createWireGuard(
        groupId: Long,
        name: String,
        peerTags: List<String>,
    ): ProxyEntity {
        val entity = ProxyEntity(groupId = groupId).putBean(
            WireGuardBean().apply {
                this.name = name
                localAddress = "10.0.0.2/32"
                privateKey = "priv"
                peers = peerTags.mapIndexed { index, peerTag ->
                    WireGuardPeer(
                        address = "198.51.100.${index + 1}",
                        port = 51820,
                        publicKey = "pub-$index",
                        tag = peerTag,
                    )
                }.toMutableList()
            }.applyDefaultValues(),
        )
        entity.id = SagerDatabase.proxyDao.addProxy(entity)
        return entity
    }

    private suspend fun createTailscale(groupId: Long, name: String): ProxyEntity {
        val entity = ProxyEntity(groupId = groupId).putBean(
            TailscaleBean().apply {
                this.name = name
                hostname = name
            }.applyDefaultValues(),
        )
        entity.id = SagerDatabase.proxyDao.addProxy(entity)
        return entity
    }

    private suspend fun createSocks(groupId: Long, name: String): ProxyEntity {
        val entity = ProxyEntity(groupId = groupId).putBean(
            SOCKSBean().apply {
                this.name = name
                serverAddress = "127.0.0.1"
                serverPort = 1080
            }.applyDefaultValues(),
        )
        entity.id = SagerDatabase.proxyDao.addProxy(entity)
        return entity
    }
}
