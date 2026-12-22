package fr.husi.fmt.singbox

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

internal abstract class ScalarSerializer<T>(name: String) : KSerializer<T> {
    override val descriptor = PrimitiveSerialDescriptor(name, PrimitiveKind.STRING)
    abstract fun decode(value: JsonPrimitive): T
    abstract fun encode(value: T): JsonPrimitive

    override fun deserialize(decoder: Decoder): T {
        val value = (decoder as JsonDecoder).decodeJsonElement() as? JsonPrimitive
            ?: throw SerializationException("Expected a scalar for $descriptor")
        return decode(value)
    }

    override fun serialize(encoder: Encoder, value: T) {
        (encoder as JsonEncoder).encodeJsonElement(encode(value))
    }
}

@Serializable(with = DNSRuleMatchResponseSerializer::class)
data class DNSRuleMatchResponse(val enabled: Boolean, val tag: String? = null) {
    constructor(tag: String) : this(true, tag)

    init {
        if (tag != null && (!enabled || tag.isEmpty())) {
            throw SerializationException("Invalid match_response tag")
        }
    }
}

internal object DNSRuleMatchResponseSerializer : ScalarSerializer<DNSRuleMatchResponse>("DNSRuleMatchResponse") {
    override fun decode(value: JsonPrimitive) = if (value.isString) {
        DNSRuleMatchResponse(value.content)
    } else {
        DNSRuleMatchResponse(value.requireBoolean())
    }

    override fun encode(value: DNSRuleMatchResponse) = value.tag?.let(::JsonPrimitive) ?: JsonPrimitive(value.enabled)
}

private fun Map<Int, String>.codeOf(name: String): Int =
    entries.firstOrNull { it.value == name }?.key ?: throw SerializationException("Unknown DNS name: $name")

@Serializable(with = DNSQueryTypeSerializer::class)
data class DNSQueryType(val code: Int) {
    constructor(name: String) : this(SingBoxOptions.dnsQueryTypes.codeOf(name))

    init {
        if (code !in 0..65535) {
            throw SerializationException("Invalid DNS query type: $code")
        }
    }
}

@Serializable(with = DNSRCodeSerializer::class)
data class DNSRCode(val code: Int) {
    constructor(name: String) : this(SingBoxOptions.dnsRCodes.codeOf(if (name == "NOTIMPL") "NOTIMP" else name))
}

internal object DNSQueryTypeSerializer : ScalarSerializer<DNSQueryType>("DNSQueryType") {
    override fun decode(value: JsonPrimitive) = if (value.isString) {
        DNSQueryType(value.content)
    } else {
        DNSQueryType(value.intOrNull ?: throw SerializationException("Invalid query type: $value"))
    }

    override fun encode(value: DNSQueryType) =
        SingBoxOptions.dnsQueryTypes[value.code]?.let(::JsonPrimitive) ?: JsonPrimitive(value.code)
}

internal object DNSRCodeSerializer : ScalarSerializer<DNSRCode>("DNSRCode") {
    override fun decode(value: JsonPrimitive) = if (value.isString) {
        DNSRCode(value.content)
    } else {
        DNSRCode(value.intOrNull ?: throw SerializationException("Invalid DNS rcode: $value"))
    }

    override fun encode(value: DNSRCode) =
        SingBoxOptions.dnsRCodes[value.code]?.let(::JsonPrimitive) ?: JsonPrimitive(value.code)
}

@Serializable(with = TLSFragmentSerializer::class)
data class TLSFragment(val method: String) {
    init {
        when (method) {
            "", SingBoxConstants.TLS_FRAGMENT_SEGMENT, SingBoxConstants.TLS_FRAGMENT_DISORDER,
            SingBoxConstants.TLS_FRAGMENT_RECORD -> Unit
            else -> throw SerializationException("Unknown TLS fragment method: $method")
        }
    }
}

internal object TLSFragmentSerializer : ScalarSerializer<TLSFragment>("TLSFragment") {
    override fun decode(value: JsonPrimitive) = TLSFragment(
        when {
            value.isString -> value.content
            value.requireBoolean() -> SingBoxConstants.TLS_FRAGMENT_SEGMENT
            else -> ""
        },
    )

    override fun encode(value: TLSFragment) = JsonPrimitive(value.method)
}

@Serializable(with = FwMarkSerializer::class)
data class FwMark(val value: UInt)

internal object FwMarkSerializer : ScalarSerializer<FwMark>("FwMark") {
    override fun decode(value: JsonPrimitive): FwMark {
        val text = value.content
        val number = when {
            !value.isString -> text.toUIntOrNull()
            text.startsWith("0x", true) -> text.drop(2).toUIntOrNull(16)
            text.startsWith("0b", true) -> text.drop(2).toUIntOrNull(2)
            text.startsWith("0o", true) -> text.drop(2).toUIntOrNull(8)
            text.startsWith('0') -> text.toUIntOrNull(8)
            else -> text.toUIntOrNull()
        }
        return FwMark(number ?: throw SerializationException("Invalid firewall mark: $value"))
    }

    override fun encode(value: FwMark) = JsonPrimitive("0x" + value.value.toString(16))
}
