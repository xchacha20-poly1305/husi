@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.jsoneditor

internal const val REFERENCE_KIND_OUTBOUND = "outbound"
internal const val REFERENCE_KIND_DNS_SERVER = "dns_server"
internal const val REFERENCE_KIND_WIREGUARD_PEER = "peer"

internal const val OUTBOUND_TYPE_WIREGUARD = "wireguard"
internal const val OUTBOUND_TYPE_TAILSCALE = "tailscale"

internal const val KEY_TAG = "tag"
internal const val KEY_TYPE = "type"

private const val KEY_DNS = "dns"
private const val KEY_SERVERS = "servers"
private const val KEY_PEERS = "peers"

internal data class ConfigTag(
    val referenceKind: String,
    val value: String,
)

internal data class ConfigOutboundInfo(
    val type: String? = null,
    val peerTags: List<String> = emptyList(),
)

internal data class ConfigTagIndex(
    val tags: Map<Int, ConfigTag>,
    val outboundsByTag: Map<String, ConfigOutboundInfo>,
)

private enum class ConfigTagScope(val referenceKind: String? = null) {
    ROOT,
    DNS,
    OUTBOUND_ARRAY,
    DNS_SERVER_ARRAY,
    OUTBOUND(REFERENCE_KIND_OUTBOUND),
    WIREGUARD_PEERS_ARRAY,
    WIREGUARD_PEER,
    DNS_SERVER(REFERENCE_KIND_DNS_SERVER),
    OTHER,
}

private data class ConfigTagFrame(
    val scope: ConfigTagScope,
    val start: Int,
    val closing: Char,
    val ownerStart: Int = start,
)

private class OutboundEntry {
    var tag: String? = null
    var type: String? = null
    val peerTagsByStart = linkedMapOf<Int, String>()
}

private val outboundContainers = setOf("outbounds", "endpoints")

internal fun indexConfigTags(document: ConfigJsonDocument): ConfigTagIndex {
    val tokens = document.tokens
    val text = document.text
    val frames = mutableListOf<ConfigTagFrame>()
    val tags = linkedMapOf<Int, ConfigTag>()
    val outboundEntries = linkedMapOf<Int, OutboundEntry>()
    for (index in tokens.indices) {
        val token = tokens[index]
        val parent = frames.lastOrNull()
        val previous = tokens.getOrNull(index - 1)
        val key = ifOrNull(previous?.type == ConfigJsonTokenType.PUNCTUATION && text[previous.start] == ':') {
            tokens.getOrNull(index - 2)
                ?.takeIf { it.type == ConfigJsonTokenType.OBJECT_KEY }
                ?.let(document::stringValue)
        }
        if (token.type == ConfigJsonTokenType.PUNCTUATION) {
            when (val punctuation = text[token.start]) {
                '{', '[' -> {
                    val scope = if (index == 0 && punctuation == '{') {
                        ConfigTagScope.ROOT
                    } else if (parent?.scope == ConfigTagScope.ROOT && key == KEY_DNS && punctuation == '{') {
                        ConfigTagScope.DNS
                    } else if (parent?.scope == ConfigTagScope.ROOT && key in outboundContainers && punctuation == '[') {
                        ConfigTagScope.OUTBOUND_ARRAY
                    } else if (parent?.scope == ConfigTagScope.DNS && key == KEY_SERVERS && punctuation == '[') {
                        ConfigTagScope.DNS_SERVER_ARRAY
                    } else if (parent?.scope == ConfigTagScope.OUTBOUND_ARRAY && punctuation == '{') {
                        ConfigTagScope.OUTBOUND
                    } else if (parent?.scope == ConfigTagScope.OUTBOUND && key == KEY_PEERS && punctuation == '[') {
                        ConfigTagScope.WIREGUARD_PEERS_ARRAY
                    } else if (parent?.scope == ConfigTagScope.WIREGUARD_PEERS_ARRAY && punctuation == '{') {
                        ConfigTagScope.WIREGUARD_PEER
                    } else if (parent?.scope == ConfigTagScope.DNS_SERVER_ARRAY && punctuation == '{') {
                        ConfigTagScope.DNS_SERVER
                    } else {
                        ConfigTagScope.OTHER
                    }
                    val ownerStart = when (scope) {
                        ConfigTagScope.WIREGUARD_PEERS_ARRAY -> parent!!.start
                        ConfigTagScope.WIREGUARD_PEER -> parent!!.ownerStart
                        else -> token.start
                    }
                    if (scope == ConfigTagScope.OUTBOUND) {
                        if (token.start !in outboundEntries) {
                            outboundEntries[token.start] = OutboundEntry()
                        }
                    } else if (parent?.scope == ConfigTagScope.OUTBOUND && key == KEY_PEERS) {
                        outboundEntries[parent.start]?.peerTagsByStart?.clear()
                    }
                    frames += ConfigTagFrame(
                        scope = scope,
                        start = token.start,
                        closing = if (punctuation == '{') {
                            '}'
                        } else {
                            ']'
                        },
                        ownerStart = ownerStart,
                    )
                }

                parent?.closing -> frames.removeAt(frames.lastIndex)
            }
            continue
        }
        if (parent == null) continue
        when (key) {
            KEY_TAG if parent.scope == ConfigTagScope.WIREGUARD_PEER -> {
                val entry = outboundEntries[parent.ownerStart] ?: continue
                val value = document.stringValue(token)
                if (value.isNullOrEmpty()) {
                    entry.peerTagsByStart.remove(parent.start)
                } else {
                    entry.peerTagsByStart[parent.start] = value
                }
            }
            KEY_TAG -> {
                val kind = parent.scope.referenceKind ?: continue
                val value = document.stringValue(token)
                if (value.isNullOrEmpty()) {
                    tags.remove(parent.start)
                    if (parent.scope == ConfigTagScope.OUTBOUND) {
                        outboundEntries[parent.start]?.tag = null
                    }
                } else {
                    tags[parent.start] = ConfigTag(kind, value)
                    if (parent.scope == ConfigTagScope.OUTBOUND) {
                        outboundEntries.getOrPut(parent.start, ::OutboundEntry).tag = value
                    }
                }
            }
            KEY_TYPE if parent.scope == ConfigTagScope.OUTBOUND -> {
                val value = document.stringValue(token)
                outboundEntries.getOrPut(parent.start, ::OutboundEntry).type =
                    value?.takeIf { it.isNotEmpty() }
            }
            KEY_PEERS if parent.scope == ConfigTagScope.OUTBOUND -> {
                outboundEntries[parent.start]?.peerTagsByStart?.clear()
            }
        }
    }

    val outboundsByTag = linkedMapOf<String, ConfigOutboundInfo>()
    for (entry in outboundEntries.values) {
        val tag = entry.tag ?: continue
        val peerTags = if (entry.type == OUTBOUND_TYPE_WIREGUARD) {
            entry.peerTagsByStart.values.distinct()
        } else {
            emptyList()
        }
        if (tag !in outboundsByTag) {
            outboundsByTag[tag] = ConfigOutboundInfo(type = entry.type, peerTags = peerTags)
        }
    }
    return ConfigTagIndex(tags = tags, outboundsByTag = outboundsByTag)
}
