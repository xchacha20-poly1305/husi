package fr.husi.fmt.netbird

import fr.husi.fmt.singbox.SingBoxConstants.TYPE_NETBIRD
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.ktx.JSONMap
import fr.husi.ktx.asKxsMap
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.mergeJson
import fr.husi.ktx.toJsonElementKxs
import fr.husi.ktx.toJsonMapKxs
import fr.husi.ktx.toJsonStringKxs

private val profileFields = setOf(
    "type",
    "tag",
    "management_url",
    "setup_key",
    "hostname",
    "state_directory",
    "exit_node",
    "congestion_control",
)

fun parseNetBirdEndpoint(json: JSONMap): NetBirdBean = NetBirdBean().apply {
    name = (json["tag"] as? String).orEmpty()
    congestionControl = (json["congestion_control"] as? String).orEmpty()
    managementUrl = (json["management_url"] as? String).orEmpty()
    setupKey = (json["setup_key"] as? String).orEmpty()
    hostname = (json["hostname"] as? String).orEmpty()
    stateDirectory = (json["state_directory"] as? String).orEmpty()
    exitNode = (json["exit_node"] as? String).orEmpty()
    val additionalOptions = json.filterKeys { it !in profileFields }
    if (additionalOptions.isNotEmpty()) {
        customOutboundJson = additionalOptions.toJsonElementKxs().toJsonStringKxs()
    }
}

fun buildNetBirdEndpoint(bean: NetBirdBean, profileId: Long? = null): JSONMap {
    return SingBoxOptions.Endpoint_NetBirdOptions().apply {
        type = TYPE_NETBIRD
        congestion_control = bean.congestionControl.blankAsNull()
        management_url = bean.managementUrl.blankAsNull()
        setup_key = bean.setupKey.blankAsNull()
        hostname = bean.hostname.blankAsNull()
        state_directory = bean.stateDirectory.ifBlank {
            profileId?.let { "netbird-$it" }
        }
        exit_node = bean.exitNode.blankAsNull()
    }.asKxsMap()
}

fun exportNetBirdEndpoint(bean: NetBirdBean): String {
    val endpoint = buildNetBirdEndpoint(bean)
    if (bean.customOutboundJson.isNotBlank()) {
        mergeJson(bean.customOutboundJson.toJsonMapKxs(), endpoint)
    }
    endpoint["type"] = TYPE_NETBIRD
    endpoint["tag"] = bean.name
    return endpoint.toJsonElementKxs().toJsonStringKxs()
}
