@file:Suppress("PropertyName")

package fr.husi.fmt.singbox

import fr.husi.fmt.singbox.SingBoxOptions.CertificateOptions
import fr.husi.fmt.singbox.SingBoxOptions.DomainResolveOptions
import fr.husi.fmt.singbox.SingBoxOptions.ExperimentalOptions
import fr.husi.fmt.singbox.SingBoxOptions.HTTPClient
import fr.husi.fmt.singbox.SingBoxOptions.Inbound
import fr.husi.fmt.singbox.SingBoxOptions.LogOptions
import fr.husi.fmt.singbox.SingBoxOptions.NTPOptions
import fr.husi.fmt.singbox.SingBoxOptions.NewDNSServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.OptimisticDNSOptions
import fr.husi.fmt.singbox.SingBoxOptions.RuleSet
import fr.husi.fmt.singbox.SingBoxOptions.Service
import fr.husi.fmt.singbox.SingBoxOptions.SingBoxOption
import fr.husi.ktx.toJsonObjectKxs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable as KxsSerializable
import kotlinx.serialization.json.JsonObject

open class MyOptions : SingBoxOption() {
    @JvmField
    var `$schema`: String? = null

    @JvmField
    var log: LogOptions? = null

    @JvmField
    var dns: MyDNSOptions? = null

    @JvmField
    var ntp: NTPOptions? = null

    @JvmField
    var certificate: CertificateOptions? = null

    @JvmField
    var http_clients: MutableList<HTTPClient>? = null

    @JvmField
    var inbounds: MutableList<Inbound>? = null

    @JvmField
    var outbounds: MutableList<MutableMap<String, Any?>>? = null

    @JvmField
    var endpoints: MutableList<MutableMap<String, Any?>>? = null

    @JvmField
    var route: MyRouteOptions? = null

    @JvmField
    var services: MutableList<Service>? = null

    @JvmField
    var experimental: ExperimentalOptions? = null
}

open class MyDNSOptions : SingBoxOption() {
    @JvmField
    var servers: MutableList<NewDNSServerOptions>? = null

    @JvmField
    var rules: MutableList<MutableMap<String, Any?>>? = null

    @SerialName("final")
    @JvmField
    var final_: String? = null

    @JvmField
    var reverse_mapping: Boolean? = null

    @JvmField
    var strategy: String? = null

    @JvmField
    var disable_cache: Boolean? = null

    @JvmField
    var disable_expire: Boolean? = null

    @JvmField
    var independent_cache: Boolean? = null

    @JvmField
    var cache_capacity: Int? = null

    @JvmField
    var optimistic: OptimisticDNSOptions? = null

    @JvmField
    var client_subnet: String? = null
}

open class MyRouteOptions : SingBoxOption() {
    @JvmField
    var rules: MutableList<MutableMap<String, Any?>>? = null

    @JvmField
    var rule_set: MutableList<RuleSet>? = null

    @SerialName("final")
    @JvmField
    var final_: OutboundReference? = null

    @JvmField
    var find_process: Boolean? = null

    @JvmField
    var auto_detect_interface: Boolean? = null

    @JvmField
    var override_android_vpn: Boolean? = null

    @JvmField
    var default_interface: String? = null

    @JvmField
    var default_mark: FwMark? = null

    @JvmField
    var default_domain_resolver: DomainResolveOptions? = null

    @JvmField
    var default_network_strategy: String? = null

    @JvmField
    var default_network_type: Listable<String>? = null

    @JvmField
    var default_fallback_network_type: Listable<String>? = null

    @JvmField
    var default_fallback_delay: String? = null

    @JvmField
    var default_http_client: String? = null
}

@KxsSerializable
data class MyDNSOptionsKxs(
    val servers: List<JsonObject>? = null,
    val rules: List<JsonObject>? = null,
    @SerialName("final")
    val final_: String? = null,
    val reverse_mapping: Boolean? = null,
    val strategy: String? = null,
    val disable_cache: Boolean? = null,
    val disable_expire: Boolean? = null,
    val independent_cache: Boolean? = null,
    val cache_capacity: Int? = null,
    val optimistic: OptimisticDNSOptions? = null,
    val client_subnet: String? = null,
)

@KxsSerializable
data class MyRouteOptionsKxs(
    val rules: List<JsonObject>? = null,
    val rule_set: List<JsonObject>? = null,
    @SerialName("final")
    val final_: OutboundReference? = null,
    val find_process: Boolean? = null,
    val auto_detect_interface: Boolean? = null,
    val override_android_vpn: Boolean? = null,
    val default_interface: String? = null,
    val default_mark: FwMark? = null,
    val default_domain_resolver: DomainResolveOptions? = null,
    val default_network_strategy: String? = null,
    val default_network_type: Listable<String>? = null,
    val default_fallback_network_type: Listable<String>? = null,
    val default_fallback_delay: String? = null,
    val default_http_client: String? = null,
)

@KxsSerializable
data class MyOptionsKxs(
    val `$schema`: String? = null,
    val log: LogOptions? = null,
    val dns: MyDNSOptionsKxs? = null,
    val ntp: NTPOptions? = null,
    val certificate: CertificateOptions? = null,
    val http_clients: List<HTTPClient>? = null,
    val inbounds: List<JsonObject>? = null,
    val outbounds: List<JsonObject>? = null,
    val endpoints: List<JsonObject>? = null,
    val route: MyRouteOptionsKxs? = null,
    val services: List<JsonObject>? = null,
    val experimental: ExperimentalOptions? = null,
)

fun MyDNSOptions.toKxs(): MyDNSOptionsKxs = MyDNSOptionsKxs(
    servers = servers?.map { it.toJsonObjectKxs() },
    rules = rules?.map { it.toJsonObjectKxs() },
    final_ = final_,
    reverse_mapping = reverse_mapping,
    strategy = strategy,
    disable_cache = disable_cache,
    disable_expire = disable_expire,
    independent_cache = independent_cache,
    cache_capacity = cache_capacity,
    optimistic = optimistic,
    client_subnet = client_subnet,
)

fun MyRouteOptions.toKxs(): MyRouteOptionsKxs = MyRouteOptionsKxs(
    rules = rules?.map { it.toJsonObjectKxs() },
    rule_set = rule_set?.map { it.toJsonObjectKxs() },
    final_ = final_,
    find_process = find_process,
    auto_detect_interface = auto_detect_interface,
    override_android_vpn = override_android_vpn,
    default_interface = default_interface,
    default_mark = default_mark,
    default_domain_resolver = default_domain_resolver,
    default_network_strategy = default_network_strategy,
    default_network_type = default_network_type,
    default_fallback_network_type = default_fallback_network_type,
    default_fallback_delay = default_fallback_delay,
    default_http_client = default_http_client,
)

fun MyOptions.toKxs(): MyOptionsKxs = MyOptionsKxs(
    `$schema` = `$schema`,
    log = log,
    dns = dns?.toKxs(),
    ntp = ntp,
    certificate = certificate,
    http_clients = http_clients,
    inbounds = inbounds?.map { it.toJsonObjectKxs() },
    outbounds = outbounds?.map { it.toJsonObjectKxs() },
    endpoints = endpoints?.map { it.toJsonObjectKxs() },
    route = route?.toKxs(),
    services = services?.map { it.toJsonObjectKxs() },
    experimental = experimental,
)
