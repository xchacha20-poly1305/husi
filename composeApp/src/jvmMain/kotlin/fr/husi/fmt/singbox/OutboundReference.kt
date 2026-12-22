@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.fmt.singbox

import fr.husi.database.ProxyEntity
import fr.husi.database.RuleEntity
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.toJsonMapKxs
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable as KxsSerializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private val compactJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/**
 * Typed parameters attached to a sing-box parameterized outbound reference
 * (e.g. `{"tag": "wg", "peer": "jp"}` or `{"tag": "ts", "exit_node": "us"}`).
 */
@KxsSerializable(with = OutboundRefParametersSerializer::class)
class OutboundRefParameters(
    peer: String = "",
    exitNode: String = "",
) {
    val peer: String = peer.trim()
    val exitNode: String = exitNode.trim()

    fun isEmpty(): Boolean = peer.isEmpty() && exitNode.isEmpty()

    fun copy(
        peer: String = this.peer,
        exitNode: String = this.exitNode,
    ): OutboundRefParameters = OutboundRefParameters(
        peer = peer,
        exitNode = exitNode,
    )

    /**
     * Keeps only the parameter supported by [entity]'s protocol type, discarding stale or
     * inapplicable parameters.
     */
    fun effectiveFor(entity: ProxyEntity): OutboundRefParameters = when (entity.type) {
        ProxyEntity.TYPE_WG -> if (peer.isNotEmpty()) {
            OutboundRefParameters(peer = peer)
        } else {
            EMPTY
        }

        ProxyEntity.TYPE_TAILSCALE -> if (exitNode.isNotEmpty()) {
            OutboundRefParameters(exitNode = exitNode)
        } else {
            EMPTY
        }

        else -> EMPTY
    }

    // Editors keep a stale tag visible so it can be repaired. A runnable config must reject it.
    internal fun checkedFor(entity: ProxyEntity, source: String): OutboundRefParameters {
        val effective = effectiveFor(entity)
        if (effective.peer.isNotEmpty()) {
            check(entity.wgBean?.peers.orEmpty().any { it.tag.trim() == effective.peer }) {
                "$source references missing WireGuard peer '${effective.peer}' in '${entity.displayName()}'"
            }
        }
        return effective
    }

    /**
     * Returns the canonical parameter key for deduplicating members in an outbound group.
     *
     * In sing-box, selecting WireGuard peer index `0` resolves to the base endpoint tag
     * (`w.Tag()`), so `(wg, peer == peer0.tag)` collides with plain `(wg, EMPTY)`.
     */
    fun canonicalForDedup(entity: ProxyEntity): OutboundRefParameters {
        val effective = effectiveFor(entity)
        if (entity.type == ProxyEntity.TYPE_WG && effective.peer.isNotEmpty()) {
            val firstPeerTag = entity.wgBean?.peers?.firstOrNull()?.tag?.trim()
            if (!firstPeerTag.isNullOrEmpty() && effective.peer == firstPeerTag) {
                return EMPTY
            }
        }
        return effective
    }

    /**
     * Computes the runtime outbound tag sing-box registers for [baseTag] with these parameters.
     */
    fun derivedTag(baseTag: String, entity: ProxyEntity? = null): String {
        val effective = if (entity != null) {
            effectiveFor(entity)
        } else {
            this
        }
        if (effective.isEmpty()) return baseTag
        if (effective.peer.isNotEmpty()) {
            val firstPeerTag = entity?.wgBean?.peers?.firstOrNull()?.tag?.trim()
            if (!firstPeerTag.isNullOrEmpty() && effective.peer == firstPeerTag) {
                return baseTag
            }
            return "$baseTag[$KEY_PEER=${effective.peer}]"
        }
        if (effective.exitNode.isNotEmpty()) {
            return "$baseTag[$KEY_EXIT_NODE=${effective.exitNode}]"
        }
        return baseTag
    }

    fun toJsonObject(): JsonObject? {
        if (isEmpty()) return null
        val entries = LinkedHashMap<String, JsonElement>(2)
        if (exitNode.isNotEmpty()) {
            entries[KEY_EXIT_NODE] = JsonPrimitive(exitNode)
        }
        if (peer.isNotEmpty()) {
            entries[KEY_PEER] = JsonPrimitive(peer)
        }
        return JsonObject(entries)
    }

    /**
     * Canonical compact JSON representation, or `""` when empty.
     */
    fun toJsonString(): String {
        val obj = toJsonObject() ?: return ""
        return compactJson.encodeToString(JsonObject.serializer(), obj)
    }

    fun serialize(output: BinaryOutput) {
        output.writeInt(BINARY_VERSION)
        output.writeString(peer)
        output.writeString(exitNode)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OutboundRefParameters) return false
        return peer == other.peer && exitNode == other.exitNode
    }

    override fun hashCode(): Int {
        var result = peer.hashCode()
        result = 31 * result + exitNode.hashCode()
        return result
    }

    override fun toString(): String = "OutboundRefParameters(peer=$peer, exitNode=$exitNode)"

    companion object {
        const val KEY_PEER = "peer"
        const val KEY_EXIT_NODE = "exit_node"
        private const val BINARY_VERSION = 0

        val EMPTY = OutboundRefParameters()

        fun fromJsonObject(json: JsonObject?): OutboundRefParameters {
            if (json.isNullOrEmpty()) return EMPTY
            val peer = (json[KEY_PEER] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull.orEmpty()
            val exitNode = (json[KEY_EXIT_NODE] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull.orEmpty()
            return OutboundRefParameters(peer = peer, exitNode = exitNode)
        }

        fun parse(raw: String): OutboundRefParameters {
            val trimmed = raw.blankAsNull() ?: return EMPTY
            val element = try {
                compactJson.parseToJsonElement(trimmed)
            } catch (_: IllegalArgumentException) {
                return EMPTY
            }
            return fromJsonObject(element as? JsonObject)
        }

        fun deserialize(input: BinaryInput): OutboundRefParameters {
            val _ = input.readInt()
            val peer = input.readString()
            val exitNode = input.readString()
            return OutboundRefParameters(peer = peer, exitNode = exitNode)
        }
    }
}

internal fun RuleEntity.referenceParameters(): OutboundRefParameters = when {
    dnsOnly || outbound <= 0 -> OutboundRefParameters.EMPTY

    action == "" || action == SingBoxConstants.ACTION_ROUTE || action == SingBoxConstants.ACTION_BYPASS -> {
        OutboundRefParameters.parse(outboundParameters)
    }

    else -> OutboundRefParameters.EMPTY
}

object OutboundRefParametersSerializer : KSerializer<OutboundRefParameters> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("OutboundRefParameters")

    override fun serialize(encoder: Encoder, value: OutboundRefParameters) {
        val jsonEncoder = encoder as? JsonEncoder
        if (jsonEncoder != null) {
            jsonEncoder.encodeJsonElement(value.toJsonObject() ?: JsonObject(emptyMap()))
        } else {
            encoder.encodeString(value.toJsonString())
        }
    }

    override fun deserialize(decoder: Decoder): OutboundRefParameters {
        val jsonDecoder = decoder as? JsonDecoder
            ?: return OutboundRefParameters.parse(decoder.decodeString())
        val element = jsonDecoder.decodeJsonElement()
        val obj = element as? JsonObject
            ?: throw SerializationException("Expected JSON object for OutboundRefParameters")
        return OutboundRefParameters.fromJsonObject(obj)
    }
}

/**
 * Represents sing-box's polymorphic `option.OutboundReference`:
 * - plain JSON string `"proxy"` when [parameters] is null/empty;
 * - JSON object `{"tag": "wg", "peer": "jp"}` when [parameters] is non-empty.
 */
@KxsSerializable(with = OutboundReferenceSerializer::class)
data class OutboundReference(
    val tag: String,
    val parameters: JsonObject? = null,
) {
    private val effectiveParameters: JsonObject?
        get() {
            val raw = parameters ?: return null
            if (raw.isEmpty()) return null
            val filtered = raw.filterKeys { it != KEY_TAG }
            return ifOrNull(filtered.isNotEmpty()) { JsonObject(filtered) }
        }

    val isParameterized: Boolean
        get() = effectiveParameters != null

    fun toJsonElement(): JsonElement {
        val params = effectiveParameters ?: return JsonPrimitive(tag)
        val ordered = LinkedHashMap<String, JsonElement>(params.size + 1)
        ordered[KEY_TAG] = JsonPrimitive(tag)
        for (key in params.keys.sorted()) {
            ordered[key] = params.getValue(key)
        }
        return JsonObject(ordered)
    }

    /**
     * Converts to the untyped map representation used inside [fr.husi.ktx.JSONMap]:
     * a plain [String] when unparameterized, or a `JSONMap` when parameterized.
     */
    fun toAnyKxs(): Any {
        if (!isParameterized) return tag
        return toJsonElement().toJsonMapKxs()
    }

    companion object {
        const val KEY_TAG = "tag"

        fun of(
            tag: String,
            parameters: OutboundRefParameters = OutboundRefParameters.EMPTY,
        ): OutboundReference = OutboundReference(
            tag = tag,
            parameters = parameters.toJsonObject(),
        )
    }
}

object OutboundReferenceSerializer : KSerializer<OutboundReference> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("OutboundReference")

    override fun serialize(encoder: Encoder, value: OutboundReference) {
        val jsonEncoder = encoder as? JsonEncoder
        if (jsonEncoder != null) {
            jsonEncoder.encodeJsonElement(value.toJsonElement())
        } else {
            encoder.encodeString(value.tag)
        }
    }

    override fun deserialize(decoder: Decoder): OutboundReference {
        val jsonDecoder = decoder as? JsonDecoder
            ?: return OutboundReference(tag = decoder.decodeString())
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonPrimitive -> {
                if (!element.isString) {
                    throw SerializationException("Expected string or object for OutboundReference")
                }
                OutboundReference(tag = element.content)
            }

            is JsonObject -> {
                val rawTag = element[OutboundReference.KEY_TAG] as? JsonPrimitive
                val tag = rawTag?.takeIf { it.isString }?.content
                if (tag.isNullOrEmpty()) {
                    throw SerializationException("missing outbound reference tag")
                }
                val extraKeys = element.keys.filter { it != OutboundReference.KEY_TAG }.sorted()
                val params = ifOrNull(extraKeys.isNotEmpty()) {
                    val ordered = LinkedHashMap<String, JsonElement>(extraKeys.size)
                    for (key in extraKeys) {
                        ordered[key] = element.getValue(key)
                    }
                    JsonObject(ordered)
                }
                OutboundReference(tag = tag, parameters = params)
            }

            else -> throw SerializationException("Expected string or object for OutboundReference")
        }
    }
}
