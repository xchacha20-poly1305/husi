@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.jsoneditor

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class ConfigSchemaCompletion(
    val label: String,
    val description: String?,
    val replacement: String,
    val replaceStart: Int,
    val replaceEnd: Int = replaceStart,
    val cursorOffset: Int = replacement.length,
)

private data class SchemaFrame(
    val schema: JsonObject,
    val isArray: Boolean,
    val start: Int = 0,
    val startTokenIndex: Int = -1,
    var pendingKey: String? = null,
)

private data class JsonCursor(
    val schema: JsonObject,
    val inKey: Boolean,
    val isInString: Boolean,
    val prefix: String,
    val replaceStart: Int,
    val replaceEnd: Int,
    val enclosingStarts: List<Int> = emptyList(),
    val stringEnd: Int = replaceEnd,
    val isEmptyValue: Boolean = false,
    val parentSchema: JsonObject? = null,
    val parentStartTokenIndex: Int = -1,
    val propertyKey: String? = null,
)

private data class ObjectMembers(
    val existingKeys: Set<String>,
    val siblingTag: String?,
)

class ConfigSchemaCompleter(
    private val root: JsonObject,
    private val jsonEngine: ConfigJsonEngine = ConfigJsonEngine(),
) {

    private val variantsByReference = mutableMapOf<String, List<JsonObject>>()

    fun complete(text: String, cursor: Int, includeTagReferences: Boolean = false): List<ConfigSchemaCompletion> {
        val document = jsonEngine.document(text)
        val context = scan(document, cursor)
        val references = if (includeTagReferences && !context.inKey && (context.isInString || context.isEmptyValue)) {
            referenceCompletions(document, context)
        } else {
            emptyList()
        }
        if (references.isNotEmpty()) {
            return (references + valueCompletions(context)).distinctBy { it.replacement }
        }
        if (!context.isInString && context.prefix.isEmpty()) {
            return emptyList()
        }
        return if (context.inKey) {
            keyCompletions(document, context, includeTagReferences)
        } else {
            valueCompletions(context)
        }
    }

    private fun referenceCompletions(
        document: ConfigJsonDocument,
        context: JsonCursor,
    ): List<ConfigSchemaCompletion> {
        val kinds = referenceKindsOf(context.schema)
        if (REFERENCE_KIND_OUTBOUND in kinds || REFERENCE_KIND_DNS_SERVER in kinds) {
            val prefix = decodePrefix(context.prefix)
            val ownTags = context.enclosingStarts.mapNotNullTo(mutableSetOf(), document.tags::get)
            return document.tags.values.asSequence()
                .filter { it.referenceKind in kinds && it !in ownTags }
                .filter { it.value.startsWith(prefix, ignoreCase = true) }
                .distinctBy { it.value }
                .map { tag ->
                    ConfigSchemaCompletion(
                        label = tag.value,
                        description = tag.referenceKind,
                        replacement = JsonPrimitive(tag.value).toString(),
                        replaceStart = context.replaceStart,
                        replaceEnd = context.stringEnd,
                    )
                }
                .toList()
        }
        return peerReferenceCompletions(document, context)
    }

    private fun peerReferenceCompletions(
        document: ConfigJsonDocument,
        context: JsonCursor,
    ): List<ConfigSchemaCompletion> {
        val parentSchema = context.parentSchema ?: return emptyList()
        if (context.propertyKey != KEY_PEER || !isOutboundReferenceObject(parentSchema)) {
            return emptyList()
        }
        val members = scanObjectMembers(document, context.parentStartTokenIndex)
        val siblingTag = members.siblingTag ?: return emptyList()
        val outboundInfo = document.outboundsByTag[siblingTag] ?: return emptyList()
        if (outboundInfo.type != OUTBOUND_TYPE_WIREGUARD || outboundInfo.peerTags.isEmpty()) {
            return emptyList()
        }
        val prefix = decodePrefix(context.prefix)
        return outboundInfo.peerTags.asSequence()
            .filter { it.startsWith(prefix, ignoreCase = true) }
            .map { peerTag ->
                ConfigSchemaCompletion(
                    label = peerTag,
                    description = REFERENCE_KIND_WIREGUARD_PEER,
                    replacement = JsonPrimitive(peerTag).toString(),
                    replaceStart = context.replaceStart,
                    replaceEnd = context.stringEnd,
                )
            }
            .toList()
    }

    private fun keyCompletions(
        document: ConfigJsonDocument,
        context: JsonCursor,
        includeTagReferences: Boolean,
    ): List<ConfigSchemaCompletion> {
        val isOutboundReference = isOutboundReferenceObject(context.schema)
        val objectMembers = ifOrNull(isOutboundReference) {
            scanObjectMembers(
                document = document,
                startTokenIndex = context.parentStartTokenIndex,
                editingKeyStart = context.replaceStart,
            )
        }
        val completions = propertiesOf(context.schema).mapNotNullTo(mutableListOf()) { [name, schema] ->
            if (objectMembers != null && name in objectMembers.existingKeys) return@mapNotNullTo null
            if (!name.startsWith(context.prefix, ignoreCase = true)) return@mapNotNullTo null
            val value = scaffold(schema)
            val replacement = "\"$name\": $value"
            ConfigSchemaCompletion(
                label = name,
                description = descriptionOf(schema),
                replacement = replacement,
                replaceStart = context.replaceStart,
                replaceEnd = context.replaceEnd,
                cursorOffset = cursorOffsetForScaffold(replacement, value),
            )
        }
        if (includeTagReferences && objectMembers != null) {
            val parameterKey = outboundReferenceParameterKey(document, objectMembers.siblingTag)
            if (parameterKey != null
                && parameterKey !in objectMembers.existingKeys
                && parameterKey.startsWith(context.prefix, ignoreCase = true)
            ) {
                val value = "\"\""
                val replacement = "\"$parameterKey\": $value"
                completions += ConfigSchemaCompletion(
                    label = parameterKey,
                    description = null,
                    replacement = replacement,
                    replaceStart = context.replaceStart,
                    replaceEnd = context.replaceEnd,
                    cursorOffset = cursorOffsetForScaffold(replacement, value),
                )
            }
        }
        return completions
    }

    private fun outboundReferenceParameterKey(
        document: ConfigJsonDocument,
        siblingTag: String?,
    ): String? = when (siblingTag?.let(document.outboundsByTag::get)?.type) {
        OUTBOUND_TYPE_WIREGUARD -> KEY_PEER
        OUTBOUND_TYPE_TAILSCALE -> KEY_EXIT_NODE
        else -> null
    }

    private fun valueCompletions(context: JsonCursor): List<ConfigSchemaCompletion> {
        val values = mutableListOf<ConfigSchemaCompletion>()
        val choices = variants(context.schema).flatMap { schema ->
            val enum = schema["enum"] as? JsonArray
            enum ?: listOfNotNull(schema["const"])
        }.distinct()
        if (choices.isNotEmpty()) {
            for (value in choices) {
                val primitive = value as? JsonPrimitive ?: continue
                val content = primitive.content
                if (!content.startsWith(context.prefix, ignoreCase = true)) continue
                val replacement = if (primitive.isString) "\"$content\"" else content
                values += ConfigSchemaCompletion(
                    label = content,
                    description = descriptionOf(context.schema),
                    replacement = replacement,
                    replaceStart = context.replaceStart,
                    replaceEnd = context.replaceEnd,
                )
            }
            return values
        }

        if (context.isInString) {
            return values
        }

        for (type in typesOf(context.schema)) {
            when (type) {
                "object" -> values += formCompletion(context, "{}", "object", 1)
                "array" -> values += formCompletion(context, "[]", "array", 1)
                "string" -> values += formCompletion(context, "\"\"", "string", 1)
                "boolean" -> {
                    values += ConfigSchemaCompletion("true", null, "true", context.replaceStart)
                    values += ConfigSchemaCompletion("false", null, "false", context.replaceStart)
                }
            }
        }
        return values
    }

    private fun formCompletion(
        context: JsonCursor,
        replacement: String,
        label: String,
        cursorOffset: Int,
    ) = ConfigSchemaCompletion(
        label = replacement,
        description = label,
        replacement = replacement,
        replaceStart = context.replaceStart,
        replaceEnd = context.replaceEnd,
        cursorOffset = cursorOffset,
    )

    private fun scaffold(schema: JsonObject): String = when (typeOf(schema)) {
        "object" -> "{}"
        "array" -> "[]"
        "string" -> "\"\""
        "boolean" -> "false"
        else -> ""
    }

    private fun cursorOffsetForScaffold(replacement: String, scaffold: String): Int = when (scaffold) {
        "{}", "[]" -> replacement.length - 1
        "\"\"" -> replacement.length - 1
        else -> replacement.length
    }

    private fun descriptionOf(schema: JsonObject): String? = variants(schema).firstNotNullOfOrNull {
        it["description"]?.jsonPrimitiveContent()
    }

    private fun scan(document: ConfigJsonDocument, cursor: Int): JsonCursor {
        val text = document.text
        val frames = mutableListOf(SchemaFrame(root, isArray = false))
        var lastString: String? = null
        var lastStringWasKey = false
        val safeCursor = cursor.coerceIn(0, text.length)
        var nextToken: ConfigJsonToken? = null

        for (tokenIndex in document.tokens.indices) {
            val token = document.tokens[tokenIndex]
            if (token.start >= safeCursor) {
                nextToken = token
                break
            }
            if (token.type.isStringLiteral) {
                val frame = frames.last()
                val stringIsKey = !frame.isArray &&
                    previousMeaningful(text, token.start - 1) in setOf('{', ',')
                val isClosed = token.isTerminated
                val isInside = if (isClosed) safeCursor < token.end else safeCursor <= token.end
                if (isInside) {
                    val contentStart = token.start + 1
                    val contentEnd = safeCursor.coerceAtLeast(contentStart).coerceAtMost(
                        if (isClosed) token.end - 1 else token.end,
                    )
                    val prefix = text.substring(contentStart, contentEnd)
                    val schema = if (stringIsKey) frame.schema else valueSchema(frame)
                    val replaceEnd = if (safeCursor < text.length && text[safeCursor] == '"') {
                        safeCursor + 1
                    } else {
                        safeCursor
                    }
                    return JsonCursor(
                        schema = schema,
                        inKey = stringIsKey,
                        isInString = true,
                        prefix = prefix,
                        replaceStart = token.start,
                        replaceEnd = replaceEnd,
                        enclosingStarts = frames.map { it.start },
                        stringEnd = token.end,
                        parentSchema = ifOrNull(!frame.isArray) { frame.schema },
                        parentStartTokenIndex = if (frame.isArray) -1 else frame.startTokenIndex,
                        propertyKey = ifOrNull(!stringIsKey && !frame.isArray) { frame.pendingKey },
                    )
                }
                val contentEnd = token.end - if (isClosed) 1 else 0
                val content = text.substring(token.start + 1, contentEnd)
                lastString = if (stringIsKey && '\\' in content) {
                    document.stringValue(token)
                } else {
                    content
                }
                lastStringWasKey = stringIsKey
                continue
            }
            if (token.type != ConfigJsonTokenType.PUNCTUATION) continue
            when (text[token.start]) {
                ':' -> if (lastStringWasKey) {
                    frames.last().pendingKey = lastString
                    lastString = null
                }

                '{', '[' -> {
                    if (previousMeaningful(text, token.start - 1) == null) {
                        frames[0] = SchemaFrame(root, isArray = false, start = token.start, startTokenIndex = tokenIndex)
                        continue
                    }
                    val parent = frames.last()
                    val childSchema = if (parent.isArray) {
                        itemsOf(parent.schema)
                    } else {
                        parent.pendingKey?.let { key -> propertyOf(parent.schema, key) }
                    } ?: JsonObject(emptyMap())
                    frames += SchemaFrame(
                        schema = childSchema,
                        isArray = text[token.start] == '[',
                        start = token.start,
                        startTokenIndex = tokenIndex,
                    )
                }

                '}', ']' -> if (frames.size > 1) {
                    frames.removeAt(frames.lastIndex)
                }

                ',' -> {
                    frames.last().pendingKey = null
                    lastString = null
                    lastStringWasKey = false
                }
            }
        }

        val frame = frames.last()
        val previous = previousMeaningful(text, safeCursor - 1)
        val expectsValue = previous == ':' || frame.isArray
        val startsValue = if (frame.isArray) {
            previous == '[' || previous == ','
        } else {
            previous == ':'
        }
        val endsEmptyValue = nextToken == null
            || (nextToken.type == ConfigJsonTokenType.PUNCTUATION && text[nextToken.start] in emptyValueTerminators)
        return JsonCursor(
            schema = if (expectsValue) valueSchema(frame) else frame.schema,
            inKey = !expectsValue,
            isInString = false,
            prefix = "",
            replaceStart = safeCursor,
            replaceEnd = safeCursor,
            enclosingStarts = frames.map { it.start },
            isEmptyValue = startsValue && endsEmptyValue,
            parentSchema = ifOrNull(!frame.isArray) { frame.schema },
            parentStartTokenIndex = if (frame.isArray) -1 else frame.startTokenIndex,
            propertyKey = ifOrNull(expectsValue && !frame.isArray) { frame.pendingKey },
        )
    }

    private fun scanObjectMembers(
        document: ConfigJsonDocument,
        startTokenIndex: Int,
        editingKeyStart: Int = -1,
    ): ObjectMembers {
        if (startTokenIndex < 0) {
            return ObjectMembers(emptySet(), null)
        }
        val tokens = document.tokens
        val text = document.text
        val existingKeys = mutableSetOf<String>()
        var siblingTag: String? = null
        var depth = 0
        var index = startTokenIndex + 1
        while (index < tokens.size) {
            val token = tokens[index]
            if (token.type == ConfigJsonTokenType.PUNCTUATION) {
                when (text[token.start]) {
                    '{', '[' -> depth++
                    '}', ']' -> {
                        if (depth == 0) break
                        depth--
                    }
                }
            } else if (depth == 0 && token.type == ConfigJsonTokenType.OBJECT_KEY) {
                val key = document.stringValue(token)
                if (key != null) {
                    if (token.start != editingKeyStart) {
                        existingKeys += key
                    }
                    if (key == KEY_TAG) {
                        val colon = tokens.getOrNull(index + 1)
                        val valueToken = tokens.getOrNull(index + 2)
                        if (colon?.type == ConfigJsonTokenType.PUNCTUATION
                            && text[colon.start] == ':'
                            && valueToken != null
                        ) {
                            siblingTag = document.stringValue(valueToken)?.takeIf { it.isNotEmpty() }
                        }
                    }
                }
            }
            index++
        }
        return ObjectMembers(existingKeys = existingKeys, siblingTag = siblingTag)
    }

    private fun valueSchema(frame: SchemaFrame): JsonObject = if (frame.isArray) {
        itemsOf(frame.schema) ?: JsonObject(emptyMap())
    } else {
        val key = frame.pendingKey
        val property = key?.let { propertyOf(frame.schema, it) }
        when {
            property != null -> property
            key in outboundReferenceParameterKeys && isOutboundReferenceObject(frame.schema) -> stringTypeSchema
            else -> JsonObject(emptyMap())
        }
    }

    private fun referenceKindsOf(schema: JsonObject): Set<String> = variants(schema)
        .mapNotNullTo(mutableSetOf()) { it[KEY_TAG_REFERENCE]?.jsonPrimitiveContent() }

    private fun isOutboundReferenceObject(schema: JsonObject): Boolean {
        val tagSchema = propertyOf(schema, KEY_TAG) ?: return false
        return REFERENCE_KIND_OUTBOUND in referenceKindsOf(tagSchema)
    }

    private fun decodePrefix(prefix: String): String = if ('\\' in prefix) {
        decodeJsonString("\"$prefix\"") ?: prefix
    } else {
        prefix
    }

    private fun propertiesOf(schema: JsonObject): Map<String, JsonObject> = variants(schema)
        .flatMap { variant ->
            (variant["properties"] as? JsonObject).orEmpty().mapNotNull { [name, value] ->
                (value as? JsonObject)?.let { name to it }
            }
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { [_, schemas] -> combine(schemas) }

    /** Looks up one property without building the whole [propertiesOf] map, which the scan would discard. */
    private fun propertyOf(schema: JsonObject, name: String): JsonObject? {
        val schemas = variants(schema).mapNotNull { variant ->
            (variant["properties"] as? JsonObject)?.get(name) as? JsonObject
        }
        return schemas.takeIf { it.isNotEmpty() }?.let(::combine)
    }

    private fun itemsOf(schema: JsonObject): JsonObject? {
        val schemas = variants(schema).mapNotNull { it["items"] as? JsonObject }
        return schemas.takeIf { it.isNotEmpty() }?.let(::combine)
    }

    private fun typeOf(schema: JsonObject): String? = typesOf(schema).firstOrNull()

    private fun typesOf(schema: JsonObject): List<String> = variants(schema)
        .mapNotNull { it["type"]?.jsonPrimitiveContent() }
        .distinct()

    private fun variants(
        schema: JsonObject,
        resolving: Set<String> = emptySet(),
    ): List<JsonObject> {
        val reference = schema[$$"$ref"]?.jsonPrimitiveContent()
        if (reference != null && reference !in resolving) {
            if (resolving.isEmpty()) {
                variantsByReference[reference]?.let { return it }
            }
            val resolved = resolveReference(reference)
            if (resolved != null) {
                val expanded = variants(resolved, resolving + reference)
                if (resolving.isEmpty()) variantsByReference[reference] = expanded
                return expanded
            }
        }

        val base = JsonObject(schema.filterKeys { it !in schemaCompositionKeys })
        val allOf = schema["allOf"] as? JsonArray
        var resolved = listOf(base)
        if (allOf != null) {
            for (element in allOf) {
                val part = (element as? JsonObject)?.let { variants(it, resolving) }.orEmpty()
                if (part.isNotEmpty()) {
                    resolved = resolved.flatMap { left -> part.map { right -> merge(left, right) } }
                }
            }
        }

        val alternatives = (schema["oneOf"] as? JsonArray) ?: (schema["anyOf"] as? JsonArray)
        if (alternatives == null) return resolved
        return alternatives.flatMap { element ->
            (element as? JsonObject)?.let { variants(it, resolving) }.orEmpty()
        }.flatMap { alternative -> resolved.map { merge(it, alternative) } }
    }

    private fun resolveReference(reference: String): JsonObject? {
        if (!reference.startsWith("#/")) return null
        var current: JsonElement = root
        for (rawPart in reference.removePrefix("#/").split('/')) {
            val part = rawPart.replace("~1", "/").replace("~0", "~")
            current = (current as? JsonObject)?.get(part) ?: return null
        }
        return current as? JsonObject
    }

    private fun combine(schemas: List<JsonObject>): JsonObject = when (schemas.size) {
        1 -> schemas.single()
        else -> JsonObject(mapOf("anyOf" to JsonArray(schemas)))
    }

    private fun merge(left: JsonObject, right: JsonObject): JsonObject {
        val result = left.toMutableMap()
        for ((key, value) in right) {
            val previous = result[key]
            result[key] =
                if (key == "properties" && previous is JsonObject && value is JsonObject) {
                    JsonObject(previous + value)
                } else {
                    value
                }
        }
        return JsonObject(result)
    }

    private fun previousMeaningful(text: String, start: Int): Char? {
        for (i in start downTo 0) {
            if (!text[i].isWhitespace()) return text[i]
        }
        return null
    }

    private fun JsonElement.jsonPrimitiveContent(): String? = (this as? JsonPrimitive)?.content
}

private const val KEY_PEER = "peer"
private const val KEY_EXIT_NODE = "exit_node"
private const val KEY_TAG_REFERENCE = "x-tag-reference"

private val outboundReferenceParameterKeys = setOf(KEY_PEER, KEY_EXIT_NODE)
private val stringTypeSchema = JsonObject(mapOf("type" to JsonPrimitive("string")))
private val schemaCompositionKeys = setOf("allOf", "anyOf", "oneOf")
private val emptyValueTerminators = setOf(',', '}', ']')

