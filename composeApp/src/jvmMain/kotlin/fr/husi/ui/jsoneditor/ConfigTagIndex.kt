@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.jsoneditor

internal data class ConfigTag(
    val referenceKind: String,
    val value: String,
)

private enum class ConfigTagScope(val referenceKind: String? = null) {
    ROOT,
    DNS,
    OUTBOUND_ARRAY,
    DNS_SERVER_ARRAY,
    OUTBOUND("outbound"),
    DNS_SERVER("dns_server"),
    OTHER,
}

private data class ConfigTagFrame(
    val scope: ConfigTagScope,
    val start: Int,
    val closing: Char,
)

private val outboundContainers = setOf("outbounds", "endpoints")

internal fun indexConfigTags(document: ConfigJsonDocument): Map<Int, ConfigTag> {
    val tokens = document.tokens
    val text = document.text
    val frames = mutableListOf<ConfigTagFrame>()
    val tags = linkedMapOf<Int, ConfigTag>()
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
                    } else if (parent?.scope == ConfigTagScope.ROOT && key == "dns" && punctuation == '{') {
                        ConfigTagScope.DNS
                    } else if (parent?.scope == ConfigTagScope.ROOT && key in outboundContainers && punctuation == '[') {
                        ConfigTagScope.OUTBOUND_ARRAY
                    } else if (parent?.scope == ConfigTagScope.DNS && key == "servers" && punctuation == '[') {
                        ConfigTagScope.DNS_SERVER_ARRAY
                    } else if (parent?.scope == ConfigTagScope.OUTBOUND_ARRAY && punctuation == '{') {
                        ConfigTagScope.OUTBOUND
                    } else if (parent?.scope == ConfigTagScope.DNS_SERVER_ARRAY && punctuation == '{') {
                        ConfigTagScope.DNS_SERVER
                    } else {
                        ConfigTagScope.OTHER
                    }
                    frames += ConfigTagFrame(scope, token.start, if (punctuation == '{') '}' else ']')
                }

                parent?.closing -> frames.removeAt(frames.lastIndex)
            }
        } else if (parent != null && key == "tag") {
            val kind = parent.scope.referenceKind ?: continue
            val value = document.stringValue(token)
            if (value.isNullOrEmpty()) {
                tags.remove(parent.start)
            } else {
                tags[parent.start] = ConfigTag(kind, value)
            }
        }
    }
    return tags
}
