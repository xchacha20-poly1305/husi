@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.fmt

import fr.husi.CUSTOM_CA_FILE
import fr.husi.CertProvider
import fr.husi.DOMAIN_STRATEGY_AUTO
import fr.husi.Key
import fr.husi.NetworkInterfaceStrategy
import fr.husi.RuleProvider
import fr.husi.bg.VpnConstants
import fr.husi.bg.resolvePluginExecutable
import fr.husi.bg.routeCustomGeoDir
import fr.husi.bg.routeGeoDir
import fr.husi.database.DataStore
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.database.ProxyEntity.Companion.TYPE_CONFIG
import fr.husi.database.RuleEntity
import fr.husi.database.SagerDatabase
import fr.husi.fmt.ConfigMetadata.IndexEntity
import fr.husi.fmt.anytls.AnyTLSBean
import fr.husi.fmt.anytls.buildSingBoxOutboundAnyTLSBean
import fr.husi.fmt.config.ConfigBean
import fr.husi.fmt.direct.DirectBean
import fr.husi.fmt.direct.buildSingBoxOutboundDirectBean
import fr.husi.fmt.hysteria.HysteriaBean
import fr.husi.fmt.hysteria.buildSingBoxOutboundHysteriaBean
import fr.husi.fmt.ikev2.IKEv2Bean
import fr.husi.fmt.ikev2.buildSingBoxEndpointIKEv2Bean
import fr.husi.fmt.internal.ChainBean
import fr.husi.fmt.internal.ProxySetBean
import fr.husi.fmt.internal.buildSingBoxOutboundProxySetBean
import fr.husi.fmt.internal.resolveMemberReferences
import fr.husi.fmt.juicity.JuicityBean
import fr.husi.fmt.juicity.buildSingBoxOutboundJuicityBean
import fr.husi.fmt.masque.MASQUEBean
import fr.husi.fmt.masque.buildSingBoxEndpointMASQUEBean
import fr.husi.fmt.naive.NaiveBean
import fr.husi.fmt.naive.buildSingBoxOutboundNaiveBean
import fr.husi.fmt.openconnect.OpenConnectBean
import fr.husi.fmt.openconnect.buildSingBoxEndpointOpenConnectBean
import fr.husi.fmt.openvpn.OpenVPNBean
import fr.husi.fmt.openvpn.buildSingBoxEndpointOpenVPNBean
import fr.husi.fmt.shadowquic.ShadowQUICBean
import fr.husi.fmt.shadowquic.parseSunnyQUICExtraPaths
import fr.husi.fmt.shadowsocks.ShadowsocksBean
import fr.husi.fmt.shadowsocks.buildSingBoxOutboundShadowsocksBean
import fr.husi.fmt.shadowtls.ShadowTLSBean
import fr.husi.fmt.shadowtls.buildSingBoxOutboundShadowTLSBean
import fr.husi.fmt.singbox.DNSQueryType
import fr.husi.fmt.singbox.DNSRCode
import fr.husi.fmt.singbox.DNSRuleMatchResponse
import fr.husi.fmt.singbox.Listable
import fr.husi.fmt.singbox.MyDNSOptions
import fr.husi.fmt.singbox.MyOptions
import fr.husi.fmt.singbox.MyRouteOptions
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.fmt.singbox.OutboundReference
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.singbox.SingBoxOptions.APIDashboardOptions
import fr.husi.fmt.singbox.SingBoxOptions.CacheFileOptions
import fr.husi.fmt.singbox.SingBoxOptions.DNSRule_Default
import fr.husi.fmt.singbox.SingBoxOptions.DomainResolveOptions
import fr.husi.fmt.singbox.SingBoxOptions.ExperimentalOptions
import fr.husi.fmt.singbox.SingBoxOptions.Inbound_DirectOptions
import fr.husi.fmt.singbox.SingBoxOptions.Inbound_HTTPMixedOptions
import fr.husi.fmt.singbox.SingBoxOptions.Inbound_TunOptions
import fr.husi.fmt.singbox.SingBoxOptions.LogOptions
import fr.husi.fmt.singbox.SingBoxOptions.NTPOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions_FakeIPDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions_HostsDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions_LocalDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions_MDNSDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.OptimisticDNSOptions
import fr.husi.fmt.singbox.SingBoxOptions.Outbound
import fr.husi.fmt.singbox.SingBoxOptions.Outbound_DirectOptions
import fr.husi.fmt.singbox.SingBoxOptions.Outbound_SOCKSOptions
import fr.husi.fmt.singbox.SingBoxOptions.Rule_Default
import fr.husi.fmt.singbox.SingBoxOptions.Service_APIOptions
import fr.husi.fmt.singbox.SingBoxOptions.User
import fr.husi.fmt.singbox.TLSFragment
import fr.husi.fmt.singbox.listableOf
import fr.husi.fmt.singbox.referenceParameters
import fr.husi.fmt.singbox.toKxs
import fr.husi.fmt.singbox.toListable
import fr.husi.fmt.singbox.toListableMap
import fr.husi.fmt.snell.SnellBean
import fr.husi.fmt.snell.buildSingBoxOutboundSnellBean
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.fmt.socks.buildSingBoxOutboundSocksBean
import fr.husi.fmt.ssh.SSHBean
import fr.husi.fmt.ssh.buildSingBoxOutboundSSHBean
import fr.husi.fmt.sstp.SSTPBean
import fr.husi.fmt.sstp.buildSingBoxEndpointSSTPBean
import fr.husi.fmt.tailscale.TailcatBean
import fr.husi.fmt.netbird.NetBirdBean
import fr.husi.fmt.netbird.buildNetBirdEndpoint
import fr.husi.fmt.tailscale.TailscaleBean
import fr.husi.fmt.tailscale.buildSingBoxEndpointTailscaleBean
import fr.husi.fmt.tailscale.buildSingBoxOutboundTailcatBean
import fr.husi.fmt.trusttunnel.TrustTunnelBean
import fr.husi.fmt.trusttunnel.buildSingBoxOutboundTrustTunnelBean
import fr.husi.fmt.tuic.TuicBean
import fr.husi.fmt.tuic.buildSingBoxOutboundTuicBean
import fr.husi.fmt.v2ray.StandardV2RayBean
import fr.husi.fmt.v2ray.buildSingBoxOutboundStandardV2RayBean
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.fmt.wireguard.buildSingBoxEndpointWireGuardBean
import fr.husi.ktx.JSONMap
import fr.husi.ktx.asKxsMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.canonicalFile
import fr.husi.ktx.defaultOr
import fr.husi.ktx.getObject
import fr.husi.ktx.invariantPathString
import fr.husi.ktx.isIpAddress
import fr.husi.ktx.kxs
import fr.husi.ktx.listByLineIgnoringComments
import fr.husi.ktx.listByLineOrComma
import fr.husi.ktx.mergeJson
import fr.husi.ktx.mkPort
import fr.husi.ktx.readText
import fr.husi.ktx.serverAddressDomainStrategy
import fr.husi.ktx.showToast
import fr.husi.ktx.splitAddress
import fr.husi.ktx.toAnyKxs
import fr.husi.ktx.toJsonElementKxs
import fr.husi.ktx.toJsonMapKxs
import fr.husi.logLevelString
import fr.husi.platform.PlatformInfo
import fr.husi.repository.resolveRepository
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.resolve
import io.github.xchacha20_poly1305.kpuri.Url
import kotlinx.coroutines.flow.first

// Inbound
const val TAG_MIXED = "mixed-in"
const val TAG_TUN = "tun-in"
const val TAG_DNS_IN = "dns-in" // strategic

// Outbound
const val TAG_DIRECT = "direct"
const val TAG_BLOCK = "block"
const val TAG_BRIDGE = "bridge"

// DNS
const val TAG_DNS_REMOTE = "dns-remote"
const val TAG_DNS_DIRECT = "dns-direct"
const val TAG_DNS_OUTBOUND = "dns-outbound"
const val TAG_DNS_LOCAL = "dns-local"
const val TAG_DNS_FAKE = "dns-fake"
const val TAG_DNS_HOSTS = "dns-hosts"
const val TAG_DNS_MDNS = "dns-mdns"

// Service
const val TAG_SERVICE_ANCHOR = "service-anchor"
const val TAG_SERVICE_PROTECT = "service-protect"

// HTTP client
const val TAG_HTTP_CLIENT_DEFAULT = "http-default"

const val LOCALHOST_NAME = "localhost"
private const val ANCHOR_PORT = 45947
private const val EXPORT_API_PORT = 9090
private const val DASHBOARD_DOWNLOAD_URL =
    "https://github.com/xchacha20-poly1305/husi/releases/latest/download/dashboard.zip"

// For a certain version schema, maybe we should use [typebox](https://github.com/jiang-zhexin/typebox) ?
const val CONFIG_SCHEMA_URL = "https://sing-box.sagernet.org/schema.json"

val DNS_QUERY_TYPE_ADDRESS get() = listableOf(DNSQueryType("A"), DNSQueryType("AAAA"))

private class DNSServerGroup(val primaryTag: String, serverCount: Int) {
    val serverTags = List(serverCount) { index ->
        if (index == 0) {
            primaryTag
        } else {
            "$primaryTag-$index"
        }
    }
    val races get() = serverTags.size > 1

    fun routeRules(buildBasicRules: DNSRule_Default.() -> Unit): List<JSONMap> {
        if (!races) {
            return listOf(
                DNSRule_Default().apply {
                    buildBasicRules()
                    server = primaryTag
                }.asKxsMap(),
            )
        }
        return serverTags.map { serverTag ->
            DNSRule_Default().apply {
                buildBasicRules()
                action = SingBoxConstants.ACTION_EVALUATE
                server = serverTag
                tag = serverTag
            }.asKxsMap()
        } + serverTags.map { serverTag ->
            DNSRule_Default().apply {
                match_response = DNSRuleMatchResponse(serverTag)
                action = SingBoxConstants.ACTION_RESPOND
                race = true
            }.asKxsMap()
        }
    }
}

private class PreResolveDomains(
    private val defaultGroup: DNSServerGroup,
) {
    private val groupsByLink = LinkedHashMap<String, DNSServerGroup>()
    private val domainsByGroup = LinkedHashMap<DNSServerGroup, MutableSet<String>>()
    private val resolverGroups = mutableSetOf<DNSServerGroup>()

    val dedicatedServers: Map<String, DNSServerGroup>
        get() = groupsByLink.filterValues { domainsByGroup.containsKey(it) || it in resolverGroups }

    private fun register(link: String): DNSServerGroup = groupsByLink.getOrPut(link) {
        val tag = if (groupsByLink.isEmpty()) {
            TAG_DNS_OUTBOUND
        } else {
            "$TAG_DNS_OUTBOUND-${groupsByLink.size}"
        }
        DNSServerGroup(tag, 1)
    }

    fun groupOf(link: String?): DNSServerGroup {
        return link?.blankAsNull()?.let(::register) ?: defaultGroup
    }

    /**
     * The group an outbound's `domain_resolver` should point to. A resolver with an explicit server
     * skips DNS rules, so matching server domains by rule alone never reaches the group's DNS.
     */
    fun resolverOf(link: String?): DNSServerGroup = groupOf(link).also { resolverGroups.add(it) }

    fun add(domain: String, group: DNSServerGroup = defaultGroup) {
        domainsByGroup.getOrPut(group) { mutableSetOf() }.add(domain)
    }

    fun rules(): List<JSONMap> = domainsByGroup.entries
        .sortedBy { it.key === defaultGroup }
        .flatMap { [group, domains] ->
            group.routeRules { domain = domains.toListable() }
        }
}

class ConfigBuildResult(
    val configJson: String,
    val metadata: ConfigMetadata,
)

class ConfigMetadata(
    val mainTag: String,
    val externalIndex: List<IndexEntity>,
    val protectedPluginPorts: Set<Int> = emptySet(),
    val trafficProfiles: List<ProxyEntity>,
    val tagToID: Map<String, Long>,
    val trafficGraph: Map<String, TrafficNode> = emptyMap(),
    val ruleApps: RuleApps = RuleApps(),
) {
    data class IndexEntity(val chain: LinkedHashMap<Int, ProxyEntity>)
}

data class RuleApps(
    val packageNames: Set<String> = emptySet(),
    val packageNameRegexes: List<String> = emptyList(),
)

private fun RuleEntity.routesDirect(): Boolean = when (action) {
    "", SingBoxConstants.ACTION_ROUTE, SingBoxConstants.ACTION_BYPASS -> {
        outbound == RuleEntity.OUTBOUND_DIRECT
    }

    else -> false
}

data class TrafficNode(
    /** Sub profiles */
    val profileIDs: Set<Long>,
    val detour: String? = null,
    /** Tags this outbound can resolve to when it is a selector, empty otherwise. */
    val memberTags: List<String> = emptyList(),
)

suspend fun buildConfig(
    proxy: ProxyEntity, forTest: Boolean = false, forExport: Boolean = false,
): ConfigBuildResult {
    val repository = resolveRepository()

    if (proxy.type == TYPE_CONFIG) {
        val bean = proxy.configBean!!
        if (bean.type == ConfigBean.TYPE_CONFIG) {
            val tagProxy = bean.displayName()
            return ConfigBuildResult(
                bean.config,
                ConfigMetadata(
                    mainTag = tagProxy,
                    externalIndex = listOf(),
                    trafficProfiles = listOf(proxy),
                    tagToID = mapOf(tagProxy to proxy.id),
                ),
            )
        }
    }

    val trafficProfiles = LinkedHashMap<Long, ProxyEntity>()
    // Rules target the root reference returned by each independently built profile or chain.
    val rootRefMap = HashMap<Long, OutboundReference>()
    val tagToID = HashMap<String, Long>()
    val trafficGraph = HashMap<String, TrafficNode>()
    val ruleAppPackageNames = LinkedHashSet<String>()
    val ruleAppPackageNameRegexes = mutableListOf<String>()
    val optionsToMerge = proxy.requireBean().customConfigJson

    data class ChainEntryKey(val entityId: Long, val referencePath: List<Long>)

    data class ChainEntry(
        val entity: ProxyEntity,
        val referencePath: List<Long> = emptyList(),
    ) {
        val key get() = ChainEntryKey(entity.id, referencePath)

        fun copyForBuild() = copy(
            entity = entity.copy().putBean(entity.requireBean().clone()),
        )
    }

    data class ChainLink(
        val from: ChainEntryKey,
        val to: ChainEntryKey,
        val toParameters: OutboundRefParameters = OutboundRefParameters.EMPTY,
    )

    data class ProxySetMemberRef(
        val target: ChainEntry,
        val parameters: OutboundRefParameters = OutboundRefParameters.EMPTY,
    )

    data class ResolvedChain(
        val entries: List<ChainEntry> = emptyList(),
        val root: ChainEntry? = null,
        val rootParameters: OutboundRefParameters = OutboundRefParameters.EMPTY,
        val exits: List<ChainEntry> = emptyList(),
        val links: List<ChainLink> = emptyList(),
        val proxySetMembers: Map<ChainEntryKey, List<ProxySetMemberRef>> = emptyMap(),
        /**
         * Profiles that own hops but emit no outbound of their own, such as chains.
         * They carry the traffic of the hops they expand to.
         */
        val containers: List<ChainEntry> = emptyList(),
    )

    fun ChainEntryKey.describe(): String = buildString {
        append(entityId)
        if (referencePath.isNotEmpty()) {
            append(" @ ")
            append(referencePath.joinToString(" -> "))
        }
    }

    fun mergeResolvedChains(chains: List<ResolvedChain>, connect: Boolean): ResolvedChain {
        val entries = LinkedHashMap<ChainEntryKey, ChainEntry>()
        val containers = LinkedHashMap<ChainEntryKey, ChainEntry>()
        val links = LinkedHashSet<ChainLink>()
        val continuationByFrom = HashMap<ChainEntryKey, Pair<ChainEntryKey, OutboundRefParameters>>()
        val proxySetMembers = LinkedHashMap<ChainEntryKey, MutableList<ProxySetMemberRef>>()
        var root: ChainEntry? = null
        var rootParameters = OutboundRefParameters.EMPTY
        var exits = emptyList<ChainEntry>()

        fun addLink(link: ChainLink) {
            if (link.from == link.to) return
            val target = link.to to link.toParameters
            val previousTarget = continuationByFrom.putIfAbsent(link.from, target)
            if (previousTarget != null && previousTarget != target) {
                error(
                    "Conflicting proxy continuation: ${link.from.describe()} -> " +
                        "${previousTarget.first.describe()} and ${link.to.describe()}",
                )
            }
            links.add(link)
        }

        for (chain in chains) {
            val chainRoot = chain.root ?: continue
            val duplicateEntry = chain.entries.firstOrNull { entries.containsKey(it.key) }
            if (duplicateEntry != null) {
                error("Duplicate proxy reference: ${duplicateEntry.key.describe()}")
            }

            for (entry in chain.entries) {
                entries.putIfAbsent(entry.key, entry)
            }
            for (container in chain.containers) {
                containers.putIfAbsent(container.key, container)
            }
            chain.links.forEach(::addLink)
            for ([proxySet, members] in chain.proxySetMembers) {
                val mergedMembers = proxySetMembers.getOrPut(proxySet) { mutableListOf() }
                for (member in members) {
                    if (mergedMembers.none {
                            it.target.key == member.target.key && it.parameters == member.parameters
                        }
                    ) {
                        mergedMembers.add(member)
                    }
                }
            }

            if (root == null) {
                root = chainRoot
                rootParameters = chain.rootParameters
            }
            if (connect) {
                for (exit in exits) {
                    if (exit.key != chainRoot.key) {
                        addLink(ChainLink(exit.key, chainRoot.key, chain.rootParameters))
                    }
                }
                exits = chain.exits
            } else {
                exits = (exits + chain.exits).distinctBy { it.key }
            }
        }

        return ResolvedChain(
            entries = entries.values.toList(),
            root = root,
            rootParameters = rootParameters,
            exits = exits.distinctBy { it.key },
            links = links.toList(),
            proxySetMembers = proxySetMembers,
            containers = containers.values.toList(),
        )
    }

    fun ResolvedChain.alwaysReferencedKeys(): Set<ChainEntryKey> {
        val continuations = links.groupBy({ it.from }, { it.to })

        fun reachableFrom(start: ChainEntryKey): Set<ChainEntryKey> {
            val reached = LinkedHashSet<ChainEntryKey>()
            val pending = ArrayDeque(listOf(start))
            while (pending.isNotEmpty()) {
                val key = pending.removeFirst()
                if (!reached.add(key)) continue
                pending += continuations[key].orEmpty()
                pending += proxySetMembers[key].orEmpty().map { it.target.key }
            }
            return reached
        }

        val referenced = LinkedHashSet<ChainEntryKey>()
        val pending = ArrayDeque(listOfNotNull(root?.key))
        while (pending.isNotEmpty()) {
            val key = pending.removeFirst()
            if (!referenced.add(key)) continue
            pending += continuations[key].orEmpty()
            val members = proxySetMembers[key].orEmpty()
            if (members.isNotEmpty()) {
                pending += members
                    .map { reachableFrom(it.target.key) }
                    .reduce { shared, memberKeys -> shared intersect memberKeys }
            }
        }
        return referenced
    }

    val resolvingReferences = LinkedHashSet<Long>()

    fun List<Long>.requireNoDuplicateReferences(container: String) {
        val seen = HashSet<Long>()
        val duplicates = filterNot(seen::add).distinct()
        if (duplicates.isNotEmpty()) {
            error("Duplicate proxy reference in $container: ${duplicates.joinToString(", ")}")
        }
    }

    suspend fun ProxyEntity.resolveChain(referencePath: List<Long> = emptyList()): ResolvedChain {
        if (!resolvingReferences.add(id)) {
            val cycle = (resolvingReferences.dropWhile { it != id } + id).joinToString(" -> ")
            error("Circular proxy reference: $cycle")
        }

        return try {
            when (val bean = requireBean()) {
                is ChainBean -> {
                    bean.proxies.requireNoDuplicateReferences("chain $id")
                    val requestedHops = bean.proxies.indices.reversed().map { index ->
                        bean.proxies[index] to bean.hopParametersAt(index)
                    }
                    val requestedProxyIds = requestedHops.map { [proxyId, _] -> proxyId }
                    val beans = SagerDatabase.proxyDao.getEntities(requestedProxyIds)
                    val beansMap = beans.associateBy { it.id }
                    val missingProxyIds = requestedProxyIds.filterNot(beansMap::containsKey)
                    if (missingProxyIds.isNotEmpty()) {
                        error(
                            "Missing proxy reference in chain $id: " +
                                missingProxyIds.joinToString(", "),
                        )
                    }
                    val resolved = mergeResolvedChains(
                        requestedHops.map { [proxyId, hopParams] ->
                            val hopChain = beansMap.getValue(proxyId).resolveChain(referencePath + id)
                            val hopRoot = hopChain.root
                            val effectiveParams = if (hopRoot != null && !hopParams.isEmpty()) {
                                hopParams.checkedFor(hopRoot.entity, "Chain '${displayName()}'")
                            } else {
                                OutboundRefParameters.EMPTY
                            }
                            if (!effectiveParams.isEmpty()) {
                                hopChain.copy(rootParameters = effectiveParams)
                            } else {
                                hopChain
                            }
                        },
                        connect = true,
                    )
                    if (resolved.root == null) error("Proxy chain $id has no members")
                    // The chain emits no outbound of its own, but it earns the traffic
                    // its hops carry, so keep it as a container of this occurrence.
                    resolved.copy(
                        containers = resolved.containers + ChainEntry(this, referencePath),
                    )
                }

                is ProxySetBean -> {
                    val resolvedMembers = bean.resolveMemberReferences(id, strict = true)

                    // Resolve each distinct underlying entity once so a parameterized endpoint
                    // referenced multiple times (e.g. different WG peers / Tailscale exit nodes)
                    // emits a single endpoint definition.
                    val uniqueEntityChains = LinkedHashMap<Long, ResolvedChain>()
                    for (member in resolvedMembers) {
                        if (member.entity.id !in uniqueEntityChains) {
                            uniqueEntityChains[member.entity.id] =
                                member.entity.resolveChain(referencePath + id)
                        }
                    }

                    if (uniqueEntityChains.isEmpty()) {
                        error("Proxy set $id has no usable members")
                    }

                    val members = mergeResolvedChains(uniqueEntityChains.values.toList(), connect = false)
                    val proxySetEntry = ChainEntry(this, referencePath)
                    val memberRefs = resolvedMembers.mapNotNull { member ->
                        val memberChain = uniqueEntityChains[member.entity.id] ?: return@mapNotNull null
                        val target = memberChain.root ?: return@mapNotNull null
                        val effectiveParams = if (!member.parameters.isEmpty()) {
                            member.parameters.effectiveFor(target.entity)
                        } else {
                            memberChain.rootParameters.effectiveFor(target.entity)
                        }
                        ProxySetMemberRef(target, effectiveParams)
                    }.distinctBy { ref ->
                        ref.target.key to ref.parameters.canonicalForDedup(ref.target.entity)
                    }
                    ResolvedChain(
                        entries = members.entries + proxySetEntry,
                        root = proxySetEntry,
                        exits = members.exits,
                        links = members.links,
                        proxySetMembers = members.proxySetMembers + mapOf(
                            proxySetEntry.key to memberRefs,
                        ),
                        containers = members.containers,
                    )
                }

                else -> {
                    val entry = ChainEntry(this, referencePath)
                    ResolvedChain(
                        entries = listOf(entry),
                        root = entry,
                        exits = listOf(entry),
                    )
                }
            }
        } finally {
            resolvingReferences.remove(id)
        }
    }

    val logLevel = DataStore.logLevel.get()
    val extraRules = if (forTest) {
        emptyList()
    } else {
        ProfileManager.enabledRules().first()
    }
    val extraProxies =
        if (forTest) {
            mapOf()
        } else {
            SagerDatabase.proxyDao.getEntities(
                extraRules.mapNotNull { rule ->
                    rule.outbound.takeIf { it > 0 && it != proxy.id }
                }.toHashSet().toList(),
            ).associateBy { it.id }
        }
    val ruleParameters = mutableMapOf<Long, OutboundRefParameters>()
    val parametersByTarget = mutableMapOf<Long, MutableSet<OutboundRefParameters>>()
    for (rule in extraRules) {
        val params = rule.referenceParameters()
        if (params.isEmpty()) continue
        val target = if (rule.outbound == proxy.id) {
            proxy
        } else {
            extraProxies[rule.outbound] ?: continue
        }
        val effective = params.checkedFor(target, "Rule '${rule.displayName()}'")
        if (effective.isEmpty()) continue
        ruleParameters[rule.id] = effective
        parametersByTarget.getOrPut(target.id) { mutableSetOf() }.add(effective)
    }
    val userDNSRuleList = mutableListOf<JSONMap>()
    val serverDomainProfiles = mutableListOf<ProxyEntity>()
    val isVPN = DataStore.serviceMode.get() == Key.MODE_VPN
    val networkManagerTun = DataStore.networkManagerTun.get()
    val allowAccess = DataStore.allowAccess.get()
    val bind = if (!forTest && allowAccess) {
        "0.0.0.0"
    } else {
        LOCALHOST4
    }
    val remoteDns = DataStore.remoteDns.get().listByLineIgnoringComments()
    require(remoteDns.isNotEmpty()) { "missing remote DNS" }
    val directDNS = DataStore.directDns.get().listByLineIgnoringComments()
    require(directDNS.isNotEmpty()) { "missing direct DNS" }
    val remoteDNSGroup = DNSServerGroup(TAG_DNS_REMOTE, remoteDns.size)
    val directDNSGroup = DNSServerGroup(TAG_DNS_DIRECT, directDNS.size)
    val fakeDNSGroup = DNSServerGroup(TAG_DNS_FAKE, 1)
    val preResolveDomains = PreResolveDomains(directDNSGroup)
    val outboundDnsByGroup = if (forTest) {
        emptyMap()
    } else {
        SagerDatabase.groupDao.allGroups().first().mapNotNull { group ->
            group.outboundDns?.blankAsNull()?.let { group.id to it }
        }.toMap()
    }

    fun addServerDomains(entity: ProxyEntity) {
        val bean = entity.requireBean()
        if (bean is ChainBean || bean is ProxySetBean) return
        val dnsGroup = preResolveDomains.groupOf(outboundDnsByGroup[entity.groupId])

        var serverAddress = bean.serverAddress
        if (bean is ConfigBean) {
            bean.config.toJsonMapKxs()["server"]?.let { serverAddress = it.toString() }
        }
        if (serverAddress.isNotBlank() && !serverAddress.isIpAddress()) {
            preResolveDomains.add(serverAddress, dnsGroup)
        }

        if (bean is WireGuardBean) {
            for (peer in bean.peers) {
                val address = peer.address
                if (address.isNotBlank() && !address.isIpAddress()) {
                    preResolveDomains.add(address, dnsGroup)
                }
            }
        }

        if (bean is ShadowQUICBean && bean.subProtocol == ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC) {
            for (path in parseSunnyQUICExtraPaths(bean.extraPaths)) {
                val address = splitAddress(path.addr)?.host?.blankAsNull() ?: continue
                if (!address.isIpAddress()) {
                    preResolveDomains.add(address, dnsGroup)
                }
            }
        }
    }

    val mDNSInterfaces = DataStore.mDNS.get()
        .blankAsNull()
        ?.listByLineOrComma()
        ?.takeIf { it.isNotEmpty() }
    val localDNSPort = DataStore.localDNSPort.get().takeIf { it > 0 }
    val useFakeDns = !forTest && DataStore.enableFakeDns.get()
    val fakeDNSForAll = useFakeDns && DataStore.fakeDNSForAll.get()
    val dnsHosts = DataStore.dnsHosts.get()
        .listByLineIgnoringComments()
        .mapNotNull { line ->
            val tokens = line.split("\\s+".toRegex()) // Handle direct copy from host file.
            if (tokens.size < 2) return@mapNotNull null
            val host = tokens[0]
            val ips = tokens.drop(1).toMutableList()
            host to ips
        }
        .toMap()
        .takeIf { it.isNotEmpty() }
    val externalIndexMap = ArrayList<IndexEntity>()
    val protectedPluginPorts = HashSet<Int>()
    val bypassPluginPaths = LinkedHashSet<String>()
    val networkStrategy = DataStore.networkStrategy.get()
    val fakeDNSRange4 = ifOrNull(useFakeDns && networkStrategy != SingBoxConstants.STRATEGY_IPV6_ONLY) {
        DataStore.fakeDNSRange4.get().blankAsNull()
    }
    val fakeDNSRange6 = ifOrNull(useFakeDns && networkStrategy != SingBoxConstants.STRATEGY_IPV4_ONLY) {
        DataStore.fakeDNSRange6.get().blankAsNull()
    }
    val networkInterfaceStrategy = DataStore.networkInterfaceType.get()
    val networkPreferredInterfaces = DataStore.networkPreferredInterfaces.get().toList()
    val defaultStrategy = networkStrategy.blankAsNull()
    val serverDomainStrategy = serverAddressDomainStrategy()
    val disableTcpKeepAlive = DataStore.disableTcpKeepAlive.get()
    val tcpKeepAliveIdle = DataStore.tcpKeepAliveIdle.get().blankAsNull()
    val tcpKeepAliveInterval = DataStore.tcpKeepAliveInterval.get().blankAsNull()
    val mixedPort = DataStore.mixedPort.get()
    lateinit var mainTag: String
    lateinit var mainRef: OutboundReference

    val allocatedTags = mutableSetOf(TAG_DIRECT, TAG_BLOCK, TAG_BRIDGE)
    // server+port:tags
    // This structure may reduce rules when multiple rules share the same server+port.
    val mappingOverride: LinkedHashMap<Pair<String, Int>, MutableList<String>> =
        LinkedHashMap()
    val vpnWithPushDNS = mutableMapOf<String, String>() // endpointTag:dnsType

    return MyOptions().apply {
        `$schema` = CONFIG_SCHEMA_URL
        if (!forTest) experimental = ExperimentalOptions().apply {
            if (!forExport) {
                if (DataStore.advancedFeature(Key.DEBUG_LISTEN) != null) {
                    DataStore.debugListen.get().blankAsNull()?.let {
                        debug = SingBoxOptions.DebugOptions().apply {
                            listen = it
                        }
                    }
                }
            }
            cache_file = CacheFileOptions().apply {
                enabled = true
                store_fakeip = true
                path = "../cache/cache.db"
            }
        }

        log = LogOptions().apply {
            level = logLevelString(logLevel)
        }

        if (DataStore.ntpEnable.get()) ntp = NTPOptions().apply {
            enabled = true
            server = DataStore.ntpAddress.get()
            server_port = DataStore.ntpPort.get()
            interval = DataStore.ntpInterval.get()

            if (!server!!.isIpAddress()) {
                preResolveDomains.add(server!!)
            }
        }

        dns = MyDNSOptions().apply {
            servers = mutableListOf()
            rules = mutableListOf()
            if (!forTest) {
                DataStore.dnsOptimisticCache.get().blankAsNull()?.let { it ->
                    optimistic = OptimisticDNSOptions().apply {
                        enabled = true
                        timeout = it
                    }
                }
            }
        }

        inbounds = mutableListOf()

        if (!forTest && !forExport) {
            val platformServices = mutableListOf<SingBoxOptions.Service>()

            if (isVPN) {
                platformServices.add(
                    SingBoxOptions.Service_ProtectOptions().apply {
                        type = SingBoxConstants.TYPE_PROTECT
                        tag = TAG_SERVICE_PROTECT
                        path = protectPath
                        verify_peer = !DataStore.allowAppsBypassVpn.get()
                    },
                )
            }

            if (PlatformInfo.isAndroid && allowAccess) {
                DataStore.anchorSSID.get().blankAsNull()?.let { allowedSSIDs ->
                    platformServices.add(
                        SingBoxOptions.Service_AnchorOptions().apply {
                            type = SingBoxConstants.TYPE_ANCHOR
                            tag = TAG_SERVICE_ANCHOR
                            listen = bind
                            listen_port = ANCHOR_PORT
                            dns_port = localDNSPort ?: 0
                            device_name = anchorDeviceName
                            socks_port = mixedPort
                            allowed_ssids = allowedSSIDs.lines().toListable()
                        },
                    )
                }
            }

            if (platformServices.isNotEmpty()) services = platformServices
        } else if (forExport) {
            services = mutableListOf(
                Service_APIOptions().apply {
                    type = SingBoxConstants.TYPE_API
                    listen = LOCALHOST4
                    listen_port = EXPORT_API_PORT
                    dashboard = APIDashboardOptions().apply {
                        enabled = true
                        download_url = DASHBOARD_DOWNLOAD_URL
                    }
                },
            )
        }

        if (!forTest) {
            if (isVPN) inbounds!!.add(
                Inbound_TunOptions().apply {
                    type = SingBoxConstants.TYPE_TUN
                    tag = TAG_TUN
                    if (PlatformInfo.isLinux && !networkManagerTun) {
                        multi_queue = true
                    }
                    mtu = DataStore.mtu.get()
                    // Hijack intercepts port 53 at the TUN layer and calls
                    // router.HijackDNSPacket (with searchProcessInfo) directly,
                    // bypassing route rule matching.
                    // Fixed upstream: SagerNet/sing-box@339b1934 (codeberg husi#87)
                    dns_mode = SingBoxConstants.TUN_DNS_MODE_HIJACK
                    applyPlatformConfig()
                    when (networkStrategy) {
                        SingBoxConstants.STRATEGY_IPV4_ONLY -> {
                            address = listableOf(VpnConstants.PRIVATE_VLAN4_CLIENT + "/28")
                        }

                        SingBoxConstants.STRATEGY_IPV6_ONLY -> {
                            address = listableOf(VpnConstants.PRIVATE_VLAN6_CLIENT + "/126")
                        }

                        else -> {
                            address = listableOf(
                                VpnConstants.PRIVATE_VLAN4_CLIENT + "/28",
                                VpnConstants.PRIVATE_VLAN6_CLIENT + "/126",
                            )
                        }
                    }
                },
            )
            inbounds!!.add(
                Inbound_HTTPMixedOptions().apply {
                    type = SingBoxConstants.TYPE_MIXED
                    tag = TAG_MIXED
                    listen = bind
                    listen_port = mixedPort
                    if (DataStore.hasInboundAuth()) {
                        users = mutableListOf(
                            User().apply {
                                username = DataStore.inboundUsername.get()
                                password = DataStore.inboundPassword.get()
                            },
                        )
                    }
                },
            )
        }

        outbounds = mutableListOf()

        // init routing object
        route = MyRouteOptions().apply {
            auto_detect_interface = true
            rules = mutableListOf()
            rule_set = mutableListOf()
            // Android always searches processes through the platform interface,
            // so this option only means something on desktop.
            // https://github.com/SagerNet/sing-box/commit/4b1b00a4f6729a027a653f417cda0701c6a32934
            if (!PlatformInfo.isAndroid && !forTest && DataStore.forcedSearchProcess.get()) {
                find_process = true
            }
        }

        // returns root outbound reference
        // chainId == 0L => main proxy
        suspend fun buildChain(chainId: Long, entity: ProxyEntity): OutboundReference {
            // Builders update finalAddress/finalPort for external plugins. Keep those
            // mutations local to this occurrence even when the same profile is expanded
            // more than once or also built for a routing rule.
            val resolvedChain = entity.resolveChain()
            val profileList = resolvedChain.entries.map { it.copyForBuild() }
            val profileEntriesByKey = profileList.associateBy { it.key }
            var currentOutbound = mutableMapOf<String, Any?>()
            val externalChainMap = LinkedHashMap<Int, ProxyEntity>()
            externalIndexMap.add(IndexEntity(externalChainMap))

            val chainTag = "c-$chainId"

            val isProxySet = entity.type == ProxyEntity.TYPE_PROXY_SET
            val outboundsByTag = HashMap<String, JSONMap>()
            val mappingInboundTags = HashMap<ChainEntryKey, String>()
            val outboundChunkStart = outbounds!!.size

            // sing-box derives tags from the final base tag. Reserve the whole family together
            // before serializing any references, including those from rules built later.
            val rootEntry = checkNotNull(resolvedChain.root)
            val parameters = mutableMapOf<ChainEntryKey, MutableSet<OutboundRefParameters>>()
            fun track(key: ChainEntryKey, params: OutboundRefParameters) {
                if (!params.isEmpty()) {
                    parameters.getOrPut(key) { mutableSetOf() }.add(params)
                }
            }
            track(rootEntry.key, resolvedChain.rootParameters)
            for (params in parametersByTarget[entity.id].orEmpty()) {
                track(rootEntry.key, params)
            }
            for (link in resolvedChain.links) {
                track(link.to, link.toParameters)
            }
            for (members in resolvedChain.proxySetMembers.values) {
                for (member in members) {
                    track(member.target.key, member.parameters)
                }
            }

            val reservedTags = profileList.associate { entry ->
                val name = entry.entity.displayName()
                val refs = parameters[entry.key].orEmpty()
                var tag = name
                var suffix = 0
                while (tag in allocatedTags || refs.any { it.derivedTag(tag, entry.entity) in allocatedTags }) {
                    tag = "$name-${suffix++}"
                }
                allocatedTags.add(tag)
                for (ref in refs) allocatedTags.add(ref.derivedTag(tag, entry.entity))
                entry.key to tag
            }

            suspend fun connectChainNode(previousEntry: ChainEntry, targetRef: OutboundReference) {
                val previousEntity = previousEntry.entity
                if (previousEntity.needExternal()) {
                    route!!.rules!!.add(
                        Rule_Default().apply {
                            inbound = listableOf(
                                checkNotNull(mappingInboundTags[previousEntry.key]),
                            )
                            outbound = targetRef
                        }.asKxsMap(),
                    )
                } else {
                    val previousTag = checkNotNull(reservedTags[previousEntry.key])
                    val outbound = outboundsByTag.getValue(previousTag)
                    val type = outbound["type"]
                    check(type != SingBoxConstants.TYPE_TAILSCALE && type != SingBoxConstants.TYPE_NETBIRD) {
                        "${previousEntity.displayName()} ($type) can only be the first hop"
                    }
                    outbound["detour"] = targetRef.toAnyKxs()
                }
            }

            val entriesWithContinuation = resolvedChain.links.mapTo(HashSet()) { it.from }
            val alwaysReferenced = if (forTest) {
                // `on_demand` == true fails fast when endpoint is not ready,
                // while it == false waiting until endpoint is ready.
                // So we disable it to make dialing await.
                emptySet()
            } else {
                resolvedChain.alwaysReferencedKeys()
            }

            // Resolve DNS for every actual dial target. A flattened iteration is ambiguous when
            // a selector contains several chains with independent exits.
            for (entry in profileList) {
                if (entry.key in entriesWithContinuation) {
                    addServerDomains(entry.entity)
                }
            }
            for (exit in resolvedChain.exits) {
                profileEntriesByKey[exit.key]?.entity?.let(::addServerDomains)
            }

            profileList.forEach { entry ->
                val proxyEntity = entry.entity
                val bean = proxyEntity.requireBean()

                val tagOut = reservedTags.getValue(entry.key)

                val pluginPort = ifOrNull(proxyEntity.needExternal()) {
                    mkPort()
                }
                if (pluginPort != null) { // external outbound
                    externalChainMap[pluginPort] = proxyEntity
                    currentOutbound = Outbound_SOCKSOptions().apply {
                        type = SingBoxConstants.TYPE_SOCKS
                        server = LOCALHOST4
                        server_port = pluginPort
                    }.asKxsMap()
                } else { // internal outbound
                    currentOutbound = when (bean) {
                        is ConfigBean -> bean.config.toJsonMapKxs()

                        is ShadowTLSBean -> // before StandardV2RayBean
                            buildSingBoxOutboundShadowTLSBean(bean).asKxsMap()

                        is StandardV2RayBean -> // http/trojan/vmess/vless
                            buildSingBoxOutboundStandardV2RayBean(bean).asKxsMap()

                        is HysteriaBean -> buildSingBoxOutboundHysteriaBean(bean).asKxsMap()

                        is TuicBean -> buildSingBoxOutboundTuicBean(bean).asKxsMap()

                        is SOCKSBean -> buildSingBoxOutboundSocksBean(bean).asKxsMap()

                        is ShadowsocksBean -> buildSingBoxOutboundShadowsocksBean(bean).asKxsMap()

                        is SnellBean -> buildSingBoxOutboundSnellBean(bean).asKxsMap()

                        is WireGuardBean -> buildSingBoxEndpointWireGuardBean(bean).asKxsMap()

                        is OpenConnectBean -> {
                            vpnWithPushDNS[tagOut] = SingBoxConstants.DNS_TYPE_OPENCONNECT
                            buildSingBoxEndpointOpenConnectBean(bean).asKxsMap()
                        }

                        is OpenVPNBean -> {
                            vpnWithPushDNS[tagOut] = SingBoxConstants.DNS_TYPE_OPENVPN
                            buildSingBoxEndpointOpenVPNBean(bean).asKxsMap()
                        }

                        is IKEv2Bean -> {
                            vpnWithPushDNS[tagOut] = SingBoxConstants.DNS_TYPE_IKEV2
                            buildSingBoxEndpointIKEv2Bean(bean).asKxsMap()
                        }

                        is SSTPBean -> {
                            vpnWithPushDNS[tagOut] = SingBoxConstants.DNS_TYPE_SSTP
                            buildSingBoxEndpointSSTPBean(bean).asKxsMap()
                        }

                        is MASQUEBean -> buildSingBoxEndpointMASQUEBean(bean).asKxsMap()

                        is NetBirdBean -> {
                            vpnWithPushDNS[tagOut] = SingBoxConstants.DNS_TYPE_NETBIRD
                            buildNetBirdEndpoint(bean, proxyEntity.id)
                        }

                        is TailscaleBean -> {
                            vpnWithPushDNS[tagOut] = SingBoxConstants.DNS_TYPE_TAILSCALE
                            val extraRoutes = if (bean.advertiseFakeDNSRoutes) {
                                listOfNotNull(fakeDNSRange4, fakeDNSRange6)
                            } else {
                                emptyList()
                            }
                            buildSingBoxEndpointTailscaleBean(bean, extraRoutes).asKxsMap()
                        }

                        is TailcatBean -> buildSingBoxOutboundTailcatBean(bean).asKxsMap()

                        is SSHBean -> buildSingBoxOutboundSSHBean(bean).asKxsMap()

                        is DirectBean -> buildSingBoxOutboundDirectBean(bean).asKxsMap()

                        is AnyTLSBean -> buildSingBoxOutboundAnyTLSBean(bean).asKxsMap()

                        is JuicityBean -> buildSingBoxOutboundJuicityBean(bean).asKxsMap()

                        is NaiveBean -> buildSingBoxOutboundNaiveBean(bean).asKxsMap()

                        is TrustTunnelBean -> buildSingBoxOutboundTrustTunnelBean(bean).asKxsMap()

                        is ProxySetBean -> {
                            val memberRefs = resolvedChain.proxySetMembers[entry.key].orEmpty()
                            val outboundRefs = LinkedHashMap<Pair<String, OutboundRefParameters>, OutboundReference>()
                            for (member in memberRefs) {
                                val targetTag = reservedTags.getValue(member.target.key)
                                if (targetTag == tagOut) continue
                                val dedupKey = targetTag to member.parameters.canonicalForDedup(member.target.entity)
                                outboundRefs.putIfAbsent(
                                    dedupKey,
                                    OutboundReference.of(targetTag, member.parameters),
                                )
                            }
                            buildSingBoxOutboundProxySetBean(bean, outboundRefs.values.toList()).asKxsMap()
                        }

                        else -> throw IllegalStateException("can't reach")
                    }

                    currentOutbound.apply {
                        if (!forTest && bean !is ProxySetBean) {
                            if (disableTcpKeepAlive) {
                                this["disable_tcp_keep_alive"] = true
                            } else {
                                tcpKeepAliveIdle?.let {
                                    this["tcp_keep_alive"] = it
                                }
                                tcpKeepAliveInterval?.let {
                                    this["tcp_keep_alive_interval"] = it
                                }
                            }
                            if (networkPreferredInterfaces.isNotEmpty()) {
                                this["network_type"] = networkPreferredInterfaces
                                this["network_strategy"] =
                                    mapNetworkInterfaceStrategy(networkInterfaceStrategy)
                            }
                        }
                    }
                }

                // internal & external
                currentOutbound.apply {
                    // Set uot here so that naive socks can apply it.
                    // And it is not necessarily to enable it when enabling multiplex.
                    if (bean.needUDPOverTCP && this["multiplex"] == null) {
                        this["udp_over_tcp"] = true
                    }

                    if (bean !is ProxySetBean && (!forTest || serverDomainStrategy != null)) {
                        this["domain_resolver"] = DomainResolveOptions().apply {
                            server = if (forTest) {
                                TAG_DNS_LOCAL
                            } else {
                                preResolveDomains
                                    .resolverOf(outboundDnsByGroup[proxyEntity.groupId])
                                    .primaryTag
                            }
                            strategy = serverDomainStrategy
                        }.let { resolver ->
                            kxs.encodeToJsonElement(DomainResolveOptions.serializer(), resolver).toAnyKxs()
                        }
                    }

                    if (isEndpoint(this["type"].toString()) && entry.key !in alwaysReferenced) {
                        this["on_demand"] = true
                    }

                    // custom JSON merge
                    bean.customOutboundJson.blankAsNull()?.toJsonMapKxs()?.let {
                        mergeJson(it, currentOutbound)
                    }
                }

                currentOutbound["tag"] = tagOut
                tagToID[tagOut] = proxyEntity.id
                outboundsByTag[tagOut] = currentOutbound

                bean.finalAddress = bean.serverAddress
                bean.finalPort = bean.serverPort
                var currentInboundTag: String? = null
                if (pluginPort != null) {
                    val needDirectRoute = entry.key !in entriesWithContinuation
                    // The test instance has no protect service and relies on the mapping for isolation.
                    val canProtect = !forTest && bean.canSelfProtect
                    val canBypassPluginProcesses = PlatformInfo.isLinux
                        && !forTest
                        && isVPN && DataStore.tunAutoRedirect.get() && !networkManagerTun
                    val canBypass = canBypassPluginProcesses && !bean.canSelfProtect
                    val canDialDirect = !bean.canMapping || ((canProtect || canBypass) && needDirectRoute)
                    if (canDialDirect && canBypass) {
                        val executable = resolvePluginExecutable(bean)
                        bypassPluginPaths.add(PlatformFile(executable).canonicalFile().invariantPathString())
                    }
                    if (canDialDirect && canProtect && isVPN) { // Only VPN needs protect.
                        protectedPluginPorts.add(pluginPort)
                    }
                    if (!canDialDirect) {
                        val mappingPort = mkPort()
                        bean.finalAddress = LOCALHOST4
                        bean.finalPort = mappingPort

                        inbounds!!.add(
                            Inbound_DirectOptions().apply {
                                type = SingBoxConstants.TYPE_DIRECT
                                listen = LOCALHOST4
                                listen_port = mappingPort
                                tag = if (entry.referencePath.isEmpty()) {
                                    "$chainTag-mapping-${proxyEntity.id}"
                                } else {
                                    "$chainTag-mapping-${proxyEntity.id}-${entry.referencePath.joinToString("-")}"
                                }

                                val pair = Pair(bean.serverAddress, bean.serverPort)
                                mappingOverride.getOrPut(pair) { mutableListOf() }.add(tag!!)

                                currentInboundTag = tag

                                if (needDirectRoute) {
                                    route!!.rules!!.add(
                                        Rule_Default().apply {
                                            inbound = listableOf(tag!!)
                                            outbound = OutboundReference(TAG_DIRECT)
                                        }.asKxsMap(),
                                    )
                                }
                            },
                        )
                    }
                }

                outbounds!!.add(currentOutbound)
                currentInboundTag?.let {
                    mappingInboundTags[entry.key] = it
                }
            }

            // Keep terminal profiles available for the server domain pre-resolve pass below.
            for (exit in resolvedChain.exits) {
                profileEntriesByKey[exit.key]?.entity?.let(serverDomainProfiles::add)
            }

            for (link in resolvedChain.links) {
                val previousEntry = checkNotNull(profileEntriesByKey[link.from])
                val currentTag = checkNotNull(reservedTags[link.to])
                val targetRef = OutboundReference.of(currentTag, link.toParameters)
                connectChainNode(previousEntry, targetRef)
            }

            for (outbound in outboundsByTag.values) {
                val detour = outbound["detour"] ?: continue
                // Tailscale and Tailcat still resolve domains with a custom detour.
                when (outbound["type"]) {
                    SingBoxConstants.TYPE_TAILSCALE -> continue
                    SingBoxConstants.TYPE_TAILCAT -> {
                        // Map downloads use a separate transport. Respect explicit HTTP client overrides.
                        if (outbound["derp_region"] != null && outbound["derp_servers"] == null) {
                            if (outbound["http_client"] == null) {
                                outbound["http_client"] = mutableMapOf<String, Any?>()
                            }
                            outbound.getObject("http_client")?.putIfAbsent("detour", detour)
                        }
                    }
                    else -> outbound.remove("domain_resolver")
                }
            }

            // Mirror the shape of what was just emitted, so traffic accounting can walk
            // a connection back to every profile that carried it. ProxyEntity equality
            // includes mutable bean state (finalAddress/finalPort), so profiles are
            // collected by their stable database id.
            val chainIDs = resolvedChain.containers.mapTo(HashSet()) { it.entity.id }
            val detourLinkByFrom = resolvedChain.links.associateBy { it.from }
            for (entry in profileList) {
                trafficProfiles.putIfAbsent(entry.entity.id, entry.entity)
                val owners = entry.referencePath.filterTo(LinkedHashSet()) { it in chainIDs }
                owners.add(entry.entity.id)
                val detourTag = detourLinkByFrom[entry.key]?.let { link ->
                    val targetTag = checkNotNull(reservedTags[link.to])
                    val targetEntity = checkNotNull(profileEntriesByKey[link.to]).entity
                    link.toParameters.derivedTag(targetTag, targetEntity)
                }
                val memberTags = resolvedChain.proxySetMembers[entry.key].orEmpty().map { member ->
                    val memberTag = checkNotNull(reservedTags[member.target.key])
                    member.parameters.derivedTag(memberTag, member.target.entity)
                }.distinct()
                val baseTag = reservedTags.getValue(entry.key)
                val node = TrafficNode(profileIDs = owners, detour = detourTag, memberTags = memberTags)
                trafficGraph[baseTag] = node
                for (ref in parameters[entry.key].orEmpty()) {
                    val derived = ref.derivedTag(baseTag, entry.entity)
                    tagToID[derived] = entry.entity.id
                    trafficGraph[derived] = node
                }
            }

            for (container in resolvedChain.containers) {
                trafficProfiles.putIfAbsent(container.entity.id, container.entity)
            }
            trafficProfiles.putIfAbsent(entity.id, entity)

            val firstChainTag = reservedTags.getValue(rootEntry.key)
            val rootRef = OutboundReference.of(firstChainTag, resolvedChain.rootParameters)
            if (chainId == 0L) {
                mainRef = rootRef
                mainTag = resolvedChain.rootParameters.derivedTag(firstChainTag, rootEntry.entity)
            }
            if (isProxySet) {
                val proxySetEntry = profileList.first {
                    it.entity.id == entity.id && it.referencePath.isEmpty()
                }
                val proxySetTag = checkNotNull(reservedTags[proxySetEntry.key])

                // Keep selector above its children.
                val proxySetIndex = outbounds!!.indexOfLast { it["tag"] == proxySetTag }
                if (proxySetIndex in outboundChunkStart..outbounds!!.lastIndex) {
                    outbounds!!.add(outboundChunkStart, outbounds!!.removeAt(proxySetIndex))
                }
            }

            return rootRef
        }

        // build outbounds
        rootRefMap[proxy.id] = buildChain(0, proxy)
        // build outbounds from route item
        extraProxies.forEach { [key, p] ->
            rootRefMap[key] = buildChain(key, p)
        }

        // apply user rules
        for (rule in extraRules) {
            val (packageNames, processRules) = parseRuleProcessRules(
                rule.packages,
                defaultToPackage = PlatformInfo.isAndroid,
            )
            val packageNameRegexes = rule.packageNameRegex.blankAsNull()?.split("\n").orEmpty()
            if (!rule.invert && !rule.routesDirect()) {
                ruleAppPackageNames.addAll(packageNames)
                ruleAppPackageNameRegexes.addAll(packageNameRegexes)
            }

            val ruleObj = Rule_Default().apply {
                action = SingBoxConstants.ACTION_ROUTE
                if (rule.invert) {
                    invert = true
                }
                if (packageNames.isNotEmpty()) {
                    package_name = packageNames.toListable()
                }
                if (packageNameRegexes.isNotEmpty()) {
                    package_name_regex = packageNameRegexes.toListable()
                }
                if (processRules.isNotEmpty()) {
                    makeProcessRule(processRules)
                }
                var domainList: List<RuleItem> = listOf()
                var ipList: List<RuleItem> = listOf()
                if (rule.domains.isNotBlank()) {
                    domainList = RuleItem.parseRules(rule.domains.listByLineOrComma(), true)
                    makeCommonRule(domainList, false)
                }
                if (rule.ip.isNotBlank()) {
                    ipList = RuleItem.parseRules(rule.ip.listByLineOrComma(), false)
                    makeCommonRule(ipList, true)
                }
                if (rule.port.isNotBlank()) {
                    port = listableOf()
                    port_range = listableOf()
                    rule.port.listByLineOrComma().forEach {
                        if (it.contains(":")) {
                            port_range!!.add(it)
                        } else {
                            it.toIntOrNull()?.apply { port!!.add(this) }
                        }
                    }
                }
                if (rule.sourcePort.isNotBlank()) {
                    source_port = listableOf()
                    source_port_range = listableOf()
                    rule.sourcePort.listByLineOrComma().forEach {
                        if (it.contains(":")) {
                            source_port_range!!.add(it)
                        } else {
                            it.toIntOrNull()?.apply { source_port!!.add(this) }
                        }
                    }
                }
                if (rule.network.isNotEmpty()) {
                    network = rule.network.toListable()
                }
                if (rule.source.isNotBlank()) {
                    val sourceIPs = listableOf<String>()
                    for (source in rule.source.listByLineOrComma()) {
                        if (source == RuleItem.CONTENT_PRIVATE) {
                            source_ip_is_private = true
                        } else {
                            sourceIPs.add(source)
                        }
                    }
                    if (sourceIPs.isNotEmpty()) source_ip_cidr = sourceIPs
                }
                if (rule.protocol.isNotEmpty()) {
                    protocol = rule.protocol.toListable()
                }
                if (rule.clientType.isNotBlank()) {
                    client = rule.clientType.listByLineOrComma().toListable()
                }
                if (rule.ssid.isNotBlank()) {
                    wifi_ssid = rule.ssid.listByLineOrComma().toListable()
                }
                if (rule.bssid.isNotBlank()) {
                    wifi_bssid = rule.bssid.listByLineOrComma().toListable()
                }
                if (rule.clashMode.isNotBlank()) {
                    clash_mode = rule.clashMode
                }
                if (rule.networkType.isNotEmpty()) {
                    network_type = rule.networkType.toListable()
                }
                if (rule.networkIsExpensive) {
                    network_is_expensive = true
                }
                if (rule.networkInterfaceAddress.isNotEmpty()) {
                    network_interface_address = rule.networkInterfaceAddress
                        .mapValuesTo(mutableMapOf()) { [_, addresses] ->
                            addresses.listByLineOrComma().toListable()
                        }
                }

                fun RuleItem.isResponseOnlyRule(): Boolean {
                    return content == RuleItem.CONTENT_ANY || content == RuleItem.CONTENT_PRIVATE
                }

                val requestDNSRules = domainList.filter { it.dns && !it.isResponseOnlyRule() }
                val responseDNSRules = buildList {
                    addAll(domainList.filter { it.dns && it.isResponseOnlyRule() })
                    addAll(ipList.filter { it.dns })
                }

                fun DNSRule_Default.applyDnsBase(
                    useFakeQueryScope: Boolean = false,
                ): DNSRule_Default {
                    if (rule.invert) {
                        invert = true
                    }
                    if (packageNames.isNotEmpty()) package_name = packageNames.toListable()
                    if (packageNameRegexes.isNotEmpty()) {
                        package_name_regex = packageNameRegexes.toListable()
                    }
                    if (processRules.isNotEmpty()) {
                        makeProcessRule(processRules)
                    }
                    if (rule.clashMode.isNotBlank()) {
                        clash_mode = rule.clashMode
                    }
                    if (requestDNSRules.isNotEmpty()) {
                        makeCommonRule(requestDNSRules)
                    }
                    if (useFakeQueryScope) {
                        inbound = listableOf(TAG_TUN)
                        query_type = DNS_QUERY_TYPE_ADDRESS
                    }
                    return this
                }

                fun buildDnsRules(
                    action: String? = null,
                    group: DNSServerGroup? = null,
                    useFakeQueryScope: Boolean = false,
                ): MutableList<JSONMap>? {
                    val hasResponseRule = DNSRule_Default().apply {
                        makeResponseRule(responseDNSRules)
                    }.let { !it.checkEmpty() }
                    val terminalAction = if (
                        hasResponseRule &&
                        action == SingBoxConstants.ACTION_ROUTE &&
                        group?.primaryTag == TAG_DNS_REMOTE
                    ) {
                        SingBoxConstants.ACTION_RESPOND
                    } else {
                        action
                    }
                    val terminalRule = DNSRule_Default().applyDnsBase(useFakeQueryScope).apply {
                        if (hasResponseRule) {
                            match_response = DNSRuleMatchResponse(true)
                            makeResponseRule(responseDNSRules)
                        }
                        this.action = terminalAction
                        this.server = ifOrNull(terminalAction != SingBoxConstants.ACTION_RESPOND) {
                            group?.primaryTag
                        }
                    }
                    if (!hasResponseRule) {
                        if (terminalRule.checkEmpty()) return null
                        if (group?.races == true && terminalAction == SingBoxConstants.ACTION_ROUTE) {
                            return group.routeRules {
                                val _ = applyDnsBase(useFakeQueryScope)
                            }.toMutableList()
                        }
                        return mutableListOf(terminalRule.asKxsMap())
                    }
                    val evaluateRule = DNSRule_Default().applyDnsBase(useFakeQueryScope).apply {
                        this.action = SingBoxConstants.ACTION_EVALUATE
                        this.server = remoteDNSGroup.primaryTag
                    }
                    return mutableListOf(
                        evaluateRule.asKxsMap(),
                        terminalRule.asKxsMap(),
                    )
                }

                fun resolveCustomRuleOutbound(outID: Long): OutboundReference? {
                    val baseRef = rootRefMap[outID] ?: return null
                    val params = ruleParameters[rule.id] ?: return baseRef
                    return OutboundReference.of(baseRef.tag, params)
                }

                var dnsRuleList: MutableList<JSONMap>? = null
                when (val ruleAction = rule.action) {
                    "", SingBoxConstants.ACTION_ROUTE -> {
                        action = SingBoxConstants.ACTION_ROUTE

                        when (val outID = rule.outbound) {
                            RuleEntity.OUTBOUND_DIRECT -> {
                                if (dnsRuleList == null) {
                                    dnsRuleList = buildDnsRules(
                                        action = SingBoxConstants.ACTION_ROUTE,
                                        group = if (fakeDNSForAll) {
                                            fakeDNSGroup
                                        } else {
                                            directDNSGroup
                                        },
                                    )
                                }
                                outbound = OutboundReference(TAG_DIRECT)
                            }

                            RuleEntity.OUTBOUND_PROXY -> {
                                if (dnsRuleList == null) {
                                    dnsRuleList = buildDnsRules(
                                        action = SingBoxConstants.ACTION_ROUTE,
                                        group = if (useFakeDns) {
                                            fakeDNSGroup
                                        } else {
                                            remoteDNSGroup
                                        },
                                        useFakeQueryScope = useFakeDns,
                                    )
                                }
                                outbound = mainRef
                            }

                            RuleEntity.OUTBOUND_BLOCK -> {
                                if (dnsRuleList == null) {
                                    dnsRuleList = buildDnsRules(
                                        action = SingBoxConstants.ACTION_REJECT,
                                    )
                                }
                                outbound = OutboundReference(TAG_BLOCK)
                            }

                            RuleEntity.OUTBOUND_BRIDGE -> {
                                outbound = OutboundReference(TAG_BRIDGE)
                            }

                            else -> outbound = resolveCustomRuleOutbound(outID)
                        }
                    }

                    SingBoxConstants.ACTION_BYPASS -> {
                        action = ruleAction
                        outbound = when (val outID = rule.outbound) {
                            RuleEntity.OUTBOUND_PROXY -> mainRef
                            RuleEntity.OUTBOUND_DIRECT -> OutboundReference(TAG_DIRECT)
                            RuleEntity.OUTBOUND_BLOCK -> OutboundReference(TAG_BLOCK)
                            RuleEntity.OUTBOUND_BRIDGE -> OutboundReference(TAG_BRIDGE)
                            else -> resolveCustomRuleOutbound(outID)
                        }
                    }

                    SingBoxConstants.ACTION_ROUTE_OPTIONS -> {
                        action = ruleAction

                        override_address = rule.overrideAddress.blankAsNull()
                        override_port = rule.overridePort.takeIf { it > 0 }
                        tls_fragment = rule.tlsFragment.blankAsNull()?.let(::TLSFragment)
                        if (rule.tlsFragment == SingBoxConstants.TLS_FRAGMENT_SEGMENT) {
                            tls_fragment_fallback_delay =
                                rule.tlsFragmentFallbackDelay.blankAsNull()
                        }
                        tls_spoof = rule.tlsSpoof.blankAsNull()
                        tls_spoof_method = rule.tlsSpoofMethod.blankAsNull()
                    }

                    SingBoxConstants.ACTION_RESOLVE -> {
                        action = ruleAction

                        if (rule.resolveRouteOnly) {
                            route_only = true
                        }
                        strategy = rule.resolveStrategy
                        if (rule.resolveDisableCache) {
                            disable_cache = true
                        }
                        rewrite_ttl = rule.resolveRewriteTTL.takeIf { it >= 0 }
                        client_subnet = rule.resolveClientSubnet.blankAsNull()
                    }

                    SingBoxConstants.ACTION_SNIFF -> {
                        action = ruleAction

                        timeout = rule.sniffTimeout.blankAsNull()
                        sniffer = rule.sniffers.takeIf { it.isNotEmpty() }?.toListable()
                    }

                    SingBoxConstants.ACTION_HIJACK_DNS -> {
                        action = ruleAction
                    }

                    SingBoxConstants.ACTION_REJECT -> {
                        if (dnsRuleList == null) {
                            dnsRuleList = buildDnsRules(
                                action = SingBoxConstants.ACTION_REJECT,
                            )
                        }
                        action = ruleAction
                    }

                    else -> error("unsupported action: $ruleAction")
                }

                rule.customDnsConfig.blankAsNull()?.toJsonMapKxs()?.let { customDns ->
                    if (dnsRuleList == null) {
                        dnsRuleList = mutableListOf(customDns)
                    } else {
                        mergeJson(customDns, dnsRuleList.last())
                    }
                }
                dnsRuleList?.let {
                    userDNSRuleList.addAll(it)
                }

            }

            fun addRule() {
                val ruleMap = ruleObj.asKxsMap()
                rule.customConfig.blankAsNull()?.let {
                    mergeJson(it.toJsonMapKxs(), ruleMap)
                }
                route!!.rules!!.add(ruleMap)
            }
            if (!rule.dnsOnly) {
                if (!ruleObj.checkEmpty()) {
                    // Empty or "route"
                    val needOutbound = when (ruleObj.action) {
                        null, "", SingBoxConstants.ACTION_ROUTE -> true
                        else -> false
                    }
                    if (needOutbound && ruleObj.outbound?.tag.isNullOrBlank()) {
                        showToast(
                            "Warning: " + rule.displayName() + ": A non-existent outbound was specified.",
                            long = true,
                        )
                    } else {
                        addRule()
                    }
                } else if (ruleObj.action != SingBoxConstants.ACTION_ROUTE) {
                    addRule()
                } else if (rule.domains.isBlank() && rule.ip.isBlank()) {
                    addRule()
                }
            }
        }

        outbounds!!.add(
            Outbound_DirectOptions().apply {
                tag = TAG_DIRECT
                type = SingBoxConstants.TYPE_DIRECT
                domain_resolver = DomainResolveOptions().apply {
                    server = if (forTest) {
                        TAG_DNS_LOCAL
                    } else {
                        TAG_DNS_DIRECT
                    }
                    strategy = defaultOr(
                        DataStore.domainStrategyForDirect.get()
                            .replace(DOMAIN_STRATEGY_AUTO, "")
                            .blankAsNull(),
                        { defaultStrategy },
                    )
                }

                if (!forTest) {
                    if (disableTcpKeepAlive) {
                        disable_tcp_keep_alive = false
                    } else {
                        tcp_keep_alive = tcpKeepAliveIdle
                        tcp_keep_alive_interval = tcpKeepAliveInterval
                    }
                    if (networkPreferredInterfaces.isNotEmpty()) {
                        network_type = networkPreferredInterfaces.toListable()
                        network_strategy = mapNetworkInterfaceStrategy(networkInterfaceStrategy)
                    }
                }
            }.asKxsMap(),
        )
        outbounds!!.add(
            Outbound().apply {
                tag = TAG_BLOCK
                type = SingBoxConstants.TYPE_BLOCK
            }.asKxsMap(),
        )
        if (!PlatformInfo.isAndroid && route!!.rules!!.any { it["outbound"] == TAG_BRIDGE }) outbounds!!.add(
            Outbound().apply {
                tag = TAG_BRIDGE
                type = SingBoxConstants.TYPE_BRIDGE
            }.asKxsMap(),
        )

        if (!forTest) localDNSPort?.let {
            inbounds!!.add(
                0,
                Inbound_DirectOptions().apply {
                    type = SingBoxConstants.TYPE_DIRECT
                    tag = TAG_DNS_IN
                    listen = bind
                    listen_port = it
                    override_address = "8.8.8.8"
                    override_port = 53
                },
            )
        }

        // Pre-resolve server domains of the terminal profiles in each expanded graph.
        serverDomainProfiles.forEach(::addServerDomains)

        remoteDns.forEach {
            var address = it
            if (address.contains("://")) {
                address = address.substringAfter("://")
            }
            try {
                Url.parse("https://$address").host?.let { host ->
                    if (!host.isIpAddress()) {
                        preResolveDomains.add(host)
                    }
                }
            } catch (_: Exception) {
            }
        }

        remoteDNSGroup.serverTags.zip(remoteDns).forEach { [tag, link] ->
            dns!!.servers!!.add(
                buildDNSServer(
                    link,
                    mainRef,
                    tag,
                    DomainResolveOptions().apply {
                        server = TAG_DNS_DIRECT
                    },
                ),
            )
        }

        directDNSGroup.serverTags.zip(directDNS).forEach { [tag, link] ->
            dns!!.servers!!.add(
                buildDNSServer(
                    link,
                    null,
                    tag,
                    DomainResolveOptions().apply {
                        server = TAG_DNS_LOCAL
                    },
                ),
            )
        }

        preResolveDomains.dedicatedServers.forEach { [link, group] ->
            dns!!.servers!!.add(
                buildDNSServer(
                    link,
                    null,
                    group.primaryTag,
                    DomainResolveOptions().apply {
                        server = TAG_DNS_LOCAL
                    },
                ),
            )
        }

        // underlyingDns
        dns!!.servers!!.add(
            NewDNSServerOptions_LocalDNSServerOptions().apply {
                tag = TAG_DNS_LOCAL
                type = SingBoxConstants.DNS_TYPE_LOCAL
            },
        )

        // dns object user rules
        dns!!.rules!!.addAll(userDNSRuleList)

        if (forTest) {
            // Always use system DNS for urlTest
            dns!!.servers = mutableListOf(
                NewDNSServerOptions_LocalDNSServerOptions().apply {
                    tag = TAG_DNS_LOCAL
                    type = SingBoxConstants.DNS_TYPE_LOCAL
                },
            )
            dns!!.rules = mutableListOf()
        } else {
            // built-in DNS rules
            // TUN hijack mode handles port 53 automatically;
            // only the local DNS inbound needs an explicit hijack rule.
            localDNSPort?.let {
                route!!.rules!!.add(
                    0,
                    Rule_Default().apply {
                        inbound = listableOf(TAG_DNS_IN)
                        action = SingBoxConstants.ACTION_HIJACK_DNS
                    }.asKxsMap(),
                )
            }

            // FakeDNS obj
            if (useFakeDns) {
                dns!!.servers!!.add(
                    NewDNSServerOptions_FakeIPDNSServerOptions().apply {
                        type = SingBoxConstants.DNS_TYPE_FAKEIP
                        tag = TAG_DNS_FAKE
                        inet4_range = fakeDNSRange4
                        inet6_range = fakeDNSRange6
                    },
                )
                // HTTPS/SVCB answers carry real IP hints that bypass FakeIP.
                dns!!.rules!!.add(
                    DNSRule_Default().apply {
                        query_type = listableOf(DNSQueryType("HTTPS"), DNSQueryType("SVCB"))
                        action = SingBoxConstants.ACTION_PREDEFINED
                        rcode = DNSRCode(SingBoxConstants.RCODE_NOERROR)
                    }.asKxsMap(),
                )
                dns!!.rules!!.add(
                    DNSRule_Default().apply {
                        inbound = listableOf(TAG_TUN)
                        server = TAG_DNS_FAKE
                        disable_cache = true
                        query_type = DNS_QUERY_TYPE_ADDRESS
                    }.asKxsMap(),
                )
            }

            // Pre-filter:
            // Hosts [->mDNS] -> local

            fun addPreferredDNSRule(
                dnsServerTag: String,
                queryType: Listable<DNSQueryType>? = null,
            ) {
                dns!!.rules!!.add(
                    0,
                    DNSRule_Default().apply {
                        preferred_by = listableOf(dnsServerTag)
                        server = dnsServerTag
                        query_type = queryType
                    }.asKxsMap(),
                )
            }

            addPreferredDNSRule(
                TAG_DNS_LOCAL,
                ifOrNull(!localDNSSupportRaw) {
                    DNS_QUERY_TYPE_ADDRESS
                },
            )

            // VPN with server-push DNS
            // What if a endpoint on demand while using this DNS? This may be a bug, change it until user noticing it.
            for ([endpointTag, dnsType] in vpnWithPushDNS) {
                val dnsTag = "dns-${endpointTag}"
                val server = when (dnsType) {
                    SingBoxConstants.DNS_TYPE_OPENCONNECT -> {
                        SingBoxOptions.NewDNSServerOptions_OpenConnectDNSServerOptions().apply {
                            type = dnsType
                            tag = dnsTag
                            endpoint = endpointTag
                        }
                    }

                    SingBoxConstants.DNS_TYPE_OPENVPN -> {
                        SingBoxOptions.NewDNSServerOptions_OpenVPNDNSServerOptions().apply {
                            type = dnsType
                            tag = dnsTag
                            endpoint = endpointTag
                        }
                    }

                    SingBoxConstants.DNS_TYPE_IKEV2 -> {
                        SingBoxOptions.NewDNSServerOptions_IKEv2DNSServerOptions().apply {
                            type = dnsType
                            tag = dnsTag
                            endpoint = endpointTag
                        }
                    }

                    SingBoxConstants.DNS_TYPE_SSTP -> {
                        SingBoxOptions.NewDNSServerOptions_SSTPDNSServerOptions().apply {
                            type = dnsType
                            tag = dnsTag
                            endpoint = endpointTag
                        }
                    }

                    SingBoxConstants.DNS_TYPE_NETBIRD -> {
                        SingBoxOptions.NewDNSServerOptions_NetBirdDNSServerOptions().apply {
                            type = dnsType
                            tag = dnsTag
                            endpoint = endpointTag
                        }
                    }

                    SingBoxConstants.DNS_TYPE_TAILSCALE -> {
                        SingBoxOptions.NewDNSServerOptions_TailscaleDNSServerOptions().apply {
                            type = dnsType
                            tag = dnsTag
                            endpoint = endpointTag
                        }
                    }

                    else -> error("unsupported VPN DNS type: $dnsType")
                }
                dns!!.servers!!.add(server)
                addPreferredDNSRule(dnsTag)
            }

            // mDNS
            // Make sure mDNS rule is before local, because raw local includes mDNS
            val resolveMDNSByLocal = localDNSSupportRaw && mDNSInterfaces == null
            if (!resolveMDNSByLocal) {
                dns!!.servers!!.add(
                    NewDNSServerOptions_MDNSDNSServerOptions().apply {
                        type = SingBoxConstants.DNS_TYPE_MDNS
                        tag = TAG_DNS_MDNS
                        `interface` = mDNSInterfaces?.toListable()
                    },
                )
                addPreferredDNSRule(TAG_DNS_MDNS)
            }

            dnsHosts?.let {
                dns!!.servers!!.add(
                    NewDNSServerOptions_HostsDNSServerOptions().apply {
                        type = SingBoxConstants.DNS_TYPE_HOSTS
                        tag = TAG_DNS_HOSTS
                        predefined = it.toListableMap()
                    },
                )
                addPreferredDNSRule(TAG_DNS_HOSTS)
            }

            dns!!.rules!!.addAll(0, preResolveDomains.rules())

            if (remoteDNSGroup.races) {
                dns!!.rules!!.addAll(remoteDNSGroup.routeRules {})
            }
        }
        route!!.final_ = mainRef
        if (!forTest) dns!!.final_ = remoteDNSGroup.primaryTag

        if (forExport) {
            certificate = buildExportCertificateOptions(
                certProvider = DataStore.certProvider.get(),
                externalAssetsDir = repository.externalAssetsDir,
            )
            http_clients = mutableListOf(
                SingBoxOptions.HTTPClient().apply {
                    tag = TAG_HTTP_CLIENT_DEFAULT
                    detour = mainRef
                },
            )
            route!!.default_http_client = TAG_HTTP_CLIENT_DEFAULT
        }

        // mapping for plugin
        for ([serverInfo, inboundTags] in mappingOverride) {
            route!!.rules!!.add(
                0,
                Rule_Default().apply {
                    action = SingBoxConstants.ACTION_ROUTE_OPTIONS
                    inbound = inboundTags.toListable()
                    override_address = serverInfo.first
                    override_port = serverInfo.second
                }.asKxsMap(),
            )
        }

        if (bypassPluginPaths.isNotEmpty()) {
            route!!.rules!!.add(
                0,
                Rule_Default().apply {
                    action = SingBoxConstants.ACTION_BYPASS
                    process_path = bypassPluginPaths.toListable()
                    outbound = OutboundReference(TAG_DIRECT)
                }.asKxsMap(),
            )
        }

        val ruleSetSource = ifOrNull(forExport) {
            exportRuleSetSource()
        } ?: RuleSetSource.Local(
            geoDir = routeGeoDir(repository.externalAssetsDir).invariantPathString(),
            customGeoDir = routeCustomGeoDir(repository.externalAssetsDir).invariantPathString(),
            assets = SagerDatabase.assetDao.getAll().first(),
        )
        buildRuleSets(ruleSetSource)
        partitionEndpoints()
    }.let {
        val optionsMap = it.toKxs().asKxsMap().apply {
            optionsToMerge.blankAsNull()?.toJsonMapKxs()?.let { jsonMap ->
                mergeJson(jsonMap, this)
            }
        }
        ConfigBuildResult(
            kxs.encodeToString(optionsMap.toJsonElementKxs()),
            ConfigMetadata(
                mainTag = mainTag,
                externalIndex = externalIndexMap,
                protectedPluginPorts = protectedPluginPorts,
                trafficProfiles = trafficProfiles.values.toList(),
                tagToID = tagToID,
                trafficGraph = trafficGraph,
                ruleApps = RuleApps(ruleAppPackageNames, ruleAppPackageNameRegexes),
            ),
        )
    }

}

private suspend fun exportRuleSetSource(): RuleSetSource.Remote? {
    // "https://raw.githubusercontent.com/SagerNet/sing-geosite/rule-set/geosite-cn.srs"
    val pathPrefix = "https://raw.githubusercontent.com"
    val provider = DataStore.rulesProvider.get()

    val normalBranch = "rule-set"
    val geoipBranch = normalBranch
    val geositeBranch = if (RuleProvider.hasUnstableBranch(provider)) {
        "rule-set-unstable"
    } else {
        normalBranch
    }

    val repositoryOwner = when (provider) {
        RuleProvider.OFFICIAL -> "SagerNet"
        RuleProvider.LOYALSOLDIER -> "xchacha20-poly1305"
        RuleProvider.CHOCOLATE4U -> "Chocolate4U"
        else -> return null // Can't generate.
    }

    return RuleSetSource.Remote(
        geoipPrefix = "$pathPrefix/$repositoryOwner/sing-geoip/$geoipBranch",
        geositePrefix = "$pathPrefix/$repositoryOwner/sing-geosite/$geositeBranch",
        assets = SagerDatabase.assetDao.getAll().first(),
    )
}

/**
 * Partition outbounds and endpoints.
 */
fun MyOptions.partitionEndpoints() {
    val pair = outbounds!!.partition { isEndpoint(it["type"].toString()) }
    endpoints = pair.first.toMutableList()
    outbounds = pair.second.toMutableList()
}

fun mapNetworkInterfaceStrategy(strategy: Int): String = when (strategy) {
    NetworkInterfaceStrategy.DEFAULT -> SingBoxConstants.STRATEGY_DEFAULT
    NetworkInterfaceStrategy.HYBRID -> SingBoxConstants.STRATEGY_HYBRID
    NetworkInterfaceStrategy.FALLBACK -> SingBoxConstants.STRATEGY_FALLBACK
    else -> throw IllegalStateException()
}

internal fun buildExportCertificateOptions(
    certProvider: Int,
    externalAssetsDir: PlatformFile,
    isAndroid: Boolean = PlatformInfo.isAndroid,
): SingBoxOptions.CertificateOptions? {
    val storeName = when (certProvider) {
        CertProvider.CHROME -> SingBoxConstants.CERTIFICATE_STORE_CHROME
        CertProvider.MOZILLA -> SingBoxConstants.CERTIFICATE_STORE_MOZILLA
        else -> null
    }
    val customCertificate = ifOrNull(isAndroid) {
        externalAssetsDir.resolve(CUSTOM_CA_FILE)
            .takeIf { it.isRegularFile() }
            ?.readText()
            ?.blankAsNull()
    }
    if (storeName == null && customCertificate == null) return null
    return SingBoxOptions.CertificateOptions().apply {
        store = storeName
        if (customCertificate != null) {
            certificate = customCertificate.lines().toListable()
        }
    }
}
