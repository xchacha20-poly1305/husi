package fr.husi.fmt.singbox

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder

@Serializable(with = ListableSerializer::class)
class Listable<T>(items: Collection<T> = emptyList()) : ArrayList<T>(items)

fun <T> listableOf(vararg items: T): Listable<T> = Listable(items.asList())

fun <T> Iterable<T>.toListable(): Listable<T> = if (this is Collection<T>) {
    Listable(this)
} else {
    toCollection(Listable())
}

// Legacy fields accept a single value on input but always emit an array.
@Serializable(with = LegacyListableSerializer::class)
class LegacyListable<T>(items: Collection<T> = emptyList()) : ArrayList<T>(items)

internal abstract class SingleOrArraySerializer<T, L : List<T>>(
    private val item: KSerializer<T>,
    private val wrap: (List<T>) -> L,
    private val collapse: Boolean = true,
) : KSerializer<L> {
    private val list = ListSerializer(item)
    override val descriptor = list.descriptor

    override fun deserialize(decoder: Decoder): L {
        val input = decoder as JsonDecoder
        val value = input.decodeJsonElement()
        return if (value is JsonArray) {
            wrap(input.json.decodeFromJsonElement(list, value))
        } else {
            wrap(listOf(input.json.decodeFromJsonElement(item, value)))
        }
    }

    override fun serialize(encoder: Encoder, value: L) {
        if (collapse && value.size == 1) {
            encoder.encodeSerializableValue(item, value.single())
        } else {
            encoder.encodeSerializableValue(list, value)
        }
    }
}

internal class ListableSerializer<T>(item: KSerializer<T>) :
    SingleOrArraySerializer<T, Listable<T>>(item, ::Listable)

internal class LegacyListableSerializer<T>(item: KSerializer<T>) :
    SingleOrArraySerializer<T, LegacyListable<T>>(item, ::LegacyListable, collapse = false)

@Serializable(with = NetworkListSerializer::class)
class NetworkList(items: List<String>) : Networks(items, allowIcmp = false)

@Serializable(with = NetworkListWithICMPSerializer::class)
class NetworkListWithICMP(items: List<String>) : Networks(items, allowIcmp = true)

sealed class Networks(items: List<String>, allowIcmp: Boolean) : AbstractList<String>() {
    private val names = items.toList()

    init {
        for (name in names) {
            if (name != "tcp" && name != "udp" && !(allowIcmp && name == "icmp")) {
                throw SerializationException("Unknown network: $name")
            }
        }
    }

    override val size get() = names.size
    override fun get(index: Int) = names[index]
}

internal object NetworkListSerializer :
    SingleOrArraySerializer<String, NetworkList>(String.serializer(), ::NetworkList)

internal object NetworkListWithICMPSerializer :
    SingleOrArraySerializer<String, NetworkListWithICMP>(String.serializer(), ::NetworkListWithICMP)

fun <T> Collection<T>.toLegacyListable(): LegacyListable<T> = LegacyListable(this)

fun <K, V> Map<K, List<V>>.toListableMap(): MutableMap<K, Listable<V>> =
    mapValuesTo(mutableMapOf()) { it.value.toListable() }
