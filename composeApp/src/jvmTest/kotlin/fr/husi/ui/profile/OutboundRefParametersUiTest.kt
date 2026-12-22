package fr.husi.ui.profile

import com.ernestoyaquello.dragdropswipelazycolumn.OrderedItem
import fr.husi.database.DataStore
import fr.husi.database.ProxyEntity
import fr.husi.database.ProxyGroup
import fr.husi.database.RuleEntity
import fr.husi.database.SagerDatabase
import fr.husi.database.preference.reset
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.fmt.internal.ChainBean
import fr.husi.fmt.internal.ProxySetBean
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.fmt.tailscale.TailscaleBean
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.ktx.applyDefaultValues
import fr.husi.resources.Res
import fr.husi.resources.duplicate_name
import fr.husi.test.HusiKoinMainDispatcherTest
import fr.husi.ui.StringOrRes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class OutboundRefParametersUiTest : HusiKoinMainDispatcherTest() {

    override suspend fun postStartKoin() {
        DataStore.configurationStore.reset()
        SagerDatabase.proxyDao.reset()
        SagerDatabase.groupDao.reset()
        SagerDatabase.rulesDao.reset()
    }

    @Test
    fun `WireGuard editor prevents breaking existing peer references on rename or deletion`() =
        runTest(dispatcher.scheduler) {
            val group = createGroup()
            val wg = createWireGuardProxy(group.id, "wg", "jp", "us", "de", "free")
            createChain(group.id, "chain", listOf(wg.id), listOf(OutboundRefParameters(peer = "jp")))
            val set = createProxySet(group.id, "set")
            set.proxySetBean!!.providers = listOf(
                ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "us")),
            )
            val _ = SagerDatabase.proxyDao.updateProxy(set)
            SagerDatabase.rulesDao.createRule(
                RuleEntity(
                    name = "my-rule",
                    outbound = wg.id,
                    outboundParameters = OutboundRefParameters(peer = "de").toJsonString(),
                ),
            )

            val editor = WireGuardSettingsViewModel()
            editor.initialize(wg.id, isSubscription = false)
            awaitState("WireGuard editor did not load peers") { editor.uiState.value.peers.size == 4 }
            editor.removePeer(3)
            assertTrue(editor.validateBeforeSave())
            for ([index, owner] in listOf("chain", "set", "my-rule").withIndex()) {
                val peer = editor.uiState.value.peers[index].peer
                editor.editingPeerIndex = index
                editor.onPeerEdited(peer.copy(tag = "new"))
                assertFalse(editor.trySave())
                val alert = assertIs<ProfileEditorUiEvent.Alert>(editor.uiEvent.first())
                val message = assertIs<StringOrRes.ResWithParams>(alert.message)
                assertEquals(listOf<Any>(peer.tag, owner), message.params.toList())
                editor.editingPeerIndex = index
                editor.onPeerEdited(peer)
                assertTrue(editor.validateBeforeSave())
            }
            editor.removePeer(0)
            assertFalse(editor.trySave())
        }

    @Test
    fun `parameter dialog helpers identify promptable profiles and preserve stale peer tag`() {
        val taggedWg = ProxyEntity().putBean(
            WireGuardBean().apply {
                peers = mutableListOf(
                    WireGuardPeer(address = "1.1.1.1", tag = "jp"),
                    WireGuardPeer(address = "2.2.2.2", tag = "us"),
                )
            },
        )
        val untaggedWg = ProxyEntity().putBean(
            WireGuardBean().apply {
                peers = mutableListOf(WireGuardPeer(address = "1.1.1.1"))
            },
        )
        val tailscale = ProxyEntity().putBean(TailscaleBean())
        val socks = ProxyEntity().putBean(SOCKSBean())

        assertTrue(taggedWg.shouldPromptOutboundParametersOnAdd())
        assertFalse(untaggedWg.shouldPromptOutboundParametersOnAdd())
        assertTrue(tailscale.shouldPromptOutboundParametersOnAdd())
        assertFalse(socks.shouldPromptOutboundParametersOnAdd())

        assertEquals(listOf("", "jp", "us"), taggedWg.wireGuardPeerOptions(""))
        assertEquals(listOf("", "jp", "us", "removed"), taggedWg.wireGuardPeerOptions("removed"))
        assertTrue(untaggedWg.canEditOutboundParameters(OutboundRefParameters(peer = "stale")))
        assertFalse(untaggedWg.canEditOutboundParameters(OutboundRefParameters.EMPTY))
        assertFalse(socks.canEditOutboundParameters(OutboundRefParameters(peer = "ignored")))
    }

    @Test
    fun `proxy set allows multiple WireGuard peers and rejects peer 0 and default collision`() =
        runTest(dispatcher.scheduler) {
            val group = createGroup()
            val wg = createWireGuardProxy(group.id, "wg", "jp", "us")
            val proxySet = createProxySet(group.id, "set")
            val viewModel = ProxySetSettingsViewModel()
            viewModel.initialize(proxySet.id, isSubscription = false)
            awaitProxySetInitialized(viewModel)

            viewModel.onSelectProfile(wg.id, OutboundRefParameters(peer = "jp"))
            awaitState("First WG peer was not added") {
                viewModel.uiState.value.providers.size == 1
            }

            viewModel.onSelectProfile(wg.id, OutboundRefParameters(peer = "us"))
            awaitState("Second WG peer was not added") {
                viewModel.uiState.value.providers.size == 2
            }

            // Default (empty) collides with peer 0 ("jp")
            val defaultCollisionEvent = backgroundScope.async { viewModel.uiEvent.first() }
            viewModel.onSelectProfile(wg.id, OutboundRefParameters.EMPTY)
            advanceUntilIdle()
            val collisionAlert = assertIs<ProfileEditorUiEvent.Alert>(defaultCollisionEvent.await())
            assertEquals(StringOrRes.Res(Res.string.duplicate_name), collisionAlert.title)
            assertEquals(2, viewModel.uiState.value.providers.size)

            // Exact duplicate of peer 1 ("us") is rejected
            val duplicatePeerEvent = backgroundScope.async { viewModel.uiEvent.first() }
            viewModel.onSelectProfile(wg.id, OutboundRefParameters(peer = "us"))
            advanceUntilIdle()
            val dupAlert = assertIs<ProfileEditorUiEvent.Alert>(duplicatePeerEvent.await())
            assertEquals(StringOrRes.Res(Res.string.duplicate_name), dupAlert.title)
            assertEquals(2, viewModel.uiState.value.providers.size)

            // Editing peer 1 ("us") to default collides with peer 0 ("jp")
            val editCollisionEvent = backgroundScope.async { viewModel.uiEvent.first() }
            viewModel.setSingleParameters(1, OutboundRefParameters.EMPTY)
            advanceUntilIdle()
            val editAlert = assertIs<ProfileEditorUiEvent.Alert>(editCollisionEvent.await())
            assertEquals(StringOrRes.Res(Res.string.duplicate_name), editAlert.title)

            assertEquals(
                listOf(
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "jp")),
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "us")),
                ),
                viewModel.uiState.value.providers.map { it.toProvider() },
            )

            viewModel.save().join()
            val saved = SagerDatabase.proxyDao.getById(proxySet.id)!!.proxySetBean!!
            assertEquals(
                listOf(
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "jp")),
                    ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "us")),
                ),
                saved.providers,
            )
        }

    @Test
    fun `proxy set allows multiple Tailscale exit nodes and blocks duplicate edits`() =
        runTest(dispatcher.scheduler) {
            val group = createGroup()
            val ts = createTailscaleProxy(group.id, "ts")
            val proxySet = createProxySet(group.id, "set")
            val viewModel = ProxySetSettingsViewModel()
            viewModel.initialize(proxySet.id, isSubscription = false)
            awaitProxySetInitialized(viewModel)

            viewModel.onSelectProfile(ts.id, OutboundRefParameters.EMPTY)
            awaitState("Default Tailscale was not added") {
                viewModel.uiState.value.providers.size == 1
            }

            viewModel.onSelectProfile(ts.id, OutboundRefParameters(exitNode = "us-exit"))
            awaitState("Parameterized Tailscale was not added") {
                viewModel.uiState.value.providers.size == 2
            }

            viewModel.setSingleParameters(1, OutboundRefParameters(exitNode = "jp-exit"))
            assertEquals(
                listOf(
                    ProxySetBean.Provider.Single(ts.id, OutboundRefParameters.EMPTY),
                    ProxySetBean.Provider.Single(ts.id, OutboundRefParameters(exitNode = "jp-exit")),
                ),
                viewModel.uiState.value.providers.map { it.toProvider() },
            )

            val dupEvent = backgroundScope.async { viewModel.uiEvent.first() }
            viewModel.setSingleParameters(1, OutboundRefParameters.EMPTY)
            advanceUntilIdle()
            assertEquals(
                StringOrRes.Res(Res.string.duplicate_name),
                assertIs<ProfileEditorUiEvent.Alert>(dupEvent.await()).title,
            )
            assertEquals(
                OutboundRefParameters(exitNode = "jp-exit"),
                (viewModel.uiState.value.providers[1] as ProviderUiItem.Profile).outboundParameters,
            )
        }

    @Test
    fun `chain keeps hopParameters aligned across load, reorder, replace, edit, and remove`() =
        runTest(dispatcher.scheduler) {
            val group = createGroup()
            val wg = createWireGuardProxy(group.id, "wg", "jp", "us")
            val ts = createTailscaleProxy(group.id, "ts")
            val socks = createSocksProxy(group.id, "socks")
            val chain = createChain(
                groupId = group.id,
                name = "chain",
                proxies = listOf(wg.id, ts.id),
                hopParameters = listOf(
                    OutboundRefParameters(peer = "us"),
                    OutboundRefParameters(exitNode = "eu-exit"),
                ),
            )

            val viewModel = ChainSettingsViewModel()
            viewModel.initialize(chain.id, isSubscription = false)
            awaitState("Chain did not load hops") {
                viewModel.uiState.value.hops.size == 2
            }
            assertEquals(
                listOf(
                    wg.id to OutboundRefParameters(peer = "us"),
                    ts.id to OutboundRefParameters(exitNode = "eu-exit"),
                ),
                viewModel.uiState.value.hops.map { it.entity.id to it.outboundParameters },
            )

            assertFalse(viewModel.validateBeforeSave())

            // Reorder hops [wg(us), ts(eu-exit)] -> [ts(eu-exit), wg(us)]
            val initialHops = viewModel.uiState.value.hops
            viewModel.submitReorder(
                listOf(
                    OrderedItem(value = initialHops[0], initialIndex = 0, newIndex = 1),
                    OrderedItem(value = initialHops[1], initialIndex = 1, newIndex = 0),
                ),
            )
            assertEquals(
                listOf(
                    ts.id to OutboundRefParameters(exitNode = "eu-exit"),
                    wg.id to OutboundRefParameters(peer = "us"),
                ),
                viewModel.uiState.value.hops.map { it.entity.id to it.outboundParameters },
            )

            assertTrue(viewModel.validateBeforeSave())

            // Edit hop parameter in place
            viewModel.setHopParameters(0, OutboundRefParameters(exitNode = "jp-exit"))
            assertEquals(
                OutboundRefParameters(exitNode = "jp-exit"),
                viewModel.uiState.value.hops[0].outboundParameters,
            )

            // Replace hop 1 (wg) with socks (parameters cleared automatically)
            viewModel.replacing = 1
            viewModel.onSelectProfile(socks.id, OutboundRefParameters(peer = "ignored"))
            awaitState("Replaced hop did not update") {
                viewModel.uiState.value.hops.getOrNull(1)?.entity?.id == socks.id
            }
            assertEquals(
                listOf(
                    ts.id to OutboundRefParameters(exitNode = "jp-exit"),
                    socks.id to OutboundRefParameters.EMPTY,
                ),
                viewModel.uiState.value.hops.map { it.entity.id to it.outboundParameters },
            )

            // Add wg back with peer = "jp", then remove index 0 (ts)
            viewModel.replacing = -1
            viewModel.onSelectProfile(wg.id, OutboundRefParameters(peer = "jp"))
            awaitState("Added hop did not appear") {
                viewModel.uiState.value.hops.size == 3
            }
            viewModel.remove(0)
            assertEquals(
                listOf(
                    socks.id to OutboundRefParameters.EMPTY,
                    wg.id to OutboundRefParameters(peer = "jp"),
                ),
                viewModel.uiState.value.hops.map { it.entity.id to it.outboundParameters },
            )

            viewModel.save().join()
            val saved = SagerDatabase.proxyDao.getById(chain.id)!!.chainBean!!
            assertEquals(listOf(socks.id, wg.id), saved.proxies)
            assertEquals(
                listOf(OutboundRefParameters.EMPTY, OutboundRefParameters(peer = "jp")),
                saved.hopParameters,
            )
        }

    private suspend fun TestScope.awaitProxySetInitialized(
        viewModel: ProxySetSettingsViewModel,
        name: String = "set",
    ) {
        awaitState("Proxy set editor did not finish initializing") {
            val state = viewModel.uiState.value
            state.name == name && state.groups.isNotEmpty()
        }
    }

    private suspend fun TestScope.awaitState(
        failureMessage: String,
        predicate: () -> Boolean,
    ) {
        repeat(100) {
            advanceUntilIdle()
            if (predicate()) return
            withContext(Dispatchers.IO) { delay(5.milliseconds) }
        }
        fail(failureMessage)
    }

    private suspend fun createGroup(name: String = "group"): ProxyGroup {
        val group = ProxyGroup(name = name).applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        return group
    }

    private suspend fun createWireGuardProxy(
        groupId: Long,
        name: String,
        vararg peerTags: String,
    ): ProxyEntity {
        val proxy = ProxyEntity(groupId = groupId).putBean(
            WireGuardBean().apply {
                this.name = name
                peers = peerTags.mapIndexed { index, tag ->
                    WireGuardPeer(
                        address = "10.0.0.${index + 1}",
                        port = 51820,
                        publicKey = "pub-$index",
                        tag = tag,
                    )
                }.toMutableList()
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)
        return proxy
    }

    private suspend fun createTailscaleProxy(groupId: Long, name: String): ProxyEntity {
        val proxy = ProxyEntity(groupId = groupId).putBean(
            TailscaleBean().apply {
                this.name = name
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)
        return proxy
    }

    private suspend fun createSocksProxy(groupId: Long, name: String): ProxyEntity {
        val proxy = ProxyEntity(groupId = groupId).putBean(
            SOCKSBean().apply {
                this.name = name
                serverAddress = "1.1.1.1"
                serverPort = 1080
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)
        return proxy
    }

    private suspend fun createProxySet(groupId: Long, name: String): ProxyEntity {
        val proxySet = ProxyEntity(groupId = groupId).putBean(
            ProxySetBean().apply {
                this.name = name
            }.applyDefaultValues(),
        )
        proxySet.id = SagerDatabase.proxyDao.addProxy(proxySet)
        return proxySet
    }

    private suspend fun createChain(
        groupId: Long,
        name: String,
        proxies: List<Long>,
        hopParameters: List<OutboundRefParameters>,
    ): ProxyEntity {
        val chain = ProxyEntity(groupId = groupId).putBean(
            ChainBean().apply {
                this.name = name
                this.proxies = proxies
                this.hopParameters = hopParameters
            }.applyDefaultValues(),
        )
        chain.id = SagerDatabase.proxyDao.addProxy(chain)
        return chain
    }
}
