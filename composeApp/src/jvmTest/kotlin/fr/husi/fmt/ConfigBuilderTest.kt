package fr.husi.fmt

import fr.husi.CUSTOM_CA_FILE
import fr.husi.CertProvider
import fr.husi.Key
import fr.husi.PLUGIN_CA_FILE
import fr.husi.ProtocolProvider
import fr.husi.RuleProvider
import fr.husi.database.AssetEntity
import fr.husi.database.DataStore
import fr.husi.database.PluginEntity
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.database.ProxyGroup
import fr.husi.database.RuleEntity
import fr.husi.database.SagerDatabase
import fr.husi.database.preference.reset
import fr.husi.fmt.hysteria.HysteriaBean
import fr.husi.fmt.naive.NaiveBean
import fr.husi.proto.v1.StartServiceRequest
import fr.husi.fmt.ikev2.IKEv2Bean
import fr.husi.fmt.internal.ChainBean
import fr.husi.fmt.internal.ProxySetBean
import fr.husi.fmt.juicity.JuicityBean
import fr.husi.fmt.mieru.MieruBean
import fr.husi.fmt.openconnect.OpenConnectBean
import fr.husi.fmt.openvpn.OpenVPNBean
import fr.husi.fmt.plugin.CustomPluginBean
import fr.husi.fmt.shadowquic.ShadowQUICBean
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.fmt.sstp.SSTPBean
import fr.husi.fmt.tailscale.TailcatBean
import fr.husi.fmt.tailscale.TailscaleBean
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.ktx.applyDefaultValues
import fr.husi.platform.PlatformInfo
import fr.husi.repository.resolveRepository
import fr.husi.test.HusiKoinTest
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.resolve
import io.github.vinceglb.filekit.writeString
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ConfigBuilderTest : HusiKoinTest() {

    private val executable = File(System.getProperty("java.home"), if (PlatformInfo.isWindows) "bin/java.exe" else "bin/java").absolutePath

    private fun plugins(result: ConfigBuildResult) = parseOutbounds(result).values.filter {
        it["type"]?.jsonPrimitive?.content == "plugin"
    }

    private fun plugin(result: ConfigBuildResult) = plugins(result).single()

    private val JsonElement.listableItems: List<JsonElement>
        get() = if (this is JsonArray) this else listOf(this)

    private val JsonElement.resolverServer: String?
        get() = if (this is JsonObject) get("server")?.jsonPrimitive?.content else jsonPrimitive.content

    override suspend fun postStartKoin() {
        DataStore.configurationStore.reset()
        SagerDatabase.proxyDao.reset()
        SagerDatabase.groupDao.reset()
        SagerDatabase.rulesDao.reset()
        SagerDatabase.assetDao.reset()
        SagerDatabase.pluginDao.reset()
        for (id in listOf("mieru-plugin", "shadowquic-plugin", "juicity-plugin")) {
            SagerDatabase.pluginDao.upsert(PluginEntity(id, executable))
        }
    }

    /**
     * The DNS rule shape tests below describe the evaluate/respond migration, which only exists
     * when queries reach the real DNS servers. Fake DNS routes them to [TAG_DNS_FAKE] instead, so
     * pin both switches rather than inheriting whatever [DataStore] happens to default to today.
     */
    private suspend fun disableFakeDns() {
        DataStore.enableFakeDns.set(false)
        DataStore.fakeDNSForAll.set(false)
    }

    @Test
    fun `buildConfig for URL test applies server domain strategy`() = runBlocking {
        DataStore.networkStrategy.set(SingBoxConstants.STRATEGY_PREFER_IPV6)

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "server-domain",
            host = "server.example.com",
            port = 1080,
        )

        val outbounds = parseOutbounds(buildConfig(proxy, forTest = true))
        val outbound = assertNotNull(outbounds["server-domain"])
        val domainResolver = assertNotNull(outbound["domain_resolver"]).jsonObject

        assertEquals(TAG_DNS_LOCAL, domainResolver["server"]?.jsonPrimitive?.content)
        assertEquals(
            SingBoxConstants.STRATEGY_PREFER_IPV6,
            domainResolver["strategy"]?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `buildConfig should keep server domain for chained outbound`() = runBlocking {
        DataStore.domainStrategyForServer.set("auto")

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val local = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "local",
            host = "127.0.0.1",
            port = 1080,
        )
        val remote = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "remote",
            host = "chain.example.com",
            port = 1080,
        )
        val chain = createChain(
            groupId = group.id,
            order = 3,
            name = "chain",
            proxies = listOf(local.id, remote.id),
        )

        val outbounds = parseOutbounds(buildConfig(chain))

        assertEquals("local", outbounds["remote"]?.get("detour")?.jsonPrimitive?.content)
        assertEquals(null, outbounds["remote"]?.get("domain_resolver"))
    }

    @Test
    fun `static Tailcat servers use the chain detour without a map HTTP client`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val local = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "local",
            host = "127.0.0.1",
            port = 1080,
        )
        val tailcat = ProxyEntity(groupId = group.id, userOrder = 2).putBean(
            TailcatBean().apply {
                name = "tailcat"
                serverPublicKey = "nodekey:server"
                serverDiscoKey = "discokey:server"
                derpServers = "relay.example.com"
            }.applyDefaultValues(),
        )
        tailcat.id = SagerDatabase.proxyDao.addProxy(tailcat)
        val chain = createChain(
            groupId = group.id,
            order = 3,
            name = "chain",
            proxies = listOf(local.id, tailcat.id),
        )

        val outbound = parseOutbounds(buildConfig(chain)).getValue("tailcat")
        assertEquals("local", outbound.getValue("detour").jsonPrimitive.content)
        assertEquals("relay.example.com", outbound.getValue("derp_servers").jsonPrimitive.content)
        assertNotNull(outbound["domain_resolver"])
        assertNull(outbound["http_client"])
    }

    @Test
    fun `buildConfig should keep remote DNS domain through detour`() = runBlocking {
        DataStore.remoteDns.set("tcp://dns.example.com")

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        val dnsServers = parseDnsServers(buildConfig(proxy))

        assertEquals("main", dnsServers[TAG_DNS_REMOTE]?.get("detour")?.jsonPrimitive?.content)
        assertEquals(null, dnsServers[TAG_DNS_REMOTE]?.get("domain_resolver"))
    }

    @Test
    fun `buildConfig should add mDNS server for configured interfaces`() = runBlocking {
        DataStore.mDNS.set("wlan0, eth0\nap0")

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        val result = buildConfig(proxy)
        val dnsServers = parseDnsServers(result)
        val dnsRules = parseDnsRules(result)
        val mdnsServer = dnsServers[TAG_DNS_MDNS]
        assertNotNull(mdnsServer)
        val mdnsRule = dnsRules.first {
            it["preferred_by"]?.listableItems?.map { item -> item.jsonPrimitive.content } == listOf(TAG_DNS_MDNS)
        }

        assertEquals(SingBoxConstants.DNS_TYPE_MDNS, mdnsServer["type"]?.jsonPrimitive?.content)
        assertEquals(
            listOf("wlan0", "eth0", "ap0"),
            mdnsServer["interface"]!!.listableItems.map { it.jsonPrimitive.content },
        )
        assertEquals(TAG_DNS_MDNS, mdnsRule["server"]?.jsonPrimitive?.content)
    }

    @Test
    fun `buildConfig should add endpoint DNS server and preferred rule for OpenConnect`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                OpenConnectBean().apply {
                    name = "openconnect"
                    server = "https://vpn.example.com"
                }.applyDefaultValues(),
            )
            proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

            assertEndpointDNS(
                buildConfig(proxy),
                "openconnect",
                SingBoxConstants.DNS_TYPE_OPENCONNECT,
            )
        }

    @Test
    fun `buildConfig should add endpoint DNS server and preferred rule for OpenVPN`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                OpenVPNBean().apply {
                    name = "openvpn"
                    serverAddress = "vpn.example.com"
                    serverPort = 1194
                }.applyDefaultValues(),
            )
            proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

            assertEndpointDNS(buildConfig(proxy), "openvpn", SingBoxConstants.DNS_TYPE_OPENVPN)
        }

    @Test
    fun `buildConfig should add endpoint DNS server and preferred rule for IKEv2`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                IKEv2Bean().apply {
                    name = "ikev2"
                    serverAddress = "vpn.example.com"
                    serverPort = 500
                    preSharedKey = "secret"
                }.applyDefaultValues(),
            )
            proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

            assertEndpointDNS(buildConfig(proxy), "ikev2", SingBoxConstants.DNS_TYPE_IKEV2)
        }

    @Test
    fun `buildConfig should add endpoint DNS server and preferred rule for SSTP`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                SSTPBean().apply {
                    name = "sstp"
                    serverAddress = "sstp.example.com"
                    serverPort = 443
                    username = "alice"
                    password = "secret"
                }.applyDefaultValues(),
            )
            proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

            assertEndpointDNS(buildConfig(proxy), "sstp", SingBoxConstants.DNS_TYPE_SSTP)
        }

    @Test
    fun `buildConfig should add endpoint DNS server and preferred rule for Tailscale`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                TailscaleBean().apply {
                    name = "tailscale"
                }.applyDefaultValues(),
            )
            proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

            assertEndpointDNS(buildConfig(proxy), "tailscale", SingBoxConstants.DNS_TYPE_TAILSCALE)
        }

    @Test
    fun `buildConfig should advertise Fake DNS ranges for Tailscale only while Fake DNS is enabled`() =
        runBlocking {
            disableFakeDns()
            DataStore.networkStrategy.set(SingBoxConstants.STRATEGY_PREFER_IPV6)
            DataStore.fakeDNSRange4.set("198.51.100.0/24")
            DataStore.fakeDNSRange6.set("2001:2::/48")
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                TailscaleBean().apply {
                    name = "tailscale"
                    advertiseRoutes = "10.0.0.0/8"
                    advertiseFakeDNSRoutes = true
                }.applyDefaultValues(),
            )
            proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

            suspend fun advertisedRoutes(): List<String>? = parseEndpoints(buildConfig(proxy))["tailscale"]!!
                .get("advertise_routes")
                ?.listableItems
                ?.map { it.jsonPrimitive.content }

            assertEquals(listOf("10.0.0.0/8"), advertisedRoutes())

            DataStore.enableFakeDns.set(true)
            assertEquals(
                listOf("10.0.0.0/8", "198.51.100.0/24", "2001:2::/48"),
                advertisedRoutes(),
            )
        }

    @Test
    fun `buildConfig should preserve proxy set order through multiple nested chains`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val terminal = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "terminal",
            host = "1.1.1.1",
            port = 1081,
        )
        val member = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "member",
            host = "2.2.2.2",
            port = 1082,
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 3,
            name = "set",
            proxies = listOf(member.id),
        )
        val innerChain = createChain(
            groupId = group.id,
            order = 4,
            name = "inner-chain",
            proxies = listOf(terminal.id, proxySet.id),
        )
        val entry = createSocksProxy(
            groupId = group.id,
            order = 5,
            name = "entry",
            host = "3.3.3.3",
            port = 1083,
        )
        val middleChain = createChain(
            groupId = group.id,
            order = 6,
            name = "middle-chain",
            proxies = listOf(innerChain.id, entry.id),
        )
        val outerChain = createChain(
            groupId = group.id,
            order = 7,
            name = "outer-chain",
            proxies = listOf(middleChain.id),
        )

        val result = buildConfig(outerChain, forTest = true)
        val outbounds = parseOutboundList(result)
        val tags = outbounds.map { it["tag"]!!.jsonPrimitive.content }

        assertEquals(tags.size, tags.toSet().size)
        assertEquals(1, result.metadata.tagToID.values.count { it == terminal.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == member.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == proxySet.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == entry.id })
        assertEquals("entry", result.metadata.mainTag)
        assertEquals(
            "set",
            outbounds.single { it["tag"]?.jsonPrimitive?.content == "entry" }["detour"]
                ?.jsonPrimitive?.content,
        )
        assertEquals(
            "terminal",
            outbounds.single { it["tag"]?.jsonPrimitive?.content == "member" }["detour"]
                ?.jsonPrimitive?.content,
        )
        assertEquals(
            null,
            outbounds.single { it["tag"]?.jsonPrimitive?.content == "terminal" }["detour"],
        )
    }

    @Test
    fun `buildConfig should preserve list proxy set member order`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val first = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "first",
            host = "1.1.1.1",
            port = 1081,
        )
        val second = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "second",
            host = "2.2.2.2",
            port = 1082,
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 3,
            name = "set",
            proxies = listOf(second.id, first.id),
        )
        val chain = createChain(
            groupId = group.id,
            order = 4,
            name = "chain",
            proxies = listOf(proxySet.id),
        )

        val result = buildConfig(chain, forTest = true)
        val outbounds = parseOutbounds(result)

        assertEquals(
            listOf("second", "first"),
            outbounds["set"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(1, result.metadata.tagToID.values.count { it == first.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == second.id })
    }

    @Test
    fun `buildConfig should keep rule targets on their root chain contexts`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val main = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1081,
        )
        val target = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "target",
            host = "2.2.2.2",
            port = 1082,
        )
        val tail = createSocksProxy(
            groupId = group.id,
            order = 3,
            name = "tail",
            host = "3.3.3.3",
            port = 1083,
        )
        val nestedChain = createChain(
            groupId = group.id,
            order = 4,
            name = "nested-chain",
            proxies = listOf(tail.id, target.id),
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "target-root",
                domains = "full:target.example",
                outbound = target.id,
            ),
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "nested-root",
                domains = "full:nested.example",
                outbound = nestedChain.id,
            ),
        )

        val result = buildConfig(main)
        val routeRules = parseRouteRules(result)
        fun ruleFor(domain: String) = routeRules.first {
            it["domain"]?.listableItems?.map { item -> item.jsonPrimitive.content } == listOf(domain)
        }

        assertEquals(2, result.metadata.tagToID.values.count { it == target.id })
        assertEquals("target", ruleFor("target.example")["outbound"]?.jsonPrimitive?.content)
        assertEquals(
            "target-0",
            ruleFor("nested.example")["outbound"]?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `buildConfig should expand proxy set referenced by a chain without duplicate tags`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val member = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "member",
            host = "1.1.1.1",
            port = 1080,
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 2,
            name = "set",
            proxies = listOf(member.id),
        )
        val chain = createChain(
            groupId = group.id,
            order = 3,
            name = "chain",
            proxies = listOf(proxySet.id),
        )

        val result = buildConfig(chain, forTest = true)
        val outbounds = parseOutboundList(result)
        val tags = outbounds.map { it["tag"]!!.jsonPrimitive.content }

        assertEquals(tags.size, tags.toSet().size)
        assertEquals(1, result.metadata.tagToID.values.count { it == member.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == proxySet.id })
        assertEquals(1, tags.count { it == "member" })
        assertEquals(1, tags.count { it == "set" })
        assertEquals(
            listOf("member"),
            outbounds.single { it["tag"]?.jsonPrimitive?.content == "set" }["outbounds"]!!
                .jsonArray.map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun `buildConfig should expand group proxy set referenced by a chain`() = runBlocking {
        val rootGroup = ProxyGroup(name = "root").applyDefaultValues()
        rootGroup.id = SagerDatabase.groupDao.createGroup(rootGroup)
        val memberGroup = ProxyGroup(name = "members").applyDefaultValues()
        memberGroup.id = SagerDatabase.groupDao.createGroup(memberGroup)

        val memberA = createSocksProxy(
            groupId = memberGroup.id,
            order = 1,
            name = "group-member-a",
            host = "1.1.1.1",
            port = 1080,
        )
        val memberB = createSocksProxy(
            groupId = memberGroup.id,
            order = 2,
            name = "group-member-b",
            host = "2.2.2.2",
            port = 1081,
        )
        val proxySet = createProxySet(
            groupId = rootGroup.id,
            order = 1,
            name = "group-set",
            proxies = emptyList(),
            collectGroupId = memberGroup.id,
        )
        val chain = createChain(
            groupId = rootGroup.id,
            order = 2,
            name = "group-set-chain",
            proxies = listOf(proxySet.id),
        )

        val result = buildConfig(chain, forTest = true)
        val outbounds = parseOutboundList(result)
        val tags = outbounds.map { it["tag"]!!.jsonPrimitive.content }
        assertEquals(tags.size, tags.toSet().size)
        assertEquals(1, result.metadata.tagToID.values.count { it == memberA.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == memberB.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == proxySet.id })
        assertEquals(1, tags.count { it == "group-set" })
        assertEquals(1, tags.count { it == "group-member-a" })
        assertEquals(1, tags.count { it == "group-member-b" })
        assertEquals(
            setOf("group-member-a", "group-member-b"),
            outbounds.single { it["tag"]?.jsonPrimitive?.content == "group-set" }["outbounds"]!!
                .jsonArray.map { it.jsonPrimitive.content }.toSet(),
        )
    }

    @Test
    fun `buildConfig should merge list and group proxy set sources`() = runBlocking {
        val rootGroup = ProxyGroup(name = "root").applyDefaultValues()
        rootGroup.id = SagerDatabase.groupDao.createGroup(rootGroup)
        val memberGroup = ProxyGroup(name = "members").applyDefaultValues()
        memberGroup.id = SagerDatabase.groupDao.createGroup(memberGroup)
        val memberA = createSocksProxy(
            groupId = memberGroup.id,
            order = 1,
            name = "mixed-member-a",
            host = "1.1.1.1",
            port = 1080,
        )
        val memberB = createSocksProxy(
            groupId = memberGroup.id,
            order = 2,
            name = "mixed-member-b",
            host = "2.2.2.2",
            port = 1081,
        )
        val proxySet = createProxySet(
            groupId = rootGroup.id,
            order = 1,
            name = "mixed-set",
            proxies = listOf(memberB.id),
            collectGroupId = memberGroup.id,
        )
        val chain = createChain(
            groupId = rootGroup.id,
            order = 2,
            name = "mixed-set-chain",
            proxies = listOf(proxySet.id),
        )

        val result = buildConfig(chain, forTest = true)
        assertEquals(
            listOf("mixed-member-b", "mixed-member-a"),
            parseOutboundList(result)
                .single { it["tag"]?.jsonPrimitive?.content == "mixed-set" }["outbounds"]!!
                .jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(1, result.metadata.tagToID.values.count { it == memberA.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == memberB.id })
    }

    @Test
    fun `buildConfig should use chain root as proxy set member`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val entry = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "entry",
            host = "1.1.1.1",
            port = 1081,
        )
        val exit = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "exit",
            host = "2.2.2.2",
            port = 1082,
        )
        val memberChain = createChain(
            groupId = group.id,
            order = 3,
            name = "member-chain",
            proxies = listOf(exit.id, entry.id),
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 4,
            name = "set",
            proxies = listOf(memberChain.id),
        )

        val result = buildConfig(proxySet, forTest = true)
        val outbounds = parseOutbounds(result)

        assertEquals("set", result.metadata.mainTag)
        assertEquals(
            listOf("entry"),
            outbounds["set"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals("exit", outbounds["entry"]?.get("detour")?.jsonPrimitive?.content)
        assertEquals(null, outbounds["exit"]?.get("detour"))
    }

    @Test
    fun `buildConfig should keep nested proxy set membership hierarchical`() = runBlocking {
        val rootGroup = ProxyGroup(name = "root").applyDefaultValues()
        rootGroup.id = SagerDatabase.groupDao.createGroup(rootGroup)
        val memberGroup = ProxyGroup(name = "members").applyDefaultValues()
        memberGroup.id = SagerDatabase.groupDao.createGroup(memberGroup)
        val leafGroup = ProxyGroup(name = "leaves").applyDefaultValues()
        leafGroup.id = SagerDatabase.groupDao.createGroup(leafGroup)
        val leaf = createSocksProxy(
            groupId = leafGroup.id,
            order = 1,
            name = "leaf",
            host = "1.1.1.1",
            port = 1080,
        )
        val innerSet = createProxySet(
            groupId = memberGroup.id,
            order = 1,
            name = "inner-set",
            proxies = listOf(leaf.id),
        )
        val outerSet = createProxySet(
            groupId = rootGroup.id,
            order = 1,
            name = "outer-set",
            proxies = emptyList(),
            collectGroupId = memberGroup.id,
        )

        val result = buildConfig(outerSet, forTest = true)
        val outboundList = parseOutboundList(result)
        val tags = outboundList.map { it["tag"]!!.jsonPrimitive.content }
        val outbounds = outboundList.associateBy { it["tag"]!!.jsonPrimitive.content }

        assertEquals("outer-set", result.metadata.mainTag)
        assertEquals(tags.size, tags.toSet().size)
        assertEquals(1, result.metadata.tagToID.values.count { it == outerSet.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == innerSet.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == leaf.id })
        assertEquals(
            listOf("inner-set"),
            outbounds["outer-set"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(
            listOf("leaf"),
            outbounds["inner-set"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertTrue(outbounds.keys.containsAll(listOf("outer-set", "inner-set", "leaf")))
    }

    @Test
    fun `buildConfig should connect mixed nested proxy graphs at branch exits`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val innerEntry = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "inner-entry",
            host = "1.1.1.1",
            port = 1081,
        )
        val innerExit = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "inner-exit",
            host = "2.2.2.2",
            port = 1082,
        )
        val innerChain = createChain(
            groupId = group.id,
            order = 3,
            name = "inner-chain",
            proxies = listOf(innerExit.id, innerEntry.id),
        )
        val innerSet = createProxySet(
            groupId = group.id,
            order = 4,
            name = "inner-set",
            proxies = listOf(innerChain.id),
        )
        val outerExit = createSocksProxy(
            groupId = group.id,
            order = 5,
            name = "outer-exit",
            host = "3.3.3.3",
            port = 1083,
        )
        val outerChain = createChain(
            groupId = group.id,
            order = 6,
            name = "outer-chain",
            proxies = listOf(outerExit.id, innerSet.id),
        )
        val rootSet = createProxySet(
            groupId = group.id,
            order = 7,
            name = "root-set",
            proxies = listOf(outerChain.id),
        )

        val result = buildConfig(rootSet, forTest = true)
        val outboundList = parseOutboundList(result)
        val tags = outboundList.map { it["tag"]!!.jsonPrimitive.content }
        val outbounds = outboundList.associateBy { it["tag"]!!.jsonPrimitive.content }

        assertEquals("root-set", result.metadata.mainTag)
        assertEquals(tags.size, tags.toSet().size)
        assertEquals(1, result.metadata.tagToID.values.count { it == rootSet.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == innerSet.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == innerEntry.id })
        assertEquals(
            listOf("inner-set"),
            outbounds["root-set"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(
            listOf("inner-entry"),
            outbounds["inner-set"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(
            "inner-exit",
            outbounds["inner-entry"]?.get("detour")?.jsonPrimitive?.content,
        )
        assertEquals(
            "outer-exit",
            outbounds["inner-exit"]?.get("detour")?.jsonPrimitive?.content,
        )
        assertEquals(null, outbounds["outer-exit"]?.get("detour"))
    }

    @Test
    fun `buildConfig should report direct and mixed proxy reference cycles`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val selfSet = createProxySet(
            groupId = group.id,
            order = 1,
            name = "self-set",
            proxies = emptyList(),
        )
        selfSet.proxySetBean!!.providers = listOf(ProxySetBean.Provider.Single(selfSet.id))
        SagerDatabase.proxyDao.updateProxy(selfSet)

        val selfError = assertFailsWith<IllegalStateException> {
            buildConfig(selfSet, forTest = true)
        }
        assertEquals(
            "Circular proxy reference: ${selfSet.id} -> ${selfSet.id}",
            selfError.message,
        )

        val mixedSet = createProxySet(
            groupId = group.id,
            order = 2,
            name = "mixed-set",
            proxies = emptyList(),
        )
        val mixedChain = createChain(
            groupId = group.id,
            order = 3,
            name = "mixed-chain",
            proxies = listOf(mixedSet.id),
        )
        mixedSet.proxySetBean!!.providers = listOf(ProxySetBean.Provider.Single(mixedChain.id))
        SagerDatabase.proxyDao.updateProxy(mixedSet)

        val mixedError = assertFailsWith<IllegalStateException> {
            buildConfig(mixedSet, forTest = true)
        }
        assertEquals(
            "Circular proxy reference: ${mixedSet.id} -> ${mixedChain.id} -> ${mixedSet.id}",
            mixedError.message,
        )

        val selfChain = createChain(
            groupId = group.id,
            order = 4,
            name = "self-chain",
            proxies = emptyList(),
        )
        selfChain.chainBean!!.proxies = listOf(selfChain.id)
        SagerDatabase.proxyDao.updateProxy(selfChain)

        val chainError = assertFailsWith<IllegalStateException> {
            buildConfig(selfChain, forTest = true)
        }
        assertEquals(
            "Circular proxy reference: ${selfChain.id} -> ${selfChain.id}",
            chainError.message,
        )

        val indirectChainA = createChain(
            groupId = group.id,
            order = 5,
            name = "indirect-a",
            proxies = emptyList(),
        )
        val indirectSet = createProxySet(
            groupId = group.id,
            order = 6,
            name = "indirect-set",
            proxies = emptyList(),
        )
        val indirectChainB = createChain(
            groupId = group.id,
            order = 7,
            name = "indirect-b",
            proxies = listOf(indirectChainA.id),
        )
        indirectSet.proxySetBean!!.providers =
            listOf(ProxySetBean.Provider.Single(indirectChainB.id))
        SagerDatabase.proxyDao.updateProxy(indirectSet)
        indirectChainA.chainBean!!.proxies = listOf(indirectSet.id)
        SagerDatabase.proxyDao.updateProxy(indirectChainA)

        val indirectError = assertFailsWith<IllegalStateException> {
            buildConfig(indirectChainA, forTest = true)
        }
        assertEquals(
            "Circular proxy reference: ${indirectChainA.id} -> " +
                "${indirectSet.id} -> ${indirectChainB.id} -> ${indirectChainA.id}",
            indirectError.message,
        )

        val collectedGroup = ProxyGroup(name = "collected").applyDefaultValues()
        collectedGroup.id = SagerDatabase.groupDao.createGroup(collectedGroup)
        val collectedSet = createProxySet(
            groupId = group.id,
            order = 8,
            name = "collected-set",
            proxies = emptyList(),
            collectGroupId = collectedGroup.id,
        )
        val collectedChainA = createChain(
            groupId = collectedGroup.id,
            order = 1,
            name = "collected-a",
            proxies = emptyList(),
        )
        val collectedChainB = createChain(
            groupId = collectedGroup.id,
            order = 2,
            name = "collected-b",
            proxies = listOf(collectedSet.id),
        )
        collectedChainA.chainBean!!.proxies = listOf(collectedChainB.id)
        SagerDatabase.proxyDao.updateProxy(collectedChainA)

        val collectedError = assertFailsWith<IllegalStateException> {
            buildConfig(collectedSet, forTest = true)
        }
        assertEquals(
            "Circular proxy reference: ${collectedSet.id} -> " +
                "${collectedChainA.id} -> ${collectedChainB.id} -> ${collectedSet.id}",
            collectedError.message,
        )
    }

    @Test
    fun `buildConfig should report missing proxy references`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val missingId = Long.MAX_VALUE

        val chain = createChain(
            groupId = group.id,
            order = 1,
            name = "missing-chain",
            proxies = listOf(missingId),
        )
        val chainError = assertFailsWith<IllegalStateException> {
            buildConfig(chain, forTest = true)
        }
        assertEquals("Missing proxy reference in chain ${chain.id}: $missingId", chainError.message)

        val proxySet = createProxySet(
            groupId = group.id,
            order = 2,
            name = "missing-set",
            proxies = listOf(missingId),
        )
        val setError = assertFailsWith<IllegalStateException> {
            buildConfig(proxySet, forTest = true)
        }
        assertEquals(
            "Missing proxy reference in proxy set ${proxySet.id}: $missingId",
            setError.message,
        )
    }

    @Test
    fun `buildConfig should expand proxy set members without the expanding set`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val first = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "first",
            host = "1.1.1.1",
            port = 1080,
        )
        val second = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "second",
            host = "2.2.2.2",
            port = 1081,
        )
        val auto = createProxySet(
            groupId = group.id,
            order = 3,
            name = "auto",
            management = ProxySetBean.MANAGEMENT_URLTEST,
        )
        val manual = createProxySet(
            groupId = group.id,
            order = 4,
            name = "manual",
            proxies = listOf(auto.id, first.id, second.id),
        )
        auto.proxySetBean!!.providers = listOf(ProxySetBean.Provider.Members(manual.id))
        SagerDatabase.proxyDao.updateProxy(auto)

        val result = buildConfig(manual, forTest = true)
        val outbounds = parseOutbounds(result)

        // Each occurrence of a profile gets its own outbound, so compare profile IDs, not tags.
        fun memberIds(tag: String) = outbounds[tag]!!["outbounds"]!!.jsonArray.map {
            result.metadata.tagToID.getValue(it.jsonPrimitive.content)
        }
        assertEquals(listOf(auto.id, first.id, second.id), memberIds("manual"))
        assertEquals(listOf(first.id, second.id), memberIds("auto"))
    }

    @Test
    fun `buildConfig should expand nested proxy set members transitively`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val leaf = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "leaf",
            host = "1.1.1.1",
            port = 1080,
        )
        val inner = createProxySet(
            groupId = group.id,
            order = 2,
            name = "inner",
            proxies = listOf(leaf.id),
        )
        val middle = createProxySet(
            groupId = group.id,
            order = 3,
            name = "middle",
            expandProxySetIds = listOf(inner.id),
        )
        val outer = createProxySet(
            groupId = group.id,
            order = 4,
            name = "outer",
            expandProxySetIds = listOf(middle.id),
        )

        val result = buildConfig(outer, forTest = true)
        val outbounds = parseOutbounds(result)

        assertEquals(
            listOf("leaf"),
            outbounds["outer"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertTrue("inner" !in outbounds && "middle" !in outbounds)
    }

    @Test
    fun `buildConfig should report circular and missing proxy set expansions`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val first = createProxySet(groupId = group.id, order = 1, name = "first")
        val second = createProxySet(
            groupId = group.id,
            order = 2,
            name = "second",
            expandProxySetIds = listOf(first.id),
        )
        first.proxySetBean!!.providers = listOf(ProxySetBean.Provider.Members(second.id))
        SagerDatabase.proxyDao.updateProxy(first)

        val circularError = assertFailsWith<IllegalStateException> {
            buildConfig(first, forTest = true)
        }
        assertEquals(
            "Circular proxy set expansion: ${first.id} -> ${second.id} -> ${first.id}",
            circularError.message,
        )

        val missingId = Long.MAX_VALUE
        val dangling = createProxySet(
            groupId = group.id,
            order = 3,
            name = "dangling",
            expandProxySetIds = listOf(missingId),
        )
        val missingError = assertFailsWith<IllegalStateException> {
            buildConfig(dangling, forTest = true)
        }
        assertEquals(
            "Missing proxy set reference in proxy set ${dangling.id}: $missingId",
            missingError.message,
        )
    }

    @Test
    fun `buildConfig should tolerate a profile whose group was removed`() = runBlocking {
        val group = ProxyGroup(name = "orphaned").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "orphan",
            host = "1.1.1.1",
            port = 1080,
        )
        SagerDatabase.groupDao.deleteById(group.id)

        val result = buildConfig(proxy, forTest = true)

        assertEquals("orphan", result.metadata.mainTag)
        assertEquals(proxy.id, result.metadata.tagToID["orphan"])
    }

    @Test
    fun `buildConfig should isolate a shared chain between proxy sets`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val sharedEntry = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "shared",
            host = "1.1.1.1",
            port = 1081,
        )
        val sharedExit = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "shared",
            host = "2.2.2.2",
            port = 1082,
        )
        val sharedChain = createChain(
            groupId = group.id,
            order = 3,
            name = "shared-chain",
            proxies = listOf(sharedExit.id, sharedEntry.id),
        )
        val firstSet = createProxySet(
            groupId = group.id,
            order = 4,
            name = "first-set",
            proxies = listOf(sharedChain.id),
        )
        val secondSet = createProxySet(
            groupId = group.id,
            order = 5,
            name = "second-set",
            proxies = listOf(sharedChain.id),
        )
        val rootChain = createChain(
            groupId = group.id,
            order = 6,
            name = "root-chain",
            proxies = listOf(firstSet.id, secondSet.id),
        )

        val result = buildConfig(rootChain, forTest = true)
        val outboundList = parseOutboundList(result)
        val tags = outboundList.map { it["tag"]!!.jsonPrimitive.content }
        val outbounds = outboundList.associateBy { it["tag"]!!.jsonPrimitive.content }
        val firstEntryTag = outbounds["first-set"]!!["outbounds"]!!.jsonArray
            .single().jsonPrimitive.content
        val secondEntryTag = outbounds["second-set"]!!["outbounds"]!!.jsonArray
            .single().jsonPrimitive.content
        val firstExitTag = outbounds[firstEntryTag]!!["detour"]!!.jsonPrimitive.content
        val secondExitTag = outbounds[secondEntryTag]!!["detour"]!!.jsonPrimitive.content

        assertEquals(tags.size, tags.toSet().size)
        assertTrue(firstEntryTag != secondEntryTag)
        assertTrue(firstExitTag != secondExitTag)
        assertEquals(2, result.metadata.tagToID.values.count { it == sharedEntry.id })
        assertEquals(2, result.metadata.tagToID.values.count { it == sharedExit.id })
        assertEquals(sharedEntry.id, result.metadata.tagToID[firstEntryTag])
        assertEquals(sharedEntry.id, result.metadata.tagToID[secondEntryTag])
        assertEquals(sharedExit.id, result.metadata.tagToID[firstExitTag])
        assertEquals(sharedExit.id, result.metadata.tagToID[secondExitTag])
        assertEquals(null, outbounds[firstExitTag]!!["detour"])
        assertEquals(
            "first-set",
            outbounds[secondExitTag]!!["detour"]?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `buildConfig should isolate an external proxy across proxy set member chains`() = runBlocking {
        DataStore.providerMieru.set(ProtocolProvider.PLUGIN)
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val external = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
            MieruBean().apply {
                password = "test"
                name = "external"
                serverAddress = "1.1.1.1"
                serverPort = 8964
            }.applyDefaultValues(),
        )
        external.id = SagerDatabase.proxyDao.addProxy(external)
        val firstExit = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "first-exit",
            host = "2.2.2.2",
            port = 1080,
        )
        val secondExit = createSocksProxy(
            groupId = group.id,
            order = 3,
            name = "second-exit",
            host = "3.3.3.3",
            port = 1081,
        )
        val firstChain = createChain(
            groupId = group.id,
            order = 4,
            name = "first-chain",
            proxies = listOf(firstExit.id, external.id),
        )
        val secondChain = createChain(
            groupId = group.id,
            order = 5,
            name = "second-chain",
            proxies = listOf(secondExit.id, external.id),
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 6,
            name = "external-set",
            proxies = listOf(firstChain.id, secondChain.id),
        )

        val result = buildConfig(proxySet, forTest = true)
        val entries = plugins(result)
        assertEquals(2, entries.size)
        assertEquals(2, entries.map { it.getValue("detour") }.distinct().size)
        assertEquals(2, entries.map { it.getValue("tag") }.distinct().size)
    }

    @Test
    fun `buildConfig should isolate direct and nested references in one chain`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val shared = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "shared",
            host = "1.1.1.1",
            port = 1080,
        )
        val nested = createChain(
            groupId = group.id,
            order = 2,
            name = "nested",
            proxies = listOf(shared.id),
        )
        val root = createChain(
            groupId = group.id,
            order = 3,
            name = "root",
            proxies = listOf(shared.id, nested.id),
        )

        val result = buildConfig(root, forTest = true)
        val outbounds = parseOutbounds(result)
        val sharedTags = result.metadata.tagToID.filterValues { it == shared.id }.keys.toList()

        assertEquals(2, sharedTags.size)
        assertEquals(2, sharedTags.toSet().size)
        val entryTag = sharedTags.single { outbounds[it]!!["detour"] != null }
        val exitTag = sharedTags.single { it != entryTag }
        assertEquals(exitTag, outbounds[entryTag]!!["detour"]?.jsonPrimitive?.content)
        assertEquals(null, outbounds[exitTag]!!["detour"])
    }

    @Test
    fun `buildConfig should isolate shared leaves across chains in one proxy set`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val sharedLeaf = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "shared-leaf",
            host = "1.1.1.1",
            port = 1080,
        )
        val firstExit = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "first-exit",
            host = "2.2.2.2",
            port = 1081,
        )
        val secondExit = createSocksProxy(
            groupId = group.id,
            order = 3,
            name = "second-exit",
            host = "3.3.3.3",
            port = 1082,
        )
        val memberChainA = createChain(
            groupId = group.id,
            order = 4,
            name = "member-chain-a",
            proxies = listOf(firstExit.id, sharedLeaf.id),
        )
        val memberChainB = createChain(
            groupId = group.id,
            order = 5,
            name = "member-chain-b",
            proxies = listOf(secondExit.id, sharedLeaf.id),
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 6,
            name = "branch-set",
            proxies = listOf(memberChainA.id, memberChainB.id),
        )
        val outerExit = createSocksProxy(
            groupId = group.id,
            order = 7,
            name = "outer-exit",
            host = "4.4.4.4",
            port = 1083,
        )
        val rootChain = createChain(
            groupId = group.id,
            order = 8,
            name = "root-chain",
            proxies = listOf(outerExit.id, proxySet.id),
        )

        val result = buildConfig(rootChain, forTest = true)
        val outboundList = parseOutboundList(result)
        val tags = outboundList.map { it["tag"]!!.jsonPrimitive.content }
        val outbounds = outboundList.associateBy { it["tag"]!!.jsonPrimitive.content }
        val memberTags = outbounds["branch-set"]!!["outbounds"]!!.jsonArray
            .map { it.jsonPrimitive.content }

        assertEquals("branch-set", result.metadata.mainTag)
        assertEquals(tags.size, tags.toSet().size)
        assertEquals(2, memberTags.size)
        assertEquals(2, memberTags.toSet().size)
        assertTrue(memberTags.all { result.metadata.tagToID[it] == sharedLeaf.id })
        assertEquals(2, result.metadata.tagToID.values.count { it == sharedLeaf.id })

        val exitTags = memberTags.map { memberTag ->
            outbounds[memberTag]!!["detour"]!!.jsonPrimitive.content
        }
        assertEquals(setOf("first-exit", "second-exit"), exitTags.toSet())
        assertEquals(setOf(firstExit.id, secondExit.id), exitTags.map { result.metadata.tagToID[it] }.toSet())
        assertEquals("outer-exit", outbounds["first-exit"]!!["detour"]?.jsonPrimitive?.content)
        assertEquals("outer-exit", outbounds["second-exit"]!!["detour"]?.jsonPrimitive?.content)
        assertEquals(null, outbounds["outer-exit"]!!["detour"])
    }

    @Test
    fun `buildConfig should allow a group proxy set to collect a chain`() = runBlocking {
        val rootGroup = ProxyGroup(name = "root").applyDefaultValues()
        rootGroup.id = SagerDatabase.groupDao.createGroup(rootGroup)
        val memberGroup = ProxyGroup(name = "members").applyDefaultValues()
        memberGroup.id = SagerDatabase.groupDao.createGroup(memberGroup)
        val leafGroup = ProxyGroup(name = "leaves").applyDefaultValues()
        leafGroup.id = SagerDatabase.groupDao.createGroup(leafGroup)
        val entry = createSocksProxy(
            groupId = leafGroup.id,
            order = 1,
            name = "entry",
            host = "1.1.1.1",
            port = 1080,
        )
        val exit = createSocksProxy(
            groupId = leafGroup.id,
            order = 2,
            name = "exit",
            host = "2.2.2.2",
            port = 1081,
        )
        val chain = createChain(
            groupId = memberGroup.id,
            order = 1,
            name = "member-chain",
            proxies = listOf(exit.id, entry.id),
        )
        val proxySet = createProxySet(
            groupId = rootGroup.id,
            order = 1,
            name = "group-set",
            proxies = emptyList(),
            collectGroupId = memberGroup.id,
        )

        val result = buildConfig(proxySet, forTest = true)
        val outbounds = parseOutbounds(result)
        val memberTag = outbounds["group-set"]!!["outbounds"]!!.jsonArray
            .single().jsonPrimitive.content

        assertEquals("entry", memberTag)
        assertEquals(entry.id, result.metadata.tagToID[memberTag])
        assertEquals("exit", outbounds[memberTag]!!["detour"]?.jsonPrimitive?.content)
        assertEquals(null, outbounds["exit"]!!["detour"])
        assertEquals(1, result.metadata.tagToID.values.count { it == entry.id })
        assertEquals(1, result.metadata.tagToID.values.count { it == exit.id })
    }

    @Test
    fun `buildConfig should reject a group proxy set with no filtered members`() = runBlocking {
        val rootGroup = ProxyGroup(name = "root").applyDefaultValues()
        rootGroup.id = SagerDatabase.groupDao.createGroup(rootGroup)
        val memberGroup = ProxyGroup(name = "members").applyDefaultValues()
        memberGroup.id = SagerDatabase.groupDao.createGroup(memberGroup)
        createSocksProxy(
            groupId = memberGroup.id,
            order = 1,
            name = "excluded",
            host = "1.1.1.1",
            port = 1080,
        )
        val proxySet = createProxySet(
            groupId = rootGroup.id,
            order = 1,
            name = "empty-set",
            proxies = emptyList(),
            collectGroupId = memberGroup.id,
            filterNotRegex = "^does-not-match$",
        )
        val rootChain = createChain(
            groupId = rootGroup.id,
            order = 2,
            name = "root-chain",
            proxies = listOf(proxySet.id),
        )

        val error = assertFailsWith<IllegalStateException> {
            buildConfig(rootChain, forTest = true)
        }
        assertEquals("Proxy set ${proxySet.id} has no usable members", error.message)
    }

    @Test
    fun `buildConfig should reject an invalid group proxy set filter`(): Unit = runBlocking {
        val rootGroup = ProxyGroup(name = "root").applyDefaultValues()
        rootGroup.id = SagerDatabase.groupDao.createGroup(rootGroup)
        val memberGroup = ProxyGroup(name = "members").applyDefaultValues()
        memberGroup.id = SagerDatabase.groupDao.createGroup(memberGroup)
        createSocksProxy(
            groupId = memberGroup.id,
            order = 1,
            name = "member",
            host = "1.1.1.1",
            port = 1080,
        )
        val proxySet = createProxySet(
            groupId = rootGroup.id,
            order = 1,
            name = "invalid-filter",
            proxies = emptyList(),
            collectGroupId = memberGroup.id,
            filterNotRegex = "[",
        )

        assertFailsWith<IllegalArgumentException> {
            buildConfig(proxySet, forTest = true)
        }
    }

    @Test
    fun `buildConfig should exclude a group proxy set from its implicit members`(): Unit = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val member = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "member",
            host = "1.1.1.1",
            port = 1080,
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 2,
            name = "group-set",
            proxies = emptyList(),
            collectGroupId = group.id,
        )

        val outbounds = parseOutbounds(buildConfig(proxySet, forTest = true))

        assertEquals(
            listOf("member"),
            outbounds["group-set"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertNotNull(outbounds["member"])
    }

    @Test
    fun `buildConfig should keep shared proxy set members independent`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val member = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "shared",
            host = "1.1.1.1",
            port = 1080,
        )
        val firstSet = createProxySet(
            groupId = group.id,
            order = 2,
            name = "first-set",
            proxies = listOf(member.id),
        )
        val secondSet = createProxySet(
            groupId = group.id,
            order = 3,
            name = "second-set",
            proxies = listOf(member.id),
        )
        val chain = createChain(
            groupId = group.id,
            order = 4,
            name = "chain",
            proxies = listOf(firstSet.id, secondSet.id),
        )

        val result = buildConfig(chain, forTest = true)
        val outbounds = parseOutboundList(result)
        val firstSelector = outbounds.single {
            it["tag"]?.jsonPrimitive?.content == "first-set"
        }
        val secondSelector = outbounds.single {
            it["tag"]?.jsonPrimitive?.content == "second-set"
        }
        val firstMemberTag = firstSelector["outbounds"]!!.jsonArray.single().jsonPrimitive.content
        val secondMemberTag = secondSelector["outbounds"]!!.jsonArray.single().jsonPrimitive.content

        assertTrue(firstMemberTag != secondMemberTag)
        assertEquals(2, result.metadata.tagToID.values.count { it == member.id })
        assertEquals(member.id, result.metadata.tagToID[firstMemberTag])
        assertEquals(member.id, result.metadata.tagToID[secondMemberTag])
        assertEquals(
            "first-set",
            outbounds.single { it["tag"]?.jsonPrimitive?.content == secondMemberTag }["detour"]
                ?.jsonPrimitive?.content,
        )
        assertEquals(
            null,
            outbounds.single { it["tag"]?.jsonPrimitive?.content == firstMemberTag }["detour"],
        )
    }

    @Test
    fun `buildConfig should keep nested endpoint chain usable by urltest`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val endpoint = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
            OpenVPNBean().apply {
                name = "endpoint"
                serverAddress = "vpn.example.com"
                serverPort = 1194
            }.applyDefaultValues(),
        )
        endpoint.id = SagerDatabase.proxyDao.addProxy(endpoint)
        val exit = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "exit",
            host = "2.2.2.2",
            port = 1080,
        )
        val memberChain = createChain(
            groupId = group.id,
            order = 3,
            name = "member-chain",
            proxies = listOf(exit.id, endpoint.id),
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 4,
            name = "urltest",
            proxies = listOf(memberChain.id),
            management = ProxySetBean.MANAGEMENT_URLTEST,
        )

        val result = buildConfig(proxySet, forTest = true)
        val outbounds = parseOutbounds(result)
        val endpoints = parseEndpoints(result)

        assertEquals("urltest", result.metadata.mainTag)
        assertEquals(
            SingBoxConstants.TYPE_URLTEST,
            outbounds["urltest"]!!["type"]?.jsonPrimitive?.content,
        )
        assertEquals(
            listOf("endpoint"),
            outbounds["urltest"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(null, outbounds["endpoint"])
        assertEquals(
            SingBoxConstants.TYPE_OPENVPN_CLIENT,
            endpoints["endpoint"]!!["type"]?.jsonPrimitive?.content,
        )
        assertEquals("exit", endpoints["endpoint"]!!["detour"]?.jsonPrimitive?.content)
        assertEquals(null, outbounds["exit"]!!["detour"])
        assertEquals(endpoint.id, result.metadata.tagToID["endpoint"])
    }

    @Test
    fun `buildConfig should connect nested external plugin to its continuation via detour`() = runBlocking {
        DataStore.providerMieru.set(ProtocolProvider.PLUGIN)
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val external = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
            MieruBean().apply {
                password = "test"
                name = "external"
                serverAddress = "1.1.1.1"
                serverPort = 8964
            }.applyDefaultValues(),
        )
        external.id = SagerDatabase.proxyDao.addProxy(external)
        val memberExit = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "member-exit",
            host = "2.2.2.2",
            port = 1080,
        )
        val memberChain = createChain(
            groupId = group.id,
            order = 3,
            name = "member-chain",
            proxies = listOf(memberExit.id, external.id),
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 4,
            name = "set",
            proxies = listOf(memberChain.id),
        )
        val tail = createSocksProxy(
            groupId = group.id,
            order = 5,
            name = "tail",
            host = "3.3.3.3",
            port = 1080,
        )
        val outerChain = createChain(
            groupId = group.id,
            order = 6,
            name = "outer-chain",
            proxies = listOf(tail.id, proxySet.id),
        )

        val result = buildConfig(outerChain, forTest = true)
        val outbounds = parseOutbounds(result)

        assertEquals("set", result.metadata.mainTag)
        assertEquals(
            listOf("external"),
            outbounds["set"]!!["outbounds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals("member-exit", outbounds["external"]!!["detour"]?.jsonPrimitive?.content)
        assertNull(outbounds["external"]!!["direct"])
        assertEquals("tail", outbounds["member-exit"]!!["detour"]?.jsonPrimitive?.content)
        assertTrue(parseInbounds(result).none { it["type"]?.jsonPrimitive?.content == SingBoxConstants.TYPE_DIRECT })
        assertEquals(
            1,
            plugins(result).size,
        )
    }

    @Test
    fun `buildConfig should isolate cached external profiles between chains`() = runBlocking {
        DataStore.providerMieru.set(ProtocolProvider.PLUGIN)
        DataStore.serviceMode.set(Key.MODE_VPN)
        DataStore.tunAutoRedirect.set(false)

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val external = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
            MieruBean().apply {
                password = "test"
                name = "external"
                serverAddress = "1.1.1.1"
                serverPort = 8964
            }.applyDefaultValues(),
        )
        external.id = SagerDatabase.proxyDao.addProxy(external)
        val landing = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "landing",
            host = "2.2.2.2",
            port = 1080,
        )
        val chain = createChain(
            groupId = group.id,
            order = 3,
            name = "main-chain",
            proxies = listOf(external.id, landing.id),
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "external-rule",
                domains = "full:external.example",
                outbound = external.id,
            ),
        )

        val entries = plugins(buildConfig(chain))
        assertEquals(2, entries.size)
        assertEquals(2, entries.map { it.getValue("tag") }.distinct().size)
        assertTrue(entries.all { it["direct"] == null })
    }

    @Test
    fun `buildConfig should reject repeated references and report cycles`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val member = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "member",
            host = "1.1.1.1",
            port = 1080,
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 2,
            name = "set",
            proxies = listOf(member.id),
        )
        val repeatedChain = createChain(
            groupId = group.id,
            order = 3,
            name = "repeated-chain",
            proxies = listOf(proxySet.id, proxySet.id),
        )

        val repeatedChainError = assertFailsWith<IllegalStateException> {
            buildConfig(repeatedChain, forTest = true)
        }
        assertEquals(
            "Duplicate proxy reference in chain ${repeatedChain.id}: ${proxySet.id}",
            repeatedChainError.message,
        )

        val repeatedSet = createProxySet(
            groupId = group.id,
            order = 4,
            name = "repeated-set",
            proxies = listOf(member.id, member.id),
        )
        val repeatedSetResult = buildConfig(repeatedSet, forTest = true)
        assertEquals(
            listOf("member"),
            parseOutboundList(repeatedSetResult)
                .single { it["tag"]?.jsonPrimitive?.content == "repeated-set" }["outbounds"]!!
                .jsonArray.map { it.jsonPrimitive.content },
        )

        val firstChain = createChain(
            groupId = group.id,
            order = 5,
            name = "first-chain",
            proxies = emptyList(),
        )
        val secondChain = createChain(
            groupId = group.id,
            order = 6,
            name = "second-chain",
            proxies = listOf(firstChain.id),
        )
        firstChain.chainBean!!.proxies = listOf(secondChain.id)
        SagerDatabase.proxyDao.updateProxy(firstChain)

        val error = assertFailsWith<IllegalStateException> {
            buildConfig(firstChain, forTest = true)
        }
        assertTrue(error.message.orEmpty().contains("Circular proxy reference"))
    }

    @Test
    fun `buildConfig should follow tun auto redirect setting on desktop`() = runBlocking {
        DataStore.serviceMode.set(Key.MODE_VPN)

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        DataStore.tunAutoRedirect.set(true)
        val enabledTunInbound = parseTunInbound(buildConfig(proxy))
        if (PlatformInfo.isLinux) {
            assertEquals("true", enabledTunInbound["auto_redirect"]?.jsonPrimitive?.content)
        } else {
            assertEquals(null, enabledTunInbound["auto_redirect"])
        }

        DataStore.tunAutoRedirect.set(false)
        val disabledTunInbound = parseTunInbound(buildConfig(proxy))
        assertEquals(null, disabledTunInbound["auto_redirect"])
    }

    @Test
    fun `NetworkManager TUN delegates routing and disables multiple queues`() = runBlocking {
        if (!PlatformInfo.isLinux) return@runBlocking
        DataStore.serviceMode.set(Key.MODE_VPN)
        DataStore.networkManagerTun.set(true)
        DataStore.tunStrictRoute.set(true)
        DataStore.tunAutoRedirect.set(true)
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(groupId = group.id, order = 1, name = "main", host = "1.1.1.1", port = 1080)
        val inbound = parseTunInbound(buildConfig(proxy))
        assertEquals("false", inbound["auto_route"]?.jsonPrimitive?.content)
        assertEquals(null, inbound["auto_redirect"])
        assertEquals(null, inbound["multi_queue"])
        assertEquals(null, inbound["strict_route"])

        DataStore.networkManagerTun.set(false)
        val native = parseTunInbound(buildConfig(proxy))
        assertEquals("true", native["auto_route"]?.jsonPrimitive?.content)
        assertEquals("true", native["auto_redirect"]?.jsonPrimitive?.content)
        assertEquals("true", native["multi_queue"]?.jsonPrimitive?.content)
    }

    @Test
    fun `buildConfig should forward tun interface name on desktop`() = runBlocking {
        DataStore.serviceMode.set(Key.MODE_VPN)

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        DataStore.tunInterfaceName.set("tun0")
        val configuredTunInbound = parseTunInbound(buildConfig(proxy))
        assertEquals("tun0", configuredTunInbound["interface_name"]?.jsonPrimitive?.content)

        DataStore.tunInterfaceName.set("")
        val defaultTunInbound = parseTunInbound(buildConfig(proxy))
        assertEquals(null, defaultTunInbound["interface_name"])
    }

    @Test
    fun `buildConfig should force process search only on desktop`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        DataStore.forcedSearchProcess.set(true)
        val forcedRoute = parseRouteOptions(buildConfig(proxy))
        if (PlatformInfo.isAndroid) {
            assertEquals(null, forcedRoute["find_process"])
        } else {
            assertEquals("true", forcedRoute["find_process"]?.jsonPrimitive?.content)
        }

        DataStore.forcedSearchProcess.set(false)
        val defaultRoute = parseRouteOptions(buildConfig(proxy))
        assertEquals(null, defaultRoute["find_process"])
    }

    @Test
    fun `buildConfig should migrate response-based direct DNS rules to evaluate then route`() = runBlocking {
        disableFakeDns()

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "dns-geoip-direct",
                ip = "set+dns:geoip-cn",
                outbound = RuleEntity.OUTBOUND_DIRECT,
            ),
        )

        val dnsRules = parseDnsRules(buildConfig(proxy))
        val evaluateIndex = dnsRules.indexOfFirst {
            it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_EVALUATE
        }

        assertTrue(evaluateIndex >= 0)
        assertEquals(TAG_DNS_REMOTE, dnsRules[evaluateIndex]["server"]?.jsonPrimitive?.content)

        val responseRule = dnsRules[evaluateIndex + 1]
        assertEquals(SingBoxConstants.ACTION_ROUTE, responseRule["action"]?.jsonPrimitive?.content)
        assertEquals("true", responseRule["match_response"]?.jsonPrimitive?.content)
        assertEquals(TAG_DNS_DIRECT, responseRule["server"]?.jsonPrimitive?.content)
        assertEquals(
            listOf("geoip-cn"),
            responseRule["rule_set"]!!.listableItems.map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun `buildConfig should migrate response-based proxy DNS rules to evaluate then respond`() = runBlocking {
        disableFakeDns()

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "dns-geoip-proxy",
                ip = "set+dns:geoip-cn",
                outbound = RuleEntity.OUTBOUND_PROXY,
            ),
        )

        val dnsRules = parseDnsRules(buildConfig(proxy))
        val evaluateIndex = dnsRules.indexOfFirst {
            it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_EVALUATE
        }

        assertTrue(evaluateIndex >= 0)
        assertEquals(TAG_DNS_REMOTE, dnsRules[evaluateIndex]["server"]?.jsonPrimitive?.content)

        val responseRule = dnsRules[evaluateIndex + 1]
        assertEquals(SingBoxConstants.ACTION_RESPOND, responseRule["action"]?.jsonPrimitive?.content)
        assertEquals("true", responseRule["match_response"]?.jsonPrimitive?.content)
        assertEquals(null, responseRule["server"])
        assertEquals(
            listOf("geoip-cn"),
            responseRule["rule_set"]!!.listableItems.map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun `buildConfig should keep request-based DNS rules as direct route without evaluate`() = runBlocking {
        disableFakeDns()

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "dns-geosite-direct",
                domains = "set+dns:geosite-cn",
                outbound = RuleEntity.OUTBOUND_DIRECT,
            ),
        )

        val dnsRules = parseDnsRules(buildConfig(proxy))
        assertEquals(
            -1,
            dnsRules.indexOfFirst {
                it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_EVALUATE
            },
        )

        val routeRule = dnsRules.firstOrNull {
            it["server"]?.jsonPrimitive?.content == TAG_DNS_DIRECT &&
                it["rule_set"]?.listableItems?.map { item -> item.jsonPrimitive.content } == listOf("geosite-cn")
        }
        assertNotNull(routeRule)
        assertEquals(null, routeRule["match_response"])
    }

    @Test
    fun `buildConfig should treat ip field dns rule set as response-based without geoip prefix`() = runBlocking {
        disableFakeDns()

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "dns-custom-ip-set",
                ip = "set+dns:custom-ip-set",
                outbound = RuleEntity.OUTBOUND_DIRECT,
            ),
        )

        val dnsRules = parseDnsRules(buildConfig(proxy))
        val evaluateIndex = dnsRules.indexOfFirst {
            it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_EVALUATE
        }

        assertTrue(evaluateIndex >= 0)
        assertEquals(TAG_DNS_REMOTE, dnsRules[evaluateIndex]["server"]?.jsonPrimitive?.content)

        val responseRule = dnsRules[evaluateIndex + 1]
        assertEquals("true", responseRule["match_response"]?.jsonPrimitive?.content)
        assertEquals(TAG_DNS_DIRECT, responseRule["server"]?.jsonPrimitive?.content)
        assertEquals(
            listOf("custom-ip-set"),
            responseRule["rule_set"]!!.listableItems.map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun `buildConfig should keep domain field dns rule set as request-based without geosite prefix`() = runBlocking {
        disableFakeDns()

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "dns-custom-domain-set",
                domains = "set+dns:custom-domain-set",
                outbound = RuleEntity.OUTBOUND_DIRECT,
            ),
        )

        val dnsRules = parseDnsRules(buildConfig(proxy))
        assertEquals(
            -1,
            dnsRules.indexOfFirst {
                it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_EVALUATE
            },
        )

        val routeRule = dnsRules.firstOrNull {
            it["server"]?.jsonPrimitive?.content == TAG_DNS_DIRECT &&
                it["rule_set"]?.listableItems?.map { item -> item.jsonPrimitive.content } == listOf("custom-domain-set")
        }
        assertNotNull(routeRule)
        assertEquals(null, routeRule["match_response"])
    }

    @Test
    fun `buildConfig should emit route_only on resolve action only when enabled`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "resolve-route-only",
                domains = "full:route-only.example",
                action = SingBoxConstants.ACTION_RESOLVE,
                resolveRouteOnly = true,
            ),
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "resolve-default",
                domains = "full:default-resolve.example",
                action = SingBoxConstants.ACTION_RESOLVE,
                resolveRouteOnly = false,
            ),
        )

        val resolveRules = parseRouteRules(buildConfig(proxy)).filter {
            it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_RESOLVE
        }
        val routeOnlyRule = resolveRules.first {
            it["domain"]?.listableItems?.map { item -> item.jsonPrimitive.content } == listOf("route-only.example")
        }
        val defaultRule = resolveRules.first {
            it["domain"]?.listableItems?.map { item -> item.jsonPrimitive.content } == listOf("default-resolve.example")
        }

        assertEquals(true, routeOnlyRule["route_only"]?.jsonPrimitive?.content?.toBooleanStrict())
        assertEquals(null, defaultRule["route_only"])
    }

    @Test
    fun `buildConfig should emit bypass action with proxy fallback and without dns bypass action`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "bypass-kernel",
                domains = "full:bypass.example",
                action = SingBoxConstants.ACTION_BYPASS,
            ),
        )

        val result = buildConfig(proxy)
        val bypassRule = parseRouteRules(result).first {
            it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_BYPASS
        }

        assertEquals("main", bypassRule["outbound"]?.jsonPrimitive?.content)
        assertEquals(
            listOf("bypass.example"),
            bypassRule["domain"]!!.listableItems.map { it.jsonPrimitive.content },
        )
        assertEquals(
            -1,
            parseDnsRules(result).indexOfFirst {
                it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_BYPASS
            },
        )
    }

    @Test
    fun `buildConfig should emit bypass fallback outbound when set`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        val fallback = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "fallback",
            host = "2.2.2.2",
            port = 2080,
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "bypass-custom-fallback",
                domains = "full:custom-fallback.example",
                action = SingBoxConstants.ACTION_BYPASS,
                outbound = fallback.id,
            ),
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "bypass-proxy-fallback",
                domains = "full:proxy-fallback.example",
                action = SingBoxConstants.ACTION_BYPASS,
                outbound = RuleEntity.OUTBOUND_PROXY,
            ),
        )

        val routeRules = parseRouteRules(buildConfig(proxy))
        fun ruleFor(domain: String) = routeRules.first {
            it["domain"]?.listableItems?.map { item -> item.jsonPrimitive.content } == listOf(domain)
        }

        assertEquals(
            "fallback",
            ruleFor("custom-fallback.example")["outbound"]?.jsonPrimitive?.content,
        )
        assertEquals(
            "main",
            ruleFor("proxy-fallback.example")["outbound"]?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `buildConfig should only add bridge outbound when a bridge rule exists`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        assertEquals(null, parseOutbounds(buildConfig(proxy))[TAG_BRIDGE])

        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "bridge",
                domains = "full:bridge.example",
                outbound = RuleEntity.OUTBOUND_BRIDGE,
            ),
        )

        assertEquals(
            SingBoxConstants.TYPE_BRIDGE,
            parseOutbounds(buildConfig(proxy))[TAG_BRIDGE]?.get("type")?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `buildConfig should preserve request dns rule set when ip dns rule set needs response matching`() =
        runBlocking {
            disableFakeDns()

            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = createSocksProxy(
                groupId = group.id,
                order = 1,
                name = "main",
                host = "1.1.1.1",
                port = 1080,
            )
            ProfileManager.createRule(
                RuleEntity(
                    enabled = true,
                    name = "dns-mixed-set",
                    domains = "set+dns:custom-domain-set",
                    ip = "set+dns:custom-ip-set",
                    outbound = RuleEntity.OUTBOUND_DIRECT,
                ),
            )

            val dnsRules = parseDnsRules(buildConfig(proxy))
            val evaluateIndex = dnsRules.indexOfFirst {
                it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_EVALUATE
            }

            assertTrue(evaluateIndex >= 0)

            val evaluateRule = dnsRules[evaluateIndex]
            assertEquals(
                listOf("custom-domain-set"),
                evaluateRule["rule_set"]!!.listableItems.map { it.jsonPrimitive.content },
            )
            assertEquals(null, evaluateRule["match_response"])

            val responseRule = dnsRules[evaluateIndex + 1]
            assertEquals("true", responseRule["match_response"]?.jsonPrimitive?.content)
            assertEquals(
                listOf("custom-domain-set", "custom-ip-set"),
                responseRule["rule_set"]!!.listableItems.map { it.jsonPrimitive.content },
            )
        }

    @Test
    fun `buildConfig with one remote and one direct DNS keeps single server tags`() = runBlocking {
        disableFakeDns()
        DataStore.remoteDns.set("tcp://1.1.1.1")
        DataStore.directDns.set("local")

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        createClashModeRule(RuleEntity.MODE_GLOBAL, RuleEntity.OUTBOUND_PROXY)
        createClashModeRule(RuleEntity.MODE_DIRECT, RuleEntity.OUTBOUND_DIRECT)

        val result = buildConfig(proxy)
        val dnsServers = parseDnsServers(result)
        val dnsRules = parseDnsRules(result)

        assertNotNull(dnsServers[TAG_DNS_REMOTE])
        assertNotNull(dnsServers[TAG_DNS_DIRECT])
        assertEquals(null, dnsServers["$TAG_DNS_REMOTE-1"])
        assertEquals(null, dnsServers["$TAG_DNS_DIRECT-1"])
        assertEquals(TAG_DNS_REMOTE, parseDnsFinal(result))
        assertEquals(
            -1,
            dnsRules.indexOfFirst { it["race"]?.jsonPrimitive?.boolean == true },
        )
        val globalRule = dnsRules.first {
            it["clash_mode"]?.jsonPrimitive?.content == RuleEntity.MODE_GLOBAL
        }
        assertEquals(TAG_DNS_REMOTE, globalRule["server"]?.jsonPrimitive?.content)
        assertEquals(SingBoxConstants.ACTION_ROUTE, globalRule["action"]?.jsonPrimitive?.content)
        val directRule = dnsRules.first {
            it["clash_mode"]?.jsonPrimitive?.content == RuleEntity.MODE_DIRECT
        }
        assertEquals(TAG_DNS_DIRECT, directRule["server"]?.jsonPrimitive?.content)
        assertEquals(SingBoxConstants.ACTION_ROUTE, directRule["action"]?.jsonPrimitive?.content)
    }

    @Test
    fun `buildConfig with two remote DNS servers races them`() = runBlocking {
        disableFakeDns()
        DataStore.remoteDns.set("1.1.1.1\n8.8.8.8")
        DataStore.directDns.set("local")

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        createClashModeRule(RuleEntity.MODE_GLOBAL, RuleEntity.OUTBOUND_PROXY)

        val result = buildConfig(proxy)
        val dnsServers = parseDnsServers(result)
        val dnsRules = parseDnsRules(result)
        val remote1 = "$TAG_DNS_REMOTE-1"

        assertEquals("main", dnsServers[TAG_DNS_REMOTE]?.get("detour")?.jsonPrimitive?.content)
        assertEquals("main", dnsServers[remote1]?.get("detour")?.jsonPrimitive?.content)
        assertEquals(TAG_DNS_REMOTE, parseDnsFinal(result))

        val lastRules = dnsRules.takeLast(4)
        assertRaceBlock(lastRules, listOf(TAG_DNS_REMOTE, remote1))
        lastRules.take(2).forEach { rule ->
            assertEquals(null, rule["clash_mode"])
            assertEquals(null, rule["domain"])
        }

        val globalStart = dnsRules.indexOfFirst {
            it["clash_mode"]?.jsonPrimitive?.content == RuleEntity.MODE_GLOBAL
        }
        assertTrue(globalStart >= 0)
        val globalBlock = dnsRules.subList(globalStart, globalStart + 4)
        assertRaceBlock(globalBlock, listOf(TAG_DNS_REMOTE, remote1))
        globalBlock.take(2).forEach { rule ->
            assertEquals(
                RuleEntity.MODE_GLOBAL,
                rule["clash_mode"]?.jsonPrimitive?.content,
            )
        }
        globalBlock.takeLast(2).forEach { rule ->
            assertEquals(null, rule["clash_mode"])
            assertEquals(null, rule["server"])
        }
    }

    @Test
    fun `buildConfig with two direct DNS servers races them`() = runBlocking {
        disableFakeDns()
        DataStore.remoteDns.set("1.1.1.1")
        DataStore.directDns.set("1.0.0.1\n8.8.4.4")

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "proxy.example.com",
            port = 1080,
        )
        createClashModeRule(RuleEntity.MODE_DIRECT, RuleEntity.OUTBOUND_DIRECT)

        val result = buildConfig(proxy)
        val dnsServers = parseDnsServers(result)
        val dnsRules = parseDnsRules(result)
        val direct1 = "$TAG_DNS_DIRECT-1"

        assertNotNull(dnsServers[TAG_DNS_DIRECT])
        assertNotNull(dnsServers[direct1])

        val forceStart = dnsRules.indexOfFirst { rule ->
            rule["domain"]?.listableItems?.any { it.jsonPrimitive.content == "proxy.example.com" } == true
        }
        assertTrue(forceStart >= 0)
        val forceBlock = dnsRules.subList(forceStart, forceStart + 4)
        assertRaceBlock(forceBlock, listOf(TAG_DNS_DIRECT, direct1))
        forceBlock.take(2).forEach { rule ->
            assertTrue(
                rule["domain"]!!.listableItems.map { it.jsonPrimitive.content }
                    .contains("proxy.example.com"),
            )
        }
        forceBlock.takeLast(2).forEach { rule ->
            assertEquals(null, rule["domain"])
        }

        val directModeStart = dnsRules.indexOfFirst {
            it["clash_mode"]?.jsonPrimitive?.content == RuleEntity.MODE_DIRECT
        }
        assertTrue(directModeStart >= 0)
        val directModeBlock = dnsRules.subList(directModeStart, directModeStart + 4)
        assertRaceBlock(directModeBlock, listOf(TAG_DNS_DIRECT, direct1))
        directModeBlock.take(2).forEach { rule ->
            assertEquals(
                RuleEntity.MODE_DIRECT,
                rule["clash_mode"]?.jsonPrimitive?.content,
            )
        }
        directModeBlock.takeLast(2).forEach { rule ->
            assertEquals(null, rule["clash_mode"])
        }
    }

    @Test
    fun `buildConfig should race request-based proxy DNS rules across remote servers`() =
        runBlocking {
            disableFakeDns()
            DataStore.remoteDns.set("1.1.1.1\n8.8.8.8")
            DataStore.directDns.set("local")

            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = createSocksProxy(
                groupId = group.id,
                order = 1,
                name = "main",
                host = "1.1.1.1",
                port = 1080,
            )
            ProfileManager.createRule(
                RuleEntity(
                    enabled = true,
                    name = "dns-domains-proxy",
                    domains = "full:example.com\ndomain:example.org",
                    outbound = RuleEntity.OUTBOUND_PROXY,
                ),
            )

            val dnsRules = parseDnsRules(buildConfig(proxy))
            val start = dnsRules.indexOfFirst { rule ->
                rule["domain"]?.listableItems?.map { it.jsonPrimitive.content } == listOf("example.com")
            }
            assertTrue(start >= 0)
            val block = dnsRules.subList(start, start + 4)
            assertRaceBlock(block, listOf(TAG_DNS_REMOTE, "$TAG_DNS_REMOTE-1"))
            block.take(2).forEach { rule ->
                assertEquals(
                    listOf("example.com"),
                    rule["domain"]!!.listableItems.map { it.jsonPrimitive.content },
                )
                assertEquals(
                    listOf("example.org"),
                    rule["domain_suffix"]!!.listableItems.map { it.jsonPrimitive.content },
                )
            }
            block.takeLast(2).forEach { rule ->
                assertEquals(null, rule["domain"])
                assertEquals(null, rule["domain_suffix"])
            }
        }

    @Test
    fun `buildConfig should route request-based proxy DNS rules to fake DNS without racing`() =
        runBlocking {
            DataStore.enableFakeDns.set(true)
            DataStore.fakeDNSForAll.set(false)
            DataStore.remoteDns.set("1.1.1.1\n8.8.8.8")
            DataStore.directDns.set("local")

            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = createSocksProxy(
                groupId = group.id,
                order = 1,
                name = "main",
                host = "1.1.1.1",
                port = 1080,
            )
            ProfileManager.createRule(
                RuleEntity(
                    enabled = true,
                    name = "dns-domains-proxy",
                    domains = "full:example.com\ndomain:example.org",
                    outbound = RuleEntity.OUTBOUND_PROXY,
                ),
            )

            val dnsRules = parseDnsRules(buildConfig(proxy))
            val rule = dnsRules.first {
                it["domain"]?.listableItems?.map { item -> item.jsonPrimitive.content } ==
                    listOf("example.com")
            }
            assertEquals(TAG_DNS_FAKE, rule["server"]?.jsonPrimitive?.content)
            assertEquals(null, rule["race"])
            assertEquals(
                -1,
                dnsRules.indexOfFirst {
                    it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_EVALUATE &&
                        it["domain"] != null
                },
            )
        }

    @Test
    fun `buildConfig should answer HTTPS and SVCB queries empty only with fake DNS`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = createSocksProxy(
                groupId = group.id,
                order = 1,
                name = "main",
                host = "1.1.1.1",
                port = 1080,
            )

            suspend fun svcbRule() = parseDnsRules(buildConfig(proxy)).firstOrNull {
                it["query_type"]?.listableItems?.map { item -> item.jsonPrimitive.content } ==
                    listOf("HTTPS", "SVCB")
            }

            DataStore.enableFakeDns.set(false)
            assertEquals(null, svcbRule())

            DataStore.enableFakeDns.set(true)
            val rule = svcbRule()!!
            assertEquals(SingBoxConstants.ACTION_PREDEFINED, rule["action"]?.jsonPrimitive?.content)
            assertEquals(SingBoxConstants.RCODE_NOERROR, rule["rcode"]?.jsonPrimitive?.content)
        }

    @Test
    fun `buildConfig should keep response-based DNS rules un-raced with two remotes`() =
        runBlocking {
            disableFakeDns()
            DataStore.remoteDns.set("1.1.1.1\n8.8.8.8")
            DataStore.directDns.set("local")

            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = createSocksProxy(
                groupId = group.id,
                order = 1,
                name = "main",
                host = "1.1.1.1",
                port = 1080,
            )
            ProfileManager.createRule(
                RuleEntity(
                    enabled = true,
                    name = "dns-geoip-proxy",
                    ip = "set+dns:geoip-cn",
                    outbound = RuleEntity.OUTBOUND_PROXY,
                ),
            )

            val dnsRules = parseDnsRules(buildConfig(proxy))
            val evaluateIndex = dnsRules.indexOfFirst {
                it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_EVALUATE &&
                    it["tag"] == null
            }
            assertTrue(evaluateIndex >= 0)
            val evaluateRule = dnsRules[evaluateIndex]
            assertEquals(TAG_DNS_REMOTE, evaluateRule["server"]?.jsonPrimitive?.content)
            assertEquals(null, evaluateRule["tag"])

            val responseRule = dnsRules[evaluateIndex + 1]
            assertEquals(
                SingBoxConstants.ACTION_RESPOND,
                responseRule["action"]?.jsonPrimitive?.content,
            )
            assertEquals("true", responseRule["match_response"]?.jsonPrimitive?.content)
            assertEquals(null, responseRule["server"])
            assertEquals(null, responseRule["race"])
            assertEquals(
                listOf("geoip-cn"),
                responseRule["rule_set"]!!.listableItems.map { it.jsonPrimitive.content },
            )
        }

    @Test
    fun `chain traffic covers every hop and the chain itself`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val exit = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "exit",
            host = "1.1.1.1",
            port = 1081,
        )
        val entry = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "entry",
            host = "2.2.2.2",
            port = 1082,
        )
        val chain = createChain(
            groupId = group.id,
            order = 3,
            name = "chain",
            proxies = listOf(exit.id, entry.id),
        )

        val result = buildConfig(chain, forTest = true)

        assertEquals("entry", result.metadata.mainTag)
        assertEquals(
            setOf(entry.id, exit.id, chain.id),
            result.metadata.trafficProfiles.mapTo(HashSet()) { it.id },
        )
        assertEquals(
            mapOf(
                "entry" to TrafficNode(
                    profileIDs = setOf(entry.id, chain.id),
                    detour = "exit",
                ),
                "exit" to TrafficNode(profileIDs = setOf(exit.id, chain.id)),
            ),
            result.metadata.trafficGraph,
            "both hops earn traffic for the chain that owns them",
        )
    }

    @Test
    fun `proxy set gates every member branch by its selection`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val memberExit = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "member-exit",
            host = "1.1.1.1",
            port = 1081,
        )
        val memberEntry = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "member-entry",
            host = "2.2.2.2",
            port = 1082,
        )
        val memberChain = createChain(
            groupId = group.id,
            order = 3,
            name = "member-chain",
            proxies = listOf(memberExit.id, memberEntry.id),
        )
        val plainMember = createSocksProxy(
            groupId = group.id,
            order = 4,
            name = "plain-member",
            host = "3.3.3.3",
            port = 1083,
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 5,
            name = "set-main",
            proxies = listOf(memberChain.id, plainMember.id),
        )

        val result = buildConfig(proxySet, forTest = true)

        assertEquals("set-main", result.metadata.mainTag)
        assertEquals(
            setOf(proxySet.id, memberChain.id, memberEntry.id, memberExit.id, plainMember.id),
            result.metadata.trafficProfiles.mapTo(HashSet()) { it.id },
        )

        assertEquals(
            mapOf(
                "set-main" to TrafficNode(
                    profileIDs = setOf(proxySet.id),
                    memberTags = listOf("member-entry", "plain-member"),
                ),
                "member-entry" to TrafficNode(
                    profileIDs = setOf(memberEntry.id, memberChain.id),
                    detour = "member-exit",
                ),
                "member-exit" to TrafficNode(
                    profileIDs = setOf(memberExit.id, memberChain.id),
                ),
                "plain-member" to TrafficNode(profileIDs = setOf(plainMember.id)),
            ),
            result.metadata.trafficGraph,
        )
    }

    @Test
    fun `buildConfig should suspend endpoints a proxy set may leave unselected`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val first = createOpenVPNProxy(
            groupId = group.id,
            order = 1,
            name = "vpn-first",
            host = "first.example.com",
        )
        val second = createOpenVPNProxy(
            groupId = group.id,
            order = 2,
            name = "vpn-second",
            host = "second.example.com",
        )
        val proxySet = createProxySet(
            groupId = group.id,
            order = 3,
            name = "set",
            proxies = listOf(first.id, second.id),
        )

        val endpoints = parseEndpoints(buildConfig(proxySet))

        assertEquals(true, endpoints["vpn-first"]!!["on_demand"]?.jsonPrimitive?.boolean)
        assertEquals(true, endpoints["vpn-second"]!!["on_demand"]?.jsonPrimitive?.boolean)
    }

    @Test
    fun `buildConfig should keep a directly used endpoint always connected`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = createOpenVPNProxy(
            groupId = group.id,
            order = 1,
            name = "vpn",
            host = "vpn.example.com",
        )

        assertEquals(null, parseEndpoints(buildConfig(proxy))["vpn"]!!["on_demand"])
    }

    @Test
    fun `buildConfig for test lets a directly used endpoint connect on demand`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = createOpenVPNProxy(
            groupId = group.id,
            order = 1,
            name = "vpn",
            host = "vpn.example.com",
        )

        val endpoints = parseEndpoints(buildConfig(proxy, forTest = true))

        assertEquals(true, endpoints["vpn"]!!["on_demand"]?.jsonPrimitive?.boolean)
    }

    @Test
    fun `buildConfig should keep an endpoint exit shared by every member connected`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)

            val exit = createOpenVPNProxy(
                groupId = group.id,
                order = 1,
                name = "vpn",
                host = "vpn.example.com",
            )
            val first = createSocksProxy(
                groupId = group.id,
                order = 2,
                name = "first",
                host = "1.1.1.1",
                port = 1081,
            )
            val second = createSocksProxy(
                groupId = group.id,
                order = 3,
                name = "second",
                host = "2.2.2.2",
                port = 1082,
            )
            val proxySet = createProxySet(
                groupId = group.id,
                order = 4,
                name = "set",
                proxies = listOf(first.id, second.id),
            )
            val chain = createChain(
                groupId = group.id,
                order = 5,
                name = "chain",
                proxies = listOf(exit.id, proxySet.id),
            )

            assertEquals(null, parseEndpoints(buildConfig(chain))["vpn"]!!["on_demand"])
        }

    @Test
    fun `buildConfig without outbound DNS resolves server addresses by direct DNS`() = runBlocking {
        disableFakeDns()

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "server.example.com",
            port = 1080,
        )

        val result = buildConfig(proxy)

        assertEquals(null, parseDnsServers(result)[TAG_DNS_OUTBOUND])
        assertEquals(
            TAG_DNS_DIRECT,
            serverDomainRule(result, "server.example.com")["server"]?.jsonPrimitive?.content,
        )
        assertEquals(TAG_DNS_DIRECT, domainResolverServerOf(result, "main"))
    }

    @Test
    fun `buildConfig with group outbound DNS resolves server addresses by it`() = runBlocking {
        disableFakeDns()

        val group = ProxyGroup(name = "group", outboundDns = "tcp://1.1.1.1").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "server.example.com",
            port = 1080,
        )

        val result = buildConfig(proxy)
        val server = assertNotNull(parseDnsServers(result)[TAG_DNS_OUTBOUND])

        assertEquals(SingBoxConstants.DNS_TYPE_TCP, server["type"]?.jsonPrimitive?.content)
        assertEquals("1.1.1.1", server["server"]?.jsonPrimitive?.content)
        assertEquals(null, server["detour"])
        assertEquals(
            TAG_DNS_LOCAL,
            server["domain_resolver"]?.resolverServer,
        )
        assertEquals(
            TAG_DNS_OUTBOUND,
            serverDomainRule(result, "server.example.com")["server"]?.jsonPrimitive?.content,
        )
        assertEquals(TAG_DNS_OUTBOUND, domainResolverServerOf(result, "main"))
    }

    @Test
    fun `buildConfig keeps group outbound DNS server referenced by an IP server outbound`() =
        runBlocking {
            disableFakeDns()

            val group = ProxyGroup(name = "group", outboundDns = "tcp://1.1.1.1").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = createSocksProxy(
                groupId = group.id,
                order = 1,
                name = "main",
                host = "192.0.2.1",
                port = 1080,
            )

            val result = buildConfig(proxy)

            assertNotNull(parseDnsServers(result)[TAG_DNS_OUTBOUND])
            assertEquals(TAG_DNS_OUTBOUND, domainResolverServerOf(result, "main"))
        }

    @Test
    fun `buildConfig gives each group its own outbound DNS server`() = runBlocking {
        disableFakeDns()

        val sharedGroup = ProxyGroup(name = "shared", outboundDns = "tcp://1.1.1.1")
            .applyDefaultValues()
        sharedGroup.id = SagerDatabase.groupDao.createGroup(sharedGroup)
        val otherGroup = ProxyGroup(name = "other", outboundDns = "tcp://8.8.8.8").applyDefaultValues()
        otherGroup.id = SagerDatabase.groupDao.createGroup(otherGroup)

        val exit = createSocksProxy(
            groupId = sharedGroup.id,
            order = 1,
            name = "exit",
            host = "exit.example.com",
            port = 1080,
        )
        val front = createSocksProxy(
            groupId = otherGroup.id,
            order = 2,
            name = "front",
            host = "front.example.com",
            port = 1080,
        )
        val chain = createChain(
            groupId = sharedGroup.id,
            order = 3,
            name = "chain",
            proxies = listOf(exit.id, front.id),
        )

        val result = buildConfig(chain)
        val servers = parseDnsServers(result)

        fun serverAddressOf(domain: String): String? {
            val tag = serverDomainRule(result, domain)["server"]!!.jsonPrimitive.content
            assertTrue(tag.startsWith(TAG_DNS_OUTBOUND))
            return assertNotNull(servers[tag])["server"]?.jsonPrimitive?.content
        }

        assertEquals("1.1.1.1", serverAddressOf("exit.example.com"))
        assertEquals("8.8.8.8", serverAddressOf("front.example.com"))
    }

    private fun domainResolverServerOf(result: ConfigBuildResult, outboundTag: String) =
        assertNotNull(parseOutbounds(result)[outboundTag])["domain_resolver"]?.resolverServer

    private fun serverDomainRule(result: ConfigBuildResult, domain: String) =
        parseDnsRules(result).first { rule ->
            rule["domain"]?.listableItems?.any { it.jsonPrimitive.content == domain } == true
        }

    @Test
    fun `buildConfig should relay a shadowquic plugin internally in test mode`() = runBlocking {
        DataStore.providerShadowQUIC.set(ProtocolProvider.PLUGIN)
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
            ShadowQUICBean().apply {
                name = "shadowquic"
                serverAddress = "server.example.com"
                serverPort = 8443
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

        // The URL test instance always routes plugins through the internal relay.
        val result = buildConfig(proxy, forTest = true)
        assertTrue(parseInbounds(result).none { it["type"]?.jsonPrimitive?.content == SingBoxConstants.TYPE_DIRECT })
        assertNull(plugin(result)["direct"])
        assertEquals("server.example.com", plugin(result)["server"]?.jsonPrimitive?.content)
        assertEquals(8443, plugin(result)["server_port"]?.jsonPrimitive?.int)
        val outbound = Json.parseToJsonElement(plugin(result).getValue("config").jsonPrimitive.content)
            .jsonObject["outbound"]!!.jsonObject
        assertEquals("{{final_addr}}", outbound["addr"]?.jsonPrimitive?.content)
        assertEquals("server.example.com", outbound["server-name"]?.jsonPrimitive?.content)
    }

    @Test
    fun `buildConfig should pre-resolve sunnyquic extra path domains and ignore bind-addr`() = runBlocking {
        DataStore.serviceMode.set(Key.MODE_PROXY)
        disableFakeDns()
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)

        val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
            ShadowQUICBean().apply {
                name = "sunnyquic"
                serverAddress = "primary.example.com"
                serverPort = 443
                subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
                extraPaths = listOf(
                    "  extra-one.example.com:8443  ",
                    "eth0 -> extra-two.example.com:8443",
                    "[::]:0 -> [2606:4700:4700::1111]:443",
                    "1.1.1.1:443",
                ).joinToString("\n")
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

        val result = buildConfig(proxy)

        assertNotNull(serverDomainRule(result, "primary.example.com"))
        assertNotNull(serverDomainRule(result, "extra-one.example.com"))
        assertNotNull(serverDomainRule(result, "extra-two.example.com"))
        val allDomains = parseDnsRules(result)
            .flatMap { it["domain"]?.listableItems.orEmpty() }
            .map { it.jsonPrimitive.content }
        assertFalse("eth0" in allDomains)
        assertFalse("2606:4700:4700::1111" in allDomains)
        assertFalse("1.1.1.1" in allDomains)
    }

    @Test
    fun `buildConfig should switch shadowquic and sunnyquic between core and plugin via providerShadowQUIC`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)

            val shadowQUIC = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                ShadowQUICBean().apply {
                    name = "shadowquic-core"
                    serverAddress = "sq.example.com"
                    serverPort = 8443
                    username = "user"
                    password = "pass"
                    sni = "sni.example.com"
                    subProtocol = ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC
                }.applyDefaultValues(),
            )
            shadowQUIC.id = SagerDatabase.proxyDao.addProxy(shadowQUIC)

            val sunnyQUIC = ProxyEntity(groupId = group.id, userOrder = 2).putBean(
                ShadowQUICBean().apply {
                    name = "sunnyquic-core"
                    serverAddress = "sunny.example.com"
                    serverPort = 443
                    username = "user"
                    password = "pass"
                    sni = "sni.example.com"
                    subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
                    extraPaths = "eth0 -> extra.example.com:8443"
                    maxPaths = 1
                }.applyDefaultValues(),
            )
            sunnyQUIC.id = SagerDatabase.proxyDao.addProxy(sunnyQUIC)

            DataStore.providerShadowQUIC.set(ProtocolProvider.CORE)

            val shadowCoreResult = buildConfig(shadowQUIC, forTest = true)
            assertTrue(plugins(shadowCoreResult).isEmpty())
            val shadowOutbound = assertNotNull(parseOutbounds(shadowCoreResult)["shadowquic-core"])
            assertEquals(SingBoxConstants.TYPE_SHADOWQUIC, shadowOutbound["type"]?.jsonPrimitive?.content)
            assertEquals("sq.example.com", shadowOutbound["server"]?.jsonPrimitive?.content)
            assertEquals(8443, shadowOutbound["server_port"]?.jsonPrimitive?.int)
            val shadowJls = shadowOutbound["tls"]!!.jsonObject["jls"]!!.jsonObject
            assertEquals("user", shadowJls["username"]?.jsonPrimitive?.content)
            assertEquals("pass", shadowJls["password"]?.jsonPrimitive?.content)

            val sunnyCoreResult = buildConfig(sunnyQUIC, forTest = true)
            assertTrue(plugins(sunnyCoreResult).isEmpty())
            val sunnyOutbound = assertNotNull(parseOutbounds(sunnyCoreResult)["sunnyquic-core"])
            assertEquals(SingBoxConstants.TYPE_SUNNYQUIC, sunnyOutbound["type"]?.jsonPrimitive?.content)
            assertEquals("sunny.example.com", sunnyOutbound["server"]?.jsonPrimitive?.content)
            assertEquals(2, sunnyOutbound["max_paths"]?.jsonPrimitive?.int)
            val sunnyExtra = sunnyOutbound["extra_paths"]!!.jsonArray.single().jsonObject
            assertEquals("extra.example.com", sunnyExtra["server"]?.jsonPrimitive?.content)
            assertEquals(8443, sunnyExtra["server_port"]?.jsonPrimitive?.int)
            assertEquals("eth0", sunnyExtra["bind_interface"]?.jsonPrimitive?.content)

            DataStore.providerShadowQUIC.set(ProtocolProvider.PLUGIN)

            val shadowPluginResult = buildConfig(shadowQUIC, forTest = true)
            assertEquals(SingBoxConstants.TYPE_PLUGIN, plugin(shadowPluginResult)["type"]?.jsonPrimitive?.content)
            assertNotNull(shadowPluginResult.metadata.pluginRuntime)

            val sunnyPluginResult = buildConfig(sunnyQUIC, forTest = true)
            assertEquals(SingBoxConstants.TYPE_PLUGIN, plugin(sunnyPluginResult)["type"]?.jsonPrimitive?.content)
            assertNotNull(sunnyPluginResult.metadata.pluginRuntime)
        }

    @Test
    fun `buildConfig should let a first-hop juicity plugin protect its sockets under VPN`() = runBlocking {
        DataStore.serviceMode.set(Key.MODE_VPN)
        DataStore.tunAutoRedirect.set(true)
        usePluginForJuicity()

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createJuicityProxy(groupId = group.id, order = 1)

        val result = buildConfig(proxy)
        assertTrue(
            parseRouteRules(result).none {
                it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_BYPASS
            },
        )

        if (PlatformInfo.isAndroid || PlatformInfo.isLinux) {
            assertEquals("true", plugin(result)["protect"]?.jsonPrimitive?.content)
            assertEquals("true", plugin(result)["direct"]?.jsonPrimitive?.content)
        } else {
            assertNull(plugin(result)["protect"])
            assertNull(plugin(result)["direct"])
        }
        assertTrue(parseInbounds(result).none { it["type"]?.jsonPrimitive?.content == SingBoxConstants.TYPE_DIRECT })
    }

    @Test
    fun `buildConfig should run the protect service under VPN`() = runBlocking {
        DataStore.serviceMode.set(Key.MODE_VPN)

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        val protectServices = parseServicesOrEmpty(buildConfig(proxy)).filter {
            it["type"]?.jsonPrimitive?.content == SingBoxConstants.TYPE_PROTECT
        }

        assertEquals(protectPath, protectServices.single()["path"]?.jsonPrimitive?.content)
    }

    @Test
    fun `buildConfig should verify protect peers unless apps may bypass the VPN`() = runBlocking {
        DataStore.serviceMode.set(Key.MODE_VPN)

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        suspend fun verifyPeer(allowAppsBypassVpn: Boolean): Boolean? {
            DataStore.allowAppsBypassVpn.set(allowAppsBypassVpn)
            return parseServicesOrEmpty(buildConfig(proxy)).single {
                it["type"]?.jsonPrimitive?.content == SingBoxConstants.TYPE_PROTECT
            }["verify_peer"]?.jsonPrimitive?.boolean
        }

        assertEquals(true, verifyPeer(allowAppsBypassVpn = false))
        assertEquals(false, verifyPeer(allowAppsBypassVpn = true))
    }

    @Test
    fun `buildConfig should map a juicity plugin that continues into a chain`() = runBlocking {
        DataStore.serviceMode.set(Key.MODE_VPN)
        usePluginForJuicity()

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val juicity = createJuicityProxy(groupId = group.id, order = 1)
        val firstHop = createSocksProxy(
            groupId = group.id,
            order = 2,
            name = "first-hop",
            host = "2.2.2.2",
            port = 1080,
        )
        val chain = createChain(
            groupId = group.id,
            order = 3,
            name = "main-chain",
            // The first hop dials the server; juicity reaches it through the first hop.
            proxies = listOf(firstHop.id, juicity.id),
        )

        val result = buildConfig(chain)

        // Its traffic goes through the internal relay to the next hop, so it must not bypass the VPN.
        assertNull(plugin(result)["protect"])
        assertNull(plugin(result)["direct"])
        assertEquals("first-hop", plugin(result)["detour"]?.jsonPrimitive?.content)
    }

    @Test
    fun `buildConfig should map a plugin whose protect client is Android-only off Android under VPN`() = runBlocking {
        DataStore.providerMieru.set(ProtocolProvider.PLUGIN)
        DataStore.serviceMode.set(Key.MODE_VPN)
        DataStore.tunAutoRedirect.set(false)

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
            MieruBean().apply {
                password = "test"
                name = "mieru"
                serverAddress = "1.1.1.1"
                serverPort = 8964
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

        val result = buildConfig(proxy)

        if (PlatformInfo.isAndroid) {
            assertEquals("true", plugin(result)["protect"]?.jsonPrimitive?.content)
            assertEquals("true", plugin(result)["direct"]?.jsonPrimitive?.content)
        } else {
            assertNull(plugin(result)["protect"])
            assertNull(plugin(result)["direct"])
        }
    }

    @Test
    fun `buildConfig should bypass unprotected plugin processes only with Linux tun auto redirect`() = runBlocking {
        DataStore.providerMieru.set(ProtocolProvider.PLUGIN)
        if (!PlatformInfo.isLinux) return@runBlocking
        DataStore.serviceMode.set(Key.MODE_VPN)
        DataStore.tunAutoRedirect.set(true)

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
            MieruBean().apply {
                password = "test"
                serverAddress = "1.1.1.1"
                serverPort = 8964
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)
        val directory = Files.createTempDirectory("husi-plugin-bypass").toFile()
        try {
            val executable = directory.resolve("mieru").apply {
                writeText("")
                check(setExecutable(true))
            }
            val link = directory.resolve("mieru-link")
            Files.createSymbolicLink(link.toPath(), executable.toPath())
            SagerDatabase.pluginDao.upsert(PluginEntity("mieru-plugin", link.absolutePath))

            val result = buildConfig(proxy)
            assertEquals("true", plugin(result)["direct"]?.jsonPrimitive?.content)
            assertEquals(8964, plugin(result)["server_port"]?.jsonPrimitive?.int)
            assertNull(plugin(result)["protect"])
            assertTrue(parseInbounds(result).none { it["type"]?.jsonPrimitive?.content == SingBoxConstants.TYPE_DIRECT })
            assertEquals(link.absolutePath, plugin(result)["command"]!!.jsonArray.first().jsonPrimitive.content)
            val bypass = parseRouteRules(result).first()
            assertEquals(SingBoxConstants.ACTION_BYPASS, bypass["action"]?.jsonPrimitive?.content)
            assertEquals(TAG_DIRECT, bypass["outbound"]?.jsonPrimitive?.content)
            assertEquals(
                listOf(executable.canonicalPath),
                bypass["process_path"]!!.listableItems.map { it.jsonPrimitive.content },
            )

            fun assertRelayed(result: ConfigBuildResult) {
                assertNull(plugin(result)["direct"])
                assertTrue(
                    parseRouteRules(result).none {
                        it["action"]?.jsonPrimitive?.content == SingBoxConstants.ACTION_BYPASS
                    },
                )
            }

            assertRelayed(buildConfig(proxy, forTest = true))
            DataStore.tunAutoRedirect.set(false)
            assertRelayed(buildConfig(proxy))
            DataStore.tunAutoRedirect.set(true)
            DataStore.serviceMode.set(Key.MODE_PROXY)
            assertRelayed(buildConfig(proxy))

            DataStore.serviceMode.set(Key.MODE_VPN)
            val firstHop = createSocksProxy(
                groupId = group.id,
                order = 2,
                name = "first-hop",
                host = "2.2.2.2",
                port = 1080,
            )
            val chain = createChain(
                groupId = group.id,
                order = 3,
                name = "plugin-chain",
                proxies = listOf(firstHop.id, proxy.id),
            )
            assertRelayed(buildConfig(chain))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `external templates preserve credentials and generate interoperable plugin requests`() = runBlocking {
        DataStore.providerMieru.set(ProtocolProvider.PLUGIN)
        DataStore.providerHysteria2.set(ProtocolProvider.PLUGIN)
        DataStore.providerNaive.set(ProtocolProvider.PLUGIN)
        DataStore.providerShadowQUIC.set(ProtocolProvider.PLUGIN)
        usePluginForJuicity()
        val group = ProxyGroup(name = "plugins").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val fixtures = System.getenv("HUSI_PLUGIN_FIXTURES")?.let(::File)
        val password = "test{{listen_port}}"
        for (bean in listOf(
            MieruBean().apply {
                username = "test"
                this.password = password
            },
            NaiveBean().apply {
                username = "test"
                this.password = password
            },
            HysteriaBean().apply {
                authPayload = password
                serverPorts = "9443"
            },
            JuicityBean().apply {
                uuid = "00000000-0000-4000-8000-000000000001"
                this.password = password
            },
            ShadowQUICBean().apply {
                username = "test"
                this.password = password
            },
        )) {
            bean.serverAddress = if (bean is HysteriaBean) "example.invalid" else "127.0.0.1"
            bean.serverPort = 9443
            bean.name = "插件-" + bean.pluginEntry().pluginId
            val entity = ProxyEntity(groupId = group.id).putBean(bean.applyDefaultValues())
            entity.id = SagerDatabase.proxyDao.addProxy(entity)
            val id = bean.pluginEntry().pluginId
            val binary = id.substringBefore("-plugin").removeSuffix("2")
            val path = fixtures?.resolve(binary)?.takeIf { it.canExecute() }?.absolutePath ?: executable
            SagerDatabase.pluginDao.upsert(PluginEntity(id, path))
            val result = buildConfig(entity, forTest = true)
            val plugin = plugin(result)
            val template = plugin.getValue("config").jsonPrimitive.content
            assertTrue("{{listen_" in template)
            assertTrue("{{final_" in template)
            if (bean !is NaiveBean) assertTrue(password in template)
            if (bean is HysteriaBean) {
                val tls = Json.parseToJsonElement(template).jsonObject.getValue("tls").jsonObject
                assertEquals(bean.serverAddress, tls.getValue("sni").jsonPrimitive.content)
            }
            assertNull(plugin["direct"])
            val runtime = assertNotNull(result.metadata.pluginRuntime)
            fixtures?.resolve("$binary.pb")?.writeBytes(
                StartServiceRequest(config = result.configJson, plugin_runtime = runtime).encode(),
            )
        }
    }

    @Test
    fun `buildConfig emits plugin outbound for CustomPluginBean`() = runBlocking {
        DataStore.serviceMode.set(Key.MODE_PROXY)

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
            CustomPluginBean().apply {
                name = "custom"
                executablePath = executable
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

        val result = buildConfig(proxy)
        val outbound = plugin(result)
        assertEquals(result.metadata.mainTag, outbound["tag"]?.jsonPrimitive?.content)
        assertNotNull(result.metadata.pluginRuntime)
        assertEquals("true", outbound["direct"]?.jsonPrimitive?.content)
        assertNull(plugin(result)["protect"])
        assertTrue(parseInbounds(result).none { it["type"]?.jsonPrimitive?.content == SingBoxConstants.TYPE_DIRECT })
    }

    @Test
    fun `buildConfig relays CustomPluginBean internally with server and without supportProtect`() =
        runBlocking {
            DataStore.serviceMode.set(Key.MODE_VPN)
            DataStore.tunAutoRedirect.set(false)

            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                CustomPluginBean().apply {
                    name = "custom-mapped"
                    executablePath = executable
                    serverAddress = "example.com"
                    serverPort = 443
                    supportProtect = false
                }.applyDefaultValues(),
            )
            proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

            val result = buildConfig(proxy)
            assertTrue(parseInbounds(result).none { it["type"]?.jsonPrimitive?.content == SingBoxConstants.TYPE_DIRECT })
            assertNull(plugin(result)["protect"])
            assertNull(plugin(result)["direct"])
            assertEquals("example.com", plugin(result)["server"]?.jsonPrimitive?.content)
            assertEquals(443, plugin(result)["server_port"]?.jsonPrimitive?.int)
            assertNotNull(plugin(result)["domain_resolver"])
        }

    @Test
    fun `buildConfig protects CustomPluginBean port and enables direct dial when supportProtect is true in VPN mode`() =
        runBlocking {
            DataStore.serviceMode.set(Key.MODE_VPN)

            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                CustomPluginBean().apply {
                    name = "custom-protect"
                    executablePath = executable
                    serverAddress = "1.1.1.1"
                    serverPort = 443
                    supportProtect = true
                }.applyDefaultValues(),
            )
            proxy.id = SagerDatabase.proxyDao.addProxy(proxy)

            val result = buildConfig(proxy, forTest = false)
            assertEquals("true", plugin(result)["protect"]?.jsonPrimitive?.content)
            assertEquals("true", plugin(result)["direct"]?.jsonPrimitive?.content)
            assertEquals(443, plugin(result)["server_port"]?.jsonPrimitive?.int)
            assertTrue(parseInbounds(result).none { it["type"]?.jsonPrimitive?.content == SingBoxConstants.TYPE_DIRECT })
        }

    @Test
    fun `buildConfig preserves plugin templates and keeps runtime data out of exports`() =
        runBlocking {
            DataStore.serviceMode.set(Key.MODE_VPN)
            DataStore.logLevel.set(3)

            val repository = resolveRepository()
            val tempDir = Files.createTempDirectory("husi-custom-plugin-spec").toFile()
            val caFile = repository.externalAssetsDir.resolve(PLUGIN_CA_FILE)
            val caFileIo = File(caFile.absolutePath())
            try {
                val executable = tempDir.resolve("my-plugin").apply {
                    writeText("#!/bin/sh\n")
                    if (!PlatformInfo.isWindows) {
                        check(setExecutable(true))
                    }
                }
                val caPem = "-----BEGIN CERTIFICATE-----\nMIIB\n-----END CERTIFICATE-----"
                caFile.writeString(caPem)

                val group = ProxyGroup(name = "group").applyDefaultValues()
                group.id = SagerDatabase.groupDao.createGroup(group)

                val withConfig = ProxyEntity(groupId = group.id, userOrder = 1).putBean(
                    CustomPluginBean().apply {
                        name = "custom-with-config"
                        executablePath = executable.absolutePath
                        serverAddress = "vpn.example.com"
                        serverPort = 8443
                        supportProtect = true
                        commandArgs = "--listen {{listen_addr}} --remote {{final_addr}} -c {{config}} --protect {{protect_path}}"
                        configFileName = "client.yaml"
                        config = "listen: {{listen_addr}}\nserver: {{server_host}}:{{server_port}}\nca: {{ca_path}}\ncache: {{cache_dir}}\nlog: {{log_level}}"
                        environment = "CA_PEM={{ca_content}}\nCFG_PATH={{config}}"
                    }.applyDefaultValues(),
                )
                withConfig.id = SagerDatabase.proxyDao.addProxy(withConfig)

                val result = buildConfig(withConfig)
                val spec = plugin(result)
                assertEquals(
                    listOf(executable.absolutePath, "--listen", "{{listen_addr}}", "--remote", "{{final_addr}}",
                        "-c", "{{config}}", "--protect", "{{protect_path}}"),
                    spec.getValue("command").jsonArray.map { it.jsonPrimitive.content },
                )
                assertEquals("{{ca_content}}", spec.getValue("environment").jsonObject["CA_PEM"]?.jsonPrimitive?.content)
                assertEquals(caPem, result.metadata.pluginRuntime?.ca_content)
                assertEquals("custom_client.yaml", spec["config_name"]?.jsonPrimitive?.content)
                assertEquals(withConfig.requireBean().let { (it as CustomPluginBean).config }, spec["config"]?.jsonPrimitive?.content)
                val exported = buildConfig(withConfig, forExport = true)
                assertNull(exported.metadata.pluginRuntime)
                assertFalse(exported.configJson.contains(executable.absolutePath))
                assertTrue(exported.configJson.contains("{{listen_addr}}"))

                val withoutConfig = ProxyEntity(groupId = group.id, userOrder = 2).putBean(
                    CustomPluginBean().apply {
                        name = "custom-no-config"
                        executablePath = executable.absolutePath
                        commandArgs = "--listen {{listen_addr}} --cfg {{config}}"
                        config = "   "
                        environment = "EMPTY_CFG={{config}}"
                    }.applyDefaultValues(),
                )
                withoutConfig.id = SagerDatabase.proxyDao.addProxy(withoutConfig)

                val noConfigResult = buildConfig(withoutConfig)
                val noConfigSpec = plugin(noConfigResult)
                assertEquals("{{config}}", noConfigSpec["command"]!!.jsonArray.last().jsonPrimitive.content)
                assertNull(noConfigSpec["config"])
            } finally {
                caFileIo.delete()
                tempDir.deleteRecursively()
            }
        }

    private suspend fun usePluginForJuicity() {
        DataStore.providerJuicity.set(ProtocolProvider.PLUGIN)
        // juicity falls back to the core with fake DNS: https://github.com/juicity/juicity/issues/140
        disableFakeDns()
    }

    private suspend fun createJuicityProxy(groupId: Long, order: Long): ProxyEntity {
        val proxy = ProxyEntity(groupId = groupId, userOrder = order).putBean(
            JuicityBean().apply {
                name = "juicity"
                serverAddress = "1.1.1.1"
                serverPort = 443
                uuid = "00000000-0000-0000-0000-000000000000"
                password = "password"
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)
        return proxy
    }

    private fun parseServicesOrEmpty(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["services"]
            ?.jsonArray
            ?.map { it.jsonObject }
            .orEmpty()

    private fun parseInbounds(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["inbounds"]!!
            .jsonArray
            .map { it.jsonObject }

    private fun parseOutbounds(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["outbounds"]!!
            .jsonArray
            .associateBy { it.jsonObject["tag"]!!.jsonPrimitive.content }
            .mapValues { it.value.jsonObject }

    private fun parseOutboundList(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["outbounds"]!!
            .jsonArray
            .map { it.jsonObject }

    private fun parseEndpoints(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["endpoints"]!!
            .jsonArray
            .associateBy { it.jsonObject["tag"]!!.jsonPrimitive.content }
            .mapValues { it.value.jsonObject }

    private fun parseDnsRules(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["dns"]!!
            .jsonObject["rules"]!!
            .jsonArray
            .map { it.jsonObject }

    private fun parseDnsFinal(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["dns"]!!
            .jsonObject["final"]!!.jsonPrimitive.content

    private suspend fun createClashModeRule(mode: String, outbound: Long) {
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "clash-mode-$mode",
                clashMode = mode,
                outbound = outbound,
            ),
        )
    }

    private fun assertRaceBlock(rules: List<JsonObject>, tags: List<String>) {
        assertEquals(tags.size * 2, rules.size)
        tags.forEachIndexed { index, tag ->
            val evaluate = rules[index]
            assertEquals(
                SingBoxConstants.ACTION_EVALUATE,
                evaluate["action"]?.jsonPrimitive?.content,
            )
            assertEquals(tag, evaluate["server"]?.jsonPrimitive?.content)
            assertEquals(tag, evaluate["tag"]?.jsonPrimitive?.content)
            val respond = rules[tags.size + index]
            assertEquals(
                SingBoxConstants.ACTION_RESPOND,
                respond["action"]?.jsonPrimitive?.content,
            )
            assertEquals(tag, respond["match_response"]?.jsonPrimitive?.content)
            assertEquals(true, respond["race"]?.jsonPrimitive?.boolean)
            assertEquals(null, respond["server"])
        }
    }

    @Test
    fun `buildConfig for export should resolve asset rule sets from their own URL`() = runBlocking {
        DataStore.rulesProvider.set(RuleProvider.OFFICIAL)
        SagerDatabase.assetDao.create(
            AssetEntity(
                name = "my-list.srs",
                url = "https://example.com/rules/my-list.srs",
            ),
        )

        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "asset-rule",
                domains = "set:my-list\nset:geosite-cn",
                outbound = RuleEntity.OUTBOUND_PROXY,
            ),
        )

        val ruleSets = parseRouteOptions(buildConfig(proxy, forExport = true))["rule_set"]!!.jsonArray
            .map { it.jsonObject }

        fun urlOf(tag: String) = ruleSets.first { ruleSet ->
            ruleSet["tag"]!!.listableItems.any { it.jsonPrimitive.content == tag }
        }["url"]!!.jsonPrimitive.content

        assertEquals("https://example.com/rules/{tag}.srs", urlOf("my-list"))
        assertEquals(
            "https://raw.githubusercontent.com/SagerNet/sing-geosite/rule-set-unstable/{tag}.srs",
            urlOf("geosite-cn"),
        )
    }

    @Test
    fun `buildConfig for export should route the default HTTP client to the main outbound`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val proxy = createSocksProxy(
                groupId = group.id,
                order = 1,
                name = "main",
                host = "1.1.1.1",
                port = 1080,
            )

            val result = buildConfig(proxy, forExport = true)
            val httpClients = Json.parseToJsonElement(result.configJson)
                .jsonObject["http_clients"]!!
                .jsonArray
                .map { it.jsonObject }

            assertEquals(1, httpClients.size)
            assertEquals(
                TAG_HTTP_CLIENT_DEFAULT,
                httpClients.single()["tag"]?.jsonPrimitive?.content,
            )
            assertEquals(
                result.metadata.mainTag,
                httpClients.single()["detour"]?.jsonPrimitive?.content,
            )
            assertEquals(
                TAG_HTTP_CLIENT_DEFAULT,
                parseRouteOptions(result)["default_http_client"]?.jsonPrimitive?.content,
            )
        }

    @Test
    fun `buildConfig for export sets certificate store for chrome and mozilla only`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val proxy = createSocksProxy(
            groupId = group.id,
            order = 1,
            name = "main",
            host = "1.1.1.1",
            port = 1080,
        )

        DataStore.certProvider.set(CertProvider.CHROME)
        val chromeCert = Json.parseToJsonElement(buildConfig(proxy, forExport = true).configJson)
            .jsonObject["certificate"]?.jsonObject
        assertEquals(SingBoxConstants.CERTIFICATE_STORE_CHROME, chromeCert?.get("store")?.jsonPrimitive?.content)

        DataStore.certProvider.set(CertProvider.MOZILLA)
        val mozillaCert = Json.parseToJsonElement(buildConfig(proxy, forExport = true).configJson)
            .jsonObject["certificate"]?.jsonObject
        assertEquals(SingBoxConstants.CERTIFICATE_STORE_MOZILLA, mozillaCert?.get("store")?.jsonPrimitive?.content)

        DataStore.certProvider.set(CertProvider.SYSTEM)
        val systemCert = Json.parseToJsonElement(buildConfig(proxy, forExport = true).configJson)
            .jsonObject["certificate"]?.jsonObject
        assertNull(systemCert?.get("store"))

        DataStore.certProvider.set(CertProvider.SYSTEM_AND_USER)
        val systemAndUserCert = Json.parseToJsonElement(buildConfig(proxy, forExport = true).configJson)
            .jsonObject["certificate"]?.jsonObject
        assertNull(systemAndUserCert?.get("store"))

        DataStore.certProvider.set(CertProvider.CHROME)
        val nonExportCert = Json.parseToJsonElement(buildConfig(proxy, forExport = false).configJson)
            .jsonObject["certificate"]
        assertNull(nonExportCert)
    }

    @Test
    fun `buildExportCertificateOptions includes sideloaded certificate on Android only`() = runBlocking {
        val tempDir = Files.createTempDirectory("husi-cert-test")
        try {
            val assetsDir = PlatformFile(tempDir.toFile())
            val pem = "-----BEGIN CERTIFICATE-----\nMIIB\n-----END CERTIFICATE-----"
            assetsDir.resolve(CUSTOM_CA_FILE).writeString(pem)

            val androidChrome = buildExportCertificateOptions(
                certProvider = CertProvider.CHROME,
                externalAssetsDir = assetsDir,
                isAndroid = true,
            )
            assertEquals(SingBoxConstants.CERTIFICATE_STORE_CHROME, androidChrome?.store)
            assertEquals(pem.lines(), androidChrome?.certificate?.toList())

            val androidSystem = buildExportCertificateOptions(
                certProvider = CertProvider.SYSTEM,
                externalAssetsDir = assetsDir,
                isAndroid = true,
            )
            assertNull(androidSystem?.store)
            assertEquals(pem.lines(), androidSystem?.certificate?.toList())

            val desktopSystem = buildExportCertificateOptions(
                certProvider = CertProvider.SYSTEM,
                externalAssetsDir = assetsDir,
                isAndroid = false,
            )
            assertNull(desktopSystem)
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `buildConfig should emit parameterized outbound reference for route rules`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val main = createSocksProxy(group.id, 1, "main", "127.0.0.1", 1080)
        val wg = createWireGuardProxy(group.id, 2, "wg", listOf("p0", "jp"))
        val ts = createTailscaleProxy(group.id, 3, "ts")
        val socks = createSocksProxy(group.id, 4, "plain", "1.1.1.1", 1081)

        SagerDatabase.rulesDao.createRule(
            RuleEntity(
                name = "wg-peer-rule",
                enabled = true,
                domains = "full:jp.example",
                outbound = wg.id,
                outboundParameters = OutboundRefParameters(peer = "jp").toJsonString(),
            ),
        )
        SagerDatabase.rulesDao.createRule(
            RuleEntity(
                name = "ts-exit-rule",
                enabled = true,
                domains = "full:us.example",
                outbound = ts.id,
                outboundParameters = OutboundRefParameters(exitNode = "us-exit").toJsonString(),
            ),
        )
        SagerDatabase.rulesDao.createRule(
            RuleEntity(
                name = "stale-params-rule",
                enabled = true,
                domains = "full:plain.example",
                outbound = socks.id,
                outboundParameters = OutboundRefParameters(peer = "stale").toJsonString(),
            ),
        )

        val result = buildConfig(main)
        val rules = parseRouteRules(result)
        fun ruleFor(domain: String) = rules.single {
            it["domain"]?.listableItems?.map { item -> item.jsonPrimitive.content } == listOf(domain)
        }

        val wgOutbound = ruleFor("jp.example")["outbound"]!!.jsonObject
        assertEquals("wg", wgOutbound["tag"]?.jsonPrimitive?.content)
        assertEquals("jp", wgOutbound["peer"]?.jsonPrimitive?.content)

        val tsOutbound = ruleFor("us.example")["outbound"]!!.jsonObject
        assertEquals("ts", tsOutbound["tag"]?.jsonPrimitive?.content)
        assertEquals("us-exit", tsOutbound["exit_node"]?.jsonPrimitive?.content)

        assertEquals("plain", ruleFor("plain.example")["outbound"]?.jsonPrimitive?.content)

        assertEquals(wg.id, result.metadata.tagToID["wg[peer=jp]"])
        assertEquals(ts.id, result.metadata.tagToID["ts[exit_node=us-exit]"])
        assertEquals(setOf(wg.id), result.metadata.trafficGraph["wg[peer=jp]"]?.profileIDs)
        assertEquals(setOf(ts.id), result.metadata.trafficGraph["ts[exit_node=us-exit]"]?.profileIDs)
    }

    @Test
    fun `buildConfig should emit single endpoint and parameterized members in proxy set`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val wg = createWireGuardProxy(group.id, 1, "wg", listOf("p0", "jp", "sg"))
            val ts = createTailscaleProxy(group.id, 2, "ts")

            val innerSet = ProxyEntity(groupId = group.id, userOrder = 3).putBean(
                ProxySetBean().apply {
                    name = "inner"
                    providers = listOf(
                        ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "sg")),
                    )
                }.applyDefaultValues(),
            )
            innerSet.id = SagerDatabase.proxyDao.addProxy(innerSet)

            val selector = ProxyEntity(groupId = group.id, userOrder = 4).putBean(
                ProxySetBean().apply {
                    name = "set"
                    management = ProxySetBean.MANAGEMENT_SELECTOR
                    providers = listOf(
                        ProxySetBean.Provider.Single(wg.id),
                        ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "p0")),
                        ProxySetBean.Provider.Single(wg.id, OutboundRefParameters(peer = "jp")),
                        ProxySetBean.Provider.Members(innerSet.id),
                        ProxySetBean.Provider.Single(ts.id, OutboundRefParameters(exitNode = "us")),
                    )
                }.applyDefaultValues(),
            )
            selector.id = SagerDatabase.proxyDao.addProxy(selector)

            val result = buildConfig(selector, forTest = true)
            val root = Json.parseToJsonElement(result.configJson).jsonObject
            val endpoints = root["endpoints"]!!.jsonArray.map { it.jsonObject }
            assertEquals(1, endpoints.count { it["tag"]?.jsonPrimitive?.content == "wg" })
            assertEquals(1, endpoints.count { it["tag"]?.jsonPrimitive?.content == "ts" })

            val setOutbounds = parseOutbounds(result)["set"]!!["outbounds"]!!.jsonArray
            assertEquals(4, setOutbounds.size)
            assertEquals("wg", setOutbounds[0].jsonPrimitive.content)
            assertEquals("wg", setOutbounds[1].jsonObject["tag"]?.jsonPrimitive?.content)
            assertEquals("jp", setOutbounds[1].jsonObject["peer"]?.jsonPrimitive?.content)
            assertEquals("wg", setOutbounds[2].jsonObject["tag"]?.jsonPrimitive?.content)
            assertEquals("sg", setOutbounds[2].jsonObject["peer"]?.jsonPrimitive?.content)
            assertEquals("ts", setOutbounds[3].jsonObject["tag"]?.jsonPrimitive?.content)
            assertEquals("us", setOutbounds[3].jsonObject["exit_node"]?.jsonPrimitive?.content)

            assertEquals(
                listOf("wg", "wg[peer=jp]", "wg[peer=sg]", "ts[exit_node=us]"),
                result.metadata.trafficGraph["set"]?.memberTags,
            )
            assertEquals(setOf(wg.id), result.metadata.trafficGraph["wg[peer=jp]"]?.profileIDs)
            assertEquals(setOf(ts.id), result.metadata.trafficGraph["ts[exit_node=us]"]?.profileIDs)
        }

    @Test
    fun `buildConfig should emit parameterized chain detours and propagate root reference`() =
        runBlocking {
            DataStore.serviceMode.set(Key.MODE_PROXY)
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val wg = createWireGuardProxy(group.id, 1, "wg", listOf("p0", "jp"))
            val tailcat = ProxyEntity(groupId = group.id, userOrder = 2).putBean(
                TailcatBean().apply {
                    name = "tailcat"
                    serverPublicKey = testKey(4)
                    serverDiscoKey = testKey(5)
                    derpRegion = 1
                }.applyDefaultValues(),
            )
            tailcat.id = SagerDatabase.proxyDao.addProxy(tailcat)

            val local = createSocksProxy(group.id, 5, "local", "127.0.0.1", 1080)
            val detourChain = createChain(
                group.id, 3, "detour-chain", listOf(wg.id, local.id),
                listOf(OutboundRefParameters(peer = "jp"), OutboundRefParameters.EMPTY),
            )
            val detourResult = buildConfig(detourChain)
            val detour = parseOutbounds(detourResult).getValue("local").getValue("detour").jsonObject
            assertEquals("wg", detour["tag"]?.jsonPrimitive?.content)
            assertEquals("jp", detour["peer"]?.jsonPrimitive?.content)
            assertEquals("wg[peer=jp]", detourResult.metadata.trafficGraph["local"]?.detour)
            assertEquals(
                setOf(detourChain.id, wg.id),
                detourResult.metadata.trafficGraph["wg[peer=jp]"]?.profileIDs,
            )

            // 1-hop chain with parameterized landing hop propagates into route.final and DNS detour.
            val singleHopChain = createChain(
                groupId = group.id,
                order = 4,
                name = "single-hop",
                proxies = listOf(wg.id),
                hopParameters = listOf(OutboundRefParameters(peer = "jp")),
            )
            val singleHopResult = buildConfig(singleHopChain)
            val finalObj = parseRouteOptions(singleHopResult)["final"]!!.jsonObject
            assertEquals("wg", finalObj["tag"]?.jsonPrimitive?.content)
            assertEquals("jp", finalObj["peer"]?.jsonPrimitive?.content)
            assertEquals("wg[peer=jp]", singleHopResult.metadata.mainTag)
            val remoteDnsDetour = parseDnsServers(singleHopResult)[TAG_DNS_REMOTE]!!["detour"]!!.jsonObject
            assertEquals("wg", remoteDnsDetour["tag"]?.jsonPrimitive?.content)
            assertEquals("jp", remoteDnsDetour["peer"]?.jsonPrimitive?.content)

            val ts = createTailscaleProxy(group.id, 6, "ts")
            val tsFirst = createChain(
                group.id, 7, "ts-first", listOf(ts.id, local.id),
                listOf(OutboundRefParameters(exitNode = "us-exit"), OutboundRefParameters.EMPTY),
            )
            val result = buildConfig(tsFirst)
            val ref = parseOutbounds(result).getValue("local").getValue("detour").jsonObject
            assertEquals("ts", ref["tag"]?.jsonPrimitive?.content)
            assertEquals("us-exit", ref["exit_node"]?.jsonPrimitive?.content)
            assertNull(parseEndpoints(result).getValue("ts")["detour"])

            val catFirst = createChain(group.id, 8, "cat-first", listOf(tailcat.id, local.id))
            val catResult = buildConfig(catFirst)
            assertNull(parseOutbounds(catResult).getValue("tailcat")["detour"])
            assertEquals("tailcat", parseOutbounds(catResult)["local"]!!["detour"]?.jsonPrimitive?.content)

            val set = createProxySet(group.id, 9, "nested", listOf(tsFirst.id, catFirst.id))
            for (id in listOf(tailcat.id, catFirst.id)) {
                val chain = createChain(
                    group.id, 10, "via-wg", listOf(wg.id, id),
                    listOf(OutboundRefParameters(peer = "jp"), OutboundRefParameters.EMPTY),
                )
                val cat = parseOutbounds(buildConfig(chain)).getValue("tailcat")
                assertEquals(detour, cat["detour"])
                assertEquals(detour, cat.getValue("http_client").jsonObject["detour"])
                assertNotNull(cat["domain_resolver"])
            }
            for (id in listOf(ts.id, tsFirst.id, set.id)) {
                val invalid = createChain(group.id, 10, "invalid", listOf(wg.id, id))
                val error = assertFailsWith<IllegalStateException> { buildConfig(invalid) }
                assertTrue("first hop" in error.message.orEmpty(), error.message)
            }
        }

    @Test
    fun `buildConfig rejects missing WireGuard peers in chains sets and rules`() = runBlocking {
        val group = ProxyGroup(name = "group").applyDefaultValues()
        group.id = SagerDatabase.groupDao.createGroup(group)
        val wg = createWireGuardProxy(group.id, 1, "vpn", listOf("p0", "renamed"))
        val missing = OutboundRefParameters(peer = "jp")
        val chain = createChain(group.id, 2, "my-chain", listOf(wg.id), listOf(missing))
        val set = ProxyEntity(groupId = group.id, userOrder = 3).putBean(
            ProxySetBean().apply {
                name = "my-set"
                providers = listOf(ProxySetBean.Provider.Single(wg.id, missing))
            }.applyDefaultValues(),
        )
        set.id = SagerDatabase.proxyDao.addProxy(set)

        suspend fun assertInvalid(profile: ProxyEntity, source: String) {
            val error = assertFailsWith<IllegalStateException> { buildConfig(profile) }
            for (part in listOf("vpn", "jp", source)) {
                assertTrue(part in error.message.orEmpty(), error.message)
            }
        }
        assertInvalid(chain, "my-chain")
        assertInvalid(set, "my-set")
        SagerDatabase.rulesDao.createRule(
            RuleEntity(
                name = "my-rule",
                enabled = true,
                domains = "full:jp.example",
                outbound = wg.id,
                outboundParameters = missing.toJsonString(),
            ),
        )
        assertInvalid(wg, "my-rule")
    }

    @Test
    fun `buildConfig reserves derived tags regardless of member order and rule targets`() =
        runBlocking {
            val group = ProxyGroup(name = "group").applyDefaultValues()
            group.id = SagerDatabase.groupDao.createGroup(group)
            val wg = createWireGuardProxy(group.id, 1, "wg", listOf("p0", "jp"))
            val other = createSocksProxy(group.id, 2, "wg[peer=jp]", "127.0.0.1", 1080)
            val ts = createTailscaleProxy(group.id, 3, "ts")
            val plain = createSocksProxy(group.id, 4, "ts[exit_node=us]", "127.0.0.1", 1081)
            val jp = OutboundRefParameters(peer = "jp")
            val members = listOf(
                ProxySetBean.Provider.Single(wg.id, jp),
                ProxySetBean.Provider.Single(other.id),
                ProxySetBean.Provider.Single(ts.id, OutboundRefParameters(exitNode = "us")),
                ProxySetBean.Provider.Single(plain.id),
            )
            for (order in listOf(members, members.reversed())) {
                val set = ProxyEntity(groupId = group.id, userOrder = 5).putBean(
                    ProxySetBean().apply {
                        name = "set"
                        providers = order
                    }.applyDefaultValues(),
                )
                set.id = SagerDatabase.proxyDao.addProxy(set)
                val result = buildConfig(set, forTest = true)
                val tags = result.metadata.trafficGraph.getValue("set").memberTags
                assertEquals(order.map { it.id }, tags.map { result.metadata.tagToID[it] })
                for ([index, member] in order.withIndex()) {
                    assertEquals(setOf(member.id), result.metadata.trafficGraph[tags[index]]?.profileIDs)
                }
            }
            SagerDatabase.rulesDao.createRule(
                RuleEntity(
                    name = "jp",
                    enabled = true,
                    domains = "full:jp.example",
                    outbound = wg.id,
                    outboundParameters = jp.toJsonString(),
                ),
            )
            val result = buildConfig(other)
            val rule = parseRouteRules(result).single { it["outbound"] is JsonObject }
            val base = rule.getValue("outbound").jsonObject.getValue("tag").jsonPrimitive.content
            assertEquals(other.id, result.metadata.tagToID["wg[peer=jp]"])
            assertEquals(wg.id, result.metadata.tagToID["$base[peer=jp]"])
        }

    private fun testKey(value: Int): String =
        java.util.Base64.getEncoder().encodeToString(ByteArray(32) { value.toByte() })

    private fun parseRouteOptions(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["route"]!!.jsonObject

    private fun parseRouteRules(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["route"]!!
            .jsonObject["rules"]!!
            .jsonArray
            .map { it.jsonObject }

    private fun parseDnsServers(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["dns"]!!
            .jsonObject["servers"]!!
            .jsonArray
            .associateBy { it.jsonObject["tag"]!!.jsonPrimitive.content }
            .mapValues { it.value.jsonObject }

    private fun assertEndpointDNS(result: ConfigBuildResult, tag: String, type: String) {
        val dnsTag = "dns-$tag"
        val server = assertNotNull(parseDnsServers(result)[dnsTag])
        val rule = parseDnsRules(result).first {
            it["preferred_by"]?.listableItems?.map { item -> item.jsonPrimitive.content } == listOf(
                dnsTag,
            )
        }

        assertEquals(type, server["type"]?.jsonPrimitive?.content)
        assertEquals(tag, server["endpoint"]?.jsonPrimitive?.content)
        assertEquals(dnsTag, rule["server"]?.jsonPrimitive?.content)
    }

    private fun parseTunInbound(result: ConfigBuildResult) =
        Json.parseToJsonElement(result.configJson).jsonObject["inbounds"]!!
            .jsonArray
            .first { it.jsonObject["tag"]!!.jsonPrimitive.content == TAG_TUN }
            .jsonObject

    private suspend fun createSocksProxy(
        groupId: Long,
        order: Long,
        name: String,
        host: String,
        port: Int,
    ): ProxyEntity {
        val proxy = ProxyEntity(groupId = groupId, userOrder = order).putBean(
            SOCKSBean().apply {
                this.name = name
                serverAddress = host
                serverPort = port
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)
        return proxy
    }

    private suspend fun createChain(
        groupId: Long,
        order: Long,
        name: String,
        proxies: List<Long>,
        hopParameters: List<OutboundRefParameters> = emptyList(),
    ): ProxyEntity {
        val chain = ProxyEntity(groupId = groupId, userOrder = order).putBean(
            ChainBean().apply {
                this.name = name
                this.proxies = proxies
                this.hopParameters = hopParameters
            }.applyDefaultValues(),
        )
        chain.id = SagerDatabase.proxyDao.addProxy(chain)
        return chain
    }

    private suspend fun createWireGuardProxy(
        groupId: Long,
        order: Long,
        name: String,
        peerTags: List<String>,
    ): ProxyEntity {
        val proxy = ProxyEntity(groupId = groupId, userOrder = order).putBean(
            WireGuardBean().apply {
                this.name = name
                localAddress = "10.0.0.2/32"
                privateKey = testKey(1)
                peers = peerTags.mapIndexed { index, peerTag ->
                    WireGuardPeer(
                        address = "198.51.100.${index + 1}",
                        port = 51820,
                        publicKey = testKey(index + 2),
                        tag = peerTag,
                    )
                }.toMutableList()
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)
        return proxy
    }

    private suspend fun createTailscaleProxy(
        groupId: Long,
        order: Long,
        name: String,
    ): ProxyEntity {
        val proxy = ProxyEntity(groupId = groupId, userOrder = order).putBean(
            TailscaleBean().apply {
                this.name = name
                hostname = name
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)
        return proxy
    }

    private suspend fun createProxySet(
        groupId: Long,
        order: Long,
        name: String,
        proxies: List<Long> = emptyList(),
        management: Int = ProxySetBean.MANAGEMENT_SELECTOR,
        collectGroupId: Long = 0L,
        filterNotRegex: String = "",
        expandProxySetIds: List<Long> = emptyList(),
    ): ProxyEntity {
        val proxySet = ProxyEntity(groupId = groupId, userOrder = order).putBean(
            ProxySetBean().apply {
                this.name = name
                this.management = management
                this.providers = buildList {
                    for (proxy in proxies) {
                        add(ProxySetBean.Provider.Single(proxy))
                    }
                    if (collectGroupId > 0L) {
                        add(ProxySetBean.Provider.Group(collectGroupId, filterNotRegex))
                    }
                    for (proxySetId in expandProxySetIds) {
                        add(ProxySetBean.Provider.Members(proxySetId))
                    }
                }
            }.applyDefaultValues(),
        )
        proxySet.id = SagerDatabase.proxyDao.addProxy(proxySet)
        return proxySet
    }

    private suspend fun createOpenVPNProxy(
        groupId: Long,
        order: Long,
        name: String,
        host: String,
    ): ProxyEntity {
        val proxy = ProxyEntity(groupId = groupId, userOrder = order).putBean(
            OpenVPNBean().apply {
                this.name = name
                serverAddress = host
                serverPort = 1194
            }.applyDefaultValues(),
        )
        proxy.id = SagerDatabase.proxyDao.addProxy(proxy)
        return proxy
    }
}
