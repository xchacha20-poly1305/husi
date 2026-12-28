package fr.husi.fmt

import fr.husi.database.AssetEntity
import fr.husi.fmt.singbox.MyOptions
import fr.husi.fmt.singbox.MyRouteOptions
import fr.husi.fmt.singbox.OutboundReference
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions.DNSRule_Default
import fr.husi.fmt.singbox.SingBoxOptions.DomainResolveOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions_LocalDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions_RemoteDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions_RemoteHTTPSDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions_RemoteTLSDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.OutboundTLSOptions
import fr.husi.fmt.singbox.SingBoxOptions.RuleSet_Local
import fr.husi.fmt.singbox.SingBoxOptions.RuleSet_Remote
import fr.husi.fmt.singbox.SingBoxOptions.Rule_Default
import fr.husi.fmt.singbox.listableOf
import fr.husi.fmt.singbox.toListable
import fr.husi.ktx.blankAsNull
import io.github.xchacha20_poly1305.kpuri.Url

fun DNSRule_Default.makeCommonRule(list: List<RuleItem>) {
    domain = listableOf()
    domain_suffix = listableOf()
    domain_regex = listableOf()
    domain_keyword = listableOf()
    rule_set = listableOf()

    for (rule in list) {
        when (rule.content) {
            RuleItem.CONTENT_ANY -> {
                ip_accept_any = true
                continue
            }

            RuleItem.CONTENT_PRIVATE -> {
                ip_is_private = true
                continue
            }
        }

        when (rule.type) {
            RuleItem.TYPE_FLAG_RULE_SET -> rule_set!!.add(rule.content)
            RuleItem.TYPE_FLAG_FULL -> domain!!.add(rule.content)
            RuleItem.TYPE_FLAG_DOMAIN_SUFFIX -> domain_suffix!!.add(rule.content)
            RuleItem.TYPE_FLAG_REGEX -> domain_regex!!.add(rule.content)
            else -> domain_keyword!!.add(rule.content)
        }
    }

    rule_set?.removeIf { it.isBlank() }
    domain?.removeIf { it.isBlank() }
    domain_suffix?.removeIf { it.isBlank() }
    domain_regex?.removeIf { it.isBlank() }
    domain_keyword?.removeIf { it.isBlank() }

    if (ip_is_private == false) ip_is_private = null
    if (ip_accept_any == false) ip_accept_any = null
    if (rule_set?.isEmpty() == true) rule_set = null
    if (domain?.isEmpty() == true) domain = null
    if (domain_suffix?.isEmpty() == true) domain_suffix = null
    if (domain_regex?.isEmpty() == true) domain_regex = null
    if (domain_keyword?.isEmpty() == true) domain_keyword = null
}

fun DNSRule_Default.makeResponseRule(list: List<RuleItem>) {
    ip_cidr = listableOf()
    if (rule_set == null) rule_set = listableOf()

    for (rule in list) {
        when (rule.content) {
            RuleItem.CONTENT_ANY -> {
                ip_accept_any = true
                continue
            }

            RuleItem.CONTENT_PRIVATE -> {
                ip_is_private = true
                continue
            }
        }

        when (rule.type) {
            RuleItem.TYPE_FLAG_RULE_SET -> rule_set!!.add(rule.content)
            else -> ip_cidr!!.add(rule.content)
        }
    }

    rule_set?.removeIf { it.isBlank() }
    ip_cidr?.removeIf { it.isBlank() }
    if (rule_set?.isEmpty() == true) rule_set = null
    if (ip_cidr?.isEmpty() == true) ip_cidr = null
    if (ip_is_private == false) ip_is_private = null
    if (ip_accept_any == false) ip_accept_any = null
}

fun DNSRule_Default.checkEmpty(): Boolean {
    if (match_response != null) return false
    if (ip_cidr?.isNotEmpty() == true) return false
    if (ip_is_private == true) return false
    if (ip_accept_any == true) return false
    if (ip_match_ptr == true) {
        return false
    }
    if (rule_set?.isNotEmpty() == true) return false
    if (domain?.isNotEmpty() == true) return false
    if (domain_suffix?.isNotEmpty() == true) return false
    if (domain_regex?.isNotEmpty() == true) return false
    if (domain_keyword?.isNotEmpty() == true) return false
    if (response_rcode != null) return false
    if (response_answer?.isNotEmpty() == true) return false
    if (response_ns?.isNotEmpty() == true) return false
    if (response_extra?.isNotEmpty() == true) return false
    if (process_name?.isNotEmpty() == true) return false
    if (process_path?.isNotEmpty() == true) return false
    if (process_path_regex?.isNotEmpty() == true) return false
    if (package_name?.isNotEmpty() == true) return false
    if (package_name_regex?.isNotEmpty() == true) return false
    if (user?.isNotEmpty() == true) return false
    if (user_id?.isNotEmpty() == true) return false
    if (wifi_ssid?.isNotEmpty() == true) return false
    if (wifi_bssid?.isNotEmpty() == true) return false
    if (clash_mode?.isNotEmpty() == true) return false
    return true
}

fun Rule_Default.makeCommonRule(list: List<RuleItem>, isIP: Boolean) {
    if (isIP) {
        ip_cidr = listableOf()
    } else {
        domain = listableOf()
        domain_suffix = listableOf()
        domain_regex = listableOf()
        domain_keyword = listableOf()
    }
    if (rule_set == null) rule_set = listableOf()

    for (rule in list) {
        if (isIP) {
            when (rule.content) {
                RuleItem.CONTENT_ANY -> continue // just for DNS
                RuleItem.CONTENT_PRIVATE -> {
                    ip_is_private = true
                    continue
                }
            }
            when (rule.type) {
                RuleItem.TYPE_FLAG_RULE_SET -> rule_set!!.add(rule.content)
                else -> ip_cidr!!.add(rule.content)
            }
        } else {
            when (rule.type) {
                RuleItem.TYPE_FLAG_RULE_SET -> rule_set!!.add(rule.content)
                RuleItem.TYPE_FLAG_FULL -> domain!!.add(rule.content)
                RuleItem.TYPE_FLAG_DOMAIN_SUFFIX -> domain_suffix!!.add(rule.content)
                RuleItem.TYPE_FLAG_REGEX -> domain_regex!!.add(rule.content)
                else -> domain_keyword!!.add(rule.content)
            }
        }
    }

    rule_set?.removeIf { it.isBlank() }
    ip_cidr?.removeIf { it.isBlank() }
    domain?.removeIf { it.isBlank() }
    domain_suffix?.removeIf { it.isBlank() }
    domain_regex?.removeIf { it.isBlank() }
    domain_keyword?.removeIf { it.isBlank() }
    if (rule_set?.isEmpty() == true) rule_set = null
    if (ip_cidr?.isEmpty() == true) ip_cidr = null
    if (domain?.isEmpty() == true) domain = null
    if (domain_suffix?.isEmpty() == true) domain_suffix = null
    if (domain_regex?.isEmpty() == true) domain_regex = null
    if (domain_keyword?.isEmpty() == true) domain_keyword = null
    if (ip_is_private == false) ip_is_private = null
}

fun Rule_Default.checkEmpty(): Boolean {
    if (ip_cidr?.isNotEmpty() == true) return false
    if (rule_set?.isNotEmpty() == true) return false
    if (ip_is_private == true) return false
    if (source_ip_is_private == true) return false

    if (domain?.isNotEmpty() == true) return false
    if (domain_suffix?.isNotEmpty() == true) return false
    if (domain_regex?.isNotEmpty() == true) return false
    if (domain_keyword?.isNotEmpty() == true) return false
    if (process_name?.isNotEmpty() == true) return false
    if (process_path?.isNotEmpty() == true) return false
    if (process_path_regex?.isNotEmpty() == true) return false
    if (package_name?.isNotEmpty() == true) return false
    if (package_name_regex?.isNotEmpty() == true) return false
    if (user?.isNotEmpty() == true) return false
    if (user_id?.isNotEmpty() == true) return false

    if (port?.isNotEmpty() == true) return false
    if (port_range?.isNotEmpty() == true) return false
    if (source_ip_cidr?.isNotEmpty() == true) return false
    if (wifi_ssid?.isNotEmpty() == true) return false
    if (wifi_bssid?.isNotEmpty() == true) return false
    if (clash_mode?.isNotEmpty() == true) return false
    if (network_type?.isNotEmpty() == true) return false
    if (network_is_expensive == true) return false

    if (override_address?.isNotEmpty() == true) return false
    if (override_port != null && override_port!! > 0) return false
    if (!tls_fragment?.method.isNullOrBlank()) return false
    if (!tls_spoof.isNullOrBlank()) return false

    if (strategy != null) return false
    if (disable_cache == true) return false
    if (rewrite_ttl != null) return false
    if (client_subnet?.isNotEmpty() == true) return false

    if (timeout?.isNotEmpty() == true) return false
    if (sniffer?.isNotEmpty() == true) return false

    return true
}

data class ParsedProcessRules(
    val packageNames: LinkedHashSet<String>,
    val processRules: List<RuleItem>,
)

fun parseRuleProcessRules(
    packages: Set<String>,
    defaultToPackage: Boolean,
): ParsedProcessRules {
    val packageNames = LinkedHashSet<String>()
    val processRules = ArrayList<RuleItem>(packages.size)
    for (rawItem in packages) {
        val item = rawItem.trim().blankAsNull() ?: continue

        val parsed = RuleItem.parseRule(item, defaultDNSBehavior = true)
        val content = parsed.content.trim()
        if (content.isBlank()) continue

        when (parsed.type) {
            RuleItem.TYPE_FLAG_NAME,
            RuleItem.TYPE_FLAG_PATH,
            RuleItem.TYPE_FLAG_REGEX,
            RuleItem.TYPE_USER, RuleItem.TYPE_USER_ID,
                -> processRules.add(RuleItem(type = parsed.type, content = content))

            else -> {
                if (defaultToPackage) {
                    packageNames.add(item)
                } else {
                    processRules.add(
                        RuleItem(
                            type = RuleItem.TYPE_FLAG_PATH,
                            content = content,
                        ),
                    )
                }
            }
        }
    }
    return ParsedProcessRules(packageNames, processRules)
}

fun Rule_Default.makeProcessRule(list: List<RuleItem>) {
    process_name = listableOf()
    process_path = listableOf()
    process_path_regex = listableOf()
    user = listableOf()
    user_id = listableOf()

    for (rule in list) {
        when (rule.type) {
            RuleItem.TYPE_FLAG_NAME -> process_name!!.add(rule.content)
            RuleItem.TYPE_FLAG_REGEX -> process_path_regex!!.add(rule.content)
            RuleItem.TYPE_USER -> user!!.add(rule.content)
            RuleItem.TYPE_USER_ID -> user_id!!.add(rule.content.toInt())
            else -> process_path!!.add(rule.content)
        }
    }

    process_name?.removeIf { it.isBlank() }
    process_path?.removeIf { it.isBlank() }
    process_path_regex?.removeIf { it.isBlank() }
    user?.removeIf { it.isBlank() }
    user_id?.removeIf { it <= 0 }
    if (process_name?.isEmpty() == true) process_name = null
    if (process_path?.isEmpty() == true) process_path = null
    if (process_path_regex?.isEmpty() == true) process_path_regex = null
    if (user?.isEmpty() == true) user = null
    if (user_id?.isEmpty() == true) user_id = null
}

fun DNSRule_Default.makeProcessRule(list: List<RuleItem>) {
    process_name = listableOf()
    process_path = listableOf()
    process_path_regex = listableOf()
    user = listableOf()
    user_id = listableOf()

    for (rule in list) {
        when (rule.type) {
            RuleItem.TYPE_FLAG_NAME -> process_name!!.add(rule.content)
            RuleItem.TYPE_FLAG_REGEX -> process_path_regex!!.add(rule.content)
            RuleItem.TYPE_USER -> user!!.add(rule.content)
            RuleItem.TYPE_USER_ID -> user_id!!.add(rule.content.toInt())
            else -> process_path!!.add(rule.content)
        }
    }

    process_name?.removeIf { it.isBlank() }
    process_path?.removeIf { it.isBlank() }
    process_path_regex?.removeIf { it.isBlank() }
    user?.removeIf { it.isBlank() }
    user_id?.removeIf { it <= 0 }
    if (process_name?.isEmpty() == true) process_name = null
    if (process_path?.isEmpty() == true) process_path = null
    if (process_path_regex?.isEmpty() == true) process_path_regex = null
    if (user?.isEmpty() == true) user = null
    if (user_id?.isEmpty() == true) user_id = null
}

sealed interface RuleSetSource {

    data class Local(
        val geoDir: String,
        val customGeoDir: String,
        val assets: List<AssetEntity>,
    ) : RuleSetSource

    data class Remote(
        val geoipPrefix: String,
        val geositePrefix: String,
        val assets: List<AssetEntity>,
    ) : RuleSetSource
}

private const val GEOIP_TAG_PREFIX = "geoip-"

private const val RULE_SET_PLACEHOLDER_FILE =
    SingBoxConstants.RULE_SET_TAG_PLACEHOLDER + SingBoxConstants.RULE_SET_FILE_SUFFIX

/**
 * Builds all rule-set.
 * This will crate route if route is null,
 * and will refreshes route.rule_set.
 * */
fun MyOptions.buildRuleSets(source: RuleSetSource) {
    val names = hashSetOf<String>()
    if (dns != null) collectSet(names, dns!!.rules)
    if (route != null) collectSet(names, route!!.rules)

    if (names.isEmpty()) return

    if (route == null) route = MyRouteOptions()
    if (route!!.rule_set == null) route!!.rule_set = mutableListOf()
    for (set in route!!.rule_set!!) {
        set.tag?.let { names.addAll(it) }
    }

    val sorted = names.sorted()
    val ruleSets = when (source) {
        is RuleSetSource.Local -> source.buildLocalRuleSets(sorted)
        is RuleSetSource.Remote -> source.buildRemoteRuleSets(sorted)
    }

    route!!.rule_set = ruleSets.toMutableList()
}

private fun List<AssetEntity>.customAssetsByTag(): Map<String, AssetEntity> {
    return filter {
        it.name.endsWith(SingBoxConstants.RULE_SET_FILE_SUFFIX)
    }.associateBy {
        it.name.removeSuffix(SingBoxConstants.RULE_SET_FILE_SUFFIX)
    }
}

private fun RuleSetSource.Local.buildLocalRuleSets(sorted: List<String>): List<RuleSet_Local> {
    val customTags = assets.customAssetsByTag().keys
    val [assetTags, managedTags] = sorted.partition { customTags.contains(it) }

    return buildList {
        if (managedTags.isNotEmpty()) {
            add(buildLocalRuleSet(tags = managedTags, dir = geoDir))
        }
        if (assetTags.isNotEmpty()) {
            add(buildLocalRuleSet(tags = assetTags, dir = customGeoDir))
        }
    }
}

private fun buildLocalRuleSet(tags: List<String>, dir: String) = RuleSet_Local().apply {
    tag = tags.toListable()
    type = SingBoxConstants.RULE_SET_TYPE_LOCAL
    format = SingBoxConstants.RULE_SET_FORMAT_BINARY
    path = "$dir/$RULE_SET_PLACEHOLDER_FILE"
}

private fun RuleSetSource.Remote.buildRemoteRuleSets(sorted: List<String>): List<RuleSet_Remote> {
    val assetsByTag = assets.customAssetsByTag().filterValues { it.url.isNotBlank() }
    val [assetTags, repositoryTags] = sorted.partition { assetsByTag.containsKey(it) }

    val repositoryRuleSets = repositoryTags.groupBy { it.startsWith(GEOIP_TAG_PREFIX) }
        .map { [isIP, tags] ->
            val prefix = if (isIP) {
                geoipPrefix
            } else {
                geositePrefix
            }
            remoteRuleSet(
                tags = tags,
                url = "$prefix/$RULE_SET_PLACEHOLDER_FILE",
            )
        }

    val tagsByPattern = sortedMapOf<String, MutableList<String>>()
    val literalAssets = mutableListOf<Pair<String, String>>() // Tag to URL.
    for (tag in assetTags) {
        val asset = assetsByTag.getValue(tag)
        val pattern = asset.ruleSetURLPattern()
        if (pattern == null) {
            literalAssets.add(tag to asset.url)
        } else {
            tagsByPattern.getOrPut(pattern) { mutableListOf() }.add(tag)
        }
    }

    return buildList {
        addAll(repositoryRuleSets)
        tagsByPattern.mapTo(this) { [pattern, tags] ->
            remoteRuleSet(tags = tags, url = pattern)
        }
        literalAssets.sortedBy { [_, url] ->
            url
        }.mapTo(this) { [tag, url] ->
            remoteRuleSet(tags = listOf(tag), url = url)
        }
    }
}

private fun remoteRuleSet(tags: List<String>, url: String) = RuleSet_Remote().apply {
    tag = tags.toListable()
    type = SingBoxConstants.RULE_SET_TYPE_REMOTE
    format = SingBoxConstants.RULE_SET_FORMAT_BINARY
    this.url = url
}

private fun AssetEntity.ruleSetURLPattern(): String? {
    val fileNameSuffix = "/$name"
    if (!url.endsWith(fileNameSuffix)) return null
    val directoryURL = url.removeSuffix(fileNameSuffix)
    return "$directoryURL/$RULE_SET_PLACEHOLDER_FILE"
}

/**
 * Collects all rule-set in rules.
 * @param rules item should be DNSRule or Rule.
 */
@Suppress("UNCHECKED_CAST")
private fun collectSet(set: MutableSet<String>, rules: List<*>?) {
    if (rules.isNullOrEmpty()) return

    for (rawRule in rules) {
        val rule = rawRule as? Map<*, *> ?: continue
        val nestedRules = rule["rules"] as? List<*>
        val type = (rule["type"] as? String)?.lowercase()
        if (type == "logical" || (type == null && !nestedRules.isNullOrEmpty())) {
            collectSet(set, nestedRules)
            continue
        }

        for (tag in listable<String>(rule["rule_set"]).orEmpty()) {
            if (tag.isNotBlank()) set.add(tag)
        }
    }
}

fun isEndpoint(type: String): Boolean = when (type) {
    SingBoxConstants.TYPE_WIREGUARD -> true
    SingBoxConstants.TYPE_OPENCONNECT -> true
    SingBoxConstants.TYPE_OPENVPN_CLIENT -> true
    SingBoxConstants.TYPE_IKEV2_CLIENT -> true
    SingBoxConstants.TYPE_SSTP_CLIENT -> true
    SingBoxConstants.TYPE_MASQUE_CLIENT -> true
    SingBoxConstants.TYPE_NETBIRD -> true
    SingBoxConstants.TYPE_TAILSCALE -> true
    else -> false
}

fun proxyDisplayName(type: String): String = when (type) {
    SingBoxConstants.TYPE_SELECTOR -> "Selector"
    SingBoxConstants.TYPE_URLTEST -> "URLTest"
    SingBoxConstants.TYPE_BALANCER -> "Balancer"
    SingBoxConstants.TYPE_DIRECT -> "Direct"
    SingBoxConstants.TYPE_BLOCK -> "Block"
    SingBoxConstants.TYPE_BRIDGE -> "Bridge"
    SingBoxConstants.TYPE_SOCKS -> "SOCKS"
    SingBoxConstants.TYPE_HTTP -> "HTTP"
    SingBoxConstants.TYPE_SHADOWSOCKS -> "Shadowsocks"
    SingBoxConstants.TYPE_SNELL -> "Snell"
    SingBoxConstants.TYPE_VMESS -> "VMess"
    SingBoxConstants.TYPE_VLESS -> "VLESS"
    SingBoxConstants.TYPE_TROJAN -> "Trojan"
    SingBoxConstants.TYPE_NAIVE -> "Naive"
    SingBoxConstants.TYPE_HYSTERIA -> "Hysteria"
    SingBoxConstants.TYPE_HYSTERIA2 -> "Hysteria2"
    SingBoxConstants.TYPE_TUIC -> "TUIC"
    SingBoxConstants.TYPE_JUICITY -> "Juicity"
    SingBoxConstants.TYPE_MIERU -> "Mieru"
    SingBoxConstants.TYPE_SSH -> "SSH"
    SingBoxConstants.TYPE_SHADOWTLS -> "ShadowTLS"
    SingBoxConstants.TYPE_ANYTLS -> "AnyTLS"
    SingBoxConstants.TYPE_TRUST_TUNNEL -> "TrustTunnel"
    SingBoxConstants.TYPE_WIREGUARD -> "WireGuard"
    SingBoxConstants.TYPE_OPENCONNECT -> "OpenConnect"
    SingBoxConstants.TYPE_OPENVPN_CLIENT -> "OpenVPN"
    SingBoxConstants.TYPE_IKEV2_CLIENT -> "IKEv2"
    SingBoxConstants.TYPE_SSTP_CLIENT -> "SSTP"
    SingBoxConstants.TYPE_MASQUE_CLIENT -> "MASQUE"
    SingBoxConstants.TYPE_NETBIRD -> "NetBird"
    SingBoxConstants.TYPE_TAILSCALE -> "Tailscale"
    SingBoxConstants.TYPE_TAILCAT -> "Tailcat"
    else -> type
}

/**
 * Turn link to new DNS options.
 */
fun buildDNSServer(
    link: String,
    out: OutboundReference?,
    tag: String,
    domainResolver: DomainResolveOptions,
): NewDNSServerOptions {
    if (link == "local") return NewDNSServerOptions_LocalDNSServerOptions().also {
        it.type = SingBoxConstants.DNS_TYPE_LOCAL
        it.tag = tag
    }

    val url = if (!link.contains("://")) {
        Url.parse("${SingBoxConstants.DNS_TYPE_UDP}://$link")
    } else {
        Url.parse(link)
    }
    val detourRef = out?.takeIf { it.tag.isNotBlank() }
    val resolver = domainResolver.takeIf { detourRef == null }

    return when (val scheme = url.scheme.orEmpty()) {
        SingBoxConstants.DNS_TYPE_TLS -> NewDNSServerOptions_RemoteTLSDNSServerOptions().apply {
            type = scheme
            server = url.host.orEmpty()
            server_port = url.port?.toIntOrNull()
            domain_resolver = resolver
            tls = OutboundTLSOptions().apply {
                enabled = true
            }
            detour = detourRef
        }

        SingBoxConstants.DNS_TYPE_QUIC -> NewDNSServerOptions_RemoteTLSDNSServerOptions().apply {
            type = scheme
            server = url.host.orEmpty()
            server_port = url.port?.toIntOrNull()
            domain_resolver = resolver
            tls = OutboundTLSOptions().apply {
                enabled = true
            }
            detour = detourRef
        }

        "http3", SingBoxConstants.DNS_TYPE_HTTPS, SingBoxConstants.DNS_TYPE_H3 -> NewDNSServerOptions_RemoteHTTPSDNSServerOptions().apply {
            type = if (scheme == "http3") {
                SingBoxConstants.DNS_TYPE_H3
            } else {
                scheme
            }
            server = url.host.orEmpty()
            server_port = url.port?.toIntOrNull()
            domain_resolver = resolver
            tls = OutboundTLSOptions().apply {
                enabled = true
            }
            path = url.path
            detour = detourRef
        }

        SingBoxConstants.DNS_TYPE_TCP -> NewDNSServerOptions_RemoteDNSServerOptions()
            .apply {
                type = SingBoxConstants.DNS_TYPE_TCP
                server = url.host.orEmpty()
                server_port = url.port?.toIntOrNull()
                domain_resolver = resolver
                detour = detourRef
            }

        // "", SingBoxConstants.DNS_TYPE_UDP ->
        else -> NewDNSServerOptions_RemoteDNSServerOptions().apply {
            type = scheme.ifBlank {
                SingBoxConstants.DNS_TYPE_UDP
            }
            server = url.host.orEmpty()
            server_port = url.port?.toIntOrNull()
            domain_resolver = resolver
            detour = detourRef
        }

    }.also {
        it.tag = tag
    }
}
