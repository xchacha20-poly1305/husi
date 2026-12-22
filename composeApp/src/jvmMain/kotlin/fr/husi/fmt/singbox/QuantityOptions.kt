package fr.husi.fmt.singbox

import fr.husi.ktx.formatGoDurationNanos
import fr.husi.ktx.parseGoDurationNanos
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

@Serializable(with = UDPTimeoutCompatSerializer::class)
data class UDPTimeoutCompat(val nanoseconds: Long)

@Serializable(with = FallbackDelayCompatSerializer::class)
data class FallbackDelayCompat(val nanoseconds: Long)

internal object UDPTimeoutCompatSerializer : ScalarSerializer<UDPTimeoutCompat>("UDPTimeoutCompat") {
    override fun decode(value: JsonPrimitive) = UDPTimeoutCompat(
        if (value.isString) {
            value.durationNanos()
        } else {
            value.integer() * 1_000_000_000L
        },
    )

    override fun encode(value: UDPTimeoutCompat) = JsonPrimitive(formatGoDurationNanos(value.nanoseconds))
}

internal object FallbackDelayCompatSerializer : ScalarSerializer<FallbackDelayCompat>("FallbackDelayCompat") {
    override fun decode(value: JsonPrimitive) = FallbackDelayCompat(
        if (value.isString) {
            value.durationNanos()
        } else {
            value.integer().also {
                if (it < 0) {
                    throw SerializationException("Negative fallback delay: $value")
                }
            }
        },
    )

    override fun encode(value: FallbackDelayCompat) = JsonPrimitive(formatGoDurationNanos(value.nanoseconds))
}

private fun JsonPrimitive.integer() = longOrNull ?: throw SerializationException("Expected integer, got $this")

private fun JsonPrimitive.durationNanos() = try {
    parseGoDurationNanos(content)
} catch (error: IllegalArgumentException) {
    throw SerializationException("Invalid duration: $this", error)
}

@Serializable(with = MemoryBytesSerializer::class)
data class MemoryBytes(val amount: ULong, val unit: String = "")

@Serializable(with = NetworkBytesCompatSerializer::class)
data class NetworkBytesCompat(val amount: ULong, val unit: String = "")

private val memoryUnits = setOf("b", "k", "kb", "m", "mb", "g", "gb", "t", "tb", "p", "pb", "e", "eb")
private val networkUnits = setOf(
    "Bps", "Kbps", "KBps", "Mbps", "MBps", "Gbps", "GBps", "Tbps", "TBps", "Pbps", "PBps", "Ebps", "EBps",
)
private val binaryUnits = setOf("ki", "kib", "mi", "mib", "gi", "gib", "ti", "tib", "pi", "pib", "ei", "eib")

private fun <T> JsonPrimitive.quantity(network: Boolean, create: (ULong, String) -> T): T {
    if (!isString) return create(integer().toULong(), "")
    val digits = content.takeWhile { it in '0'..'9' }
    val amount = digits.toULongOrNull() ?: throw SerializationException("Invalid byte count: $this")
    val suffix = content.drop(digits.length)
    val unit = suffix.trim()
    if (unit.lowercase() !in memoryUnits && !(network && (unit in networkUnits || unit.lowercase() in binaryUnits))) {
        throw SerializationException("Unsupported byte unit: $unit")
    }
    return create(amount, suffix)
}

private fun quantityJson(amount: ULong, unit: String) = if (unit.isEmpty()) {
    JsonPrimitive(amount)
} else {
    JsonPrimitive("$amount$unit")
}

internal object MemoryBytesSerializer : ScalarSerializer<MemoryBytes>("MemoryBytes") {
    override fun decode(value: JsonPrimitive) = value.quantity(false, ::MemoryBytes)
    override fun encode(value: MemoryBytes) = quantityJson(value.amount, value.unit)
}

internal object NetworkBytesCompatSerializer : ScalarSerializer<NetworkBytesCompat>("NetworkBytesCompat") {
    override fun decode(value: JsonPrimitive) = value.quantity(true, ::NetworkBytesCompat)
    override fun encode(value: NetworkBytesCompat) = quantityJson(value.amount, value.unit)
}
