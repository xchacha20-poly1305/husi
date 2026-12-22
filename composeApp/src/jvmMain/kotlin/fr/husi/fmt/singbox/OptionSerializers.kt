@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.fmt.singbox

import fr.husi.fmt.singbox.SingBoxOptions.APIDashboardOptions
import fr.husi.fmt.singbox.SingBoxOptions.DomainResolveOptions
import fr.husi.fmt.singbox.SingBoxOptions.HTTPClientOptions
import fr.husi.fmt.singbox.SingBoxOptions.OptimisticDNSOptions
import fr.husi.fmt.singbox.SingBoxOptions.TailcatDERPServer
import fr.husi.fmt.singbox.SingBoxOptions.TailscaleSSHServerOptions
import fr.husi.fmt.singbox.SingBoxOptions.UDPOverTCPOptions
import fr.husi.ktx.parseGoDuration
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.time.Duration

internal fun JsonPrimitive.requireString(): String = if (isString) {
    content
} else {
    throw SerializationException("Expected a string, got $this")
}

internal fun JsonPrimitive.requireBoolean(): Boolean =
    booleanOrNull?.takeUnless { isString } ?: throw SerializationException("Expected a boolean, got $this")

// Keep the generated object codec for the full form, including fields added by future updates.
internal abstract class OptionSerializer<T>(
    private val full: KSerializer<T>,
) : KSerializer<T> {
    override val descriptor get() = full.descriptor

    abstract fun expand(value: JsonPrimitive): T
    abstract fun compact(value: T): JsonPrimitive?

    open fun fromObject(value: T): T = value

    override fun deserialize(decoder: Decoder): T {
        val input = decoder as JsonDecoder
        return when (val element = input.decodeJsonElement()) {
            is JsonPrimitive -> expand(element)
            is JsonObject -> fromObject(input.json.decodeFromJsonElement(full, element))
            else -> throw SerializationException("Invalid ${descriptor.serialName}: $element")
        }
    }

    override fun serialize(encoder: Encoder, value: T) {
        val short = compact(value)
        if (short == null) {
            encoder.encodeSerializableValue(full, value)
        } else {
            (encoder as JsonEncoder).encodeJsonElement(short)
        }
    }
}

private fun String?.isZeroDuration() = isNullOrEmpty() || parseGoDuration(this) == Duration.ZERO

internal object DomainResolveOptionsSerializer :
    OptionSerializer<DomainResolveOptions>(DomainResolveOptions.generatedSerializer()) {

    override fun expand(value: JsonPrimitive) = DomainResolveOptions().apply {
        server = value.requireString()
    }

    override fun fromObject(value: DomainResolveOptions): DomainResolveOptions {
        if (value.server.isNullOrEmpty()) {
            throw SerializationException("Missing domain_resolver.server")
        }
        return value
    }

    override fun compact(value: DomainResolveOptions) = with(value) {
        ifOrNull(
            (strategy.isNullOrEmpty() || strategy == "as_is") && timeout.isZeroDuration() && disable_cache != true &&
                disable_optimistic_cache != true && rewrite_ttl == null && client_subnet == null,
        ) {
            server?.let(::JsonPrimitive)
        }
    }

    override fun serialize(encoder: Encoder, value: DomainResolveOptions) {
        if (value.server.isNullOrEmpty()) {
            (encoder as JsonEncoder).encodeJsonElement(JsonObject(emptyMap()))
        } else {
            super.serialize(encoder, value)
        }
    }
}

internal object HTTPClientOptionsSerializer :
    OptionSerializer<HTTPClientOptions>(HTTPClientOptions.generatedSerializer()) {

    override fun expand(value: JsonPrimitive) = HTTPClientOptions().apply {
        tag = value.requireString()
    }

    override fun fromObject(value: HTTPClientOptions) = value.apply {
        tag = null
    }

    override fun compact(value: HTTPClientOptions) = value.tag?.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive)
}

internal object OptimisticDNSOptionsSerializer :
    OptionSerializer<OptimisticDNSOptions>(OptimisticDNSOptions.generatedSerializer()) {

    override fun expand(value: JsonPrimitive) = OptimisticDNSOptions().apply {
        enabled = value.requireBoolean()
    }

    override fun compact(value: OptimisticDNSOptions) = ifOrNull(value.timeout.isZeroDuration()) {
        JsonPrimitive(value.enabled == true)
    }
}

internal object UDPOverTCPOptionsSerializer :
    OptionSerializer<UDPOverTCPOptions>(UDPOverTCPOptions.generatedSerializer()) {

    override fun expand(value: JsonPrimitive) = UDPOverTCPOptions().apply {
        enabled = value.requireBoolean()
    }

    override fun compact(value: UDPOverTCPOptions) = when (value.version) {
        null, 0, 2 -> JsonPrimitive(value.enabled == true)
        else -> null
    }
}

internal object APIDashboardOptionsSerializer :
    OptionSerializer<APIDashboardOptions>(APIDashboardOptions.generatedSerializer()) {
    override fun expand(value: JsonPrimitive) = APIDashboardOptions().apply {
        enabled = value.isString || value.requireBoolean()
        if (value.isString) {
            path = value.content
        }
    }

    override fun compact(value: APIDashboardOptions) = with(value) {
        when {
            !download_url.isNullOrEmpty() || http_client != null || !update_interval.isZeroDuration() -> null
            path.isNullOrEmpty() -> JsonPrimitive(enabled == true)
            enabled == true -> JsonPrimitive(path)
            else -> null
        }
    }
}

internal object TailscaleSSHServerOptionsSerializer :
    OptionSerializer<TailscaleSSHServerOptions>(TailscaleSSHServerOptions.generatedSerializer()) {

    override fun expand(value: JsonPrimitive) = TailscaleSSHServerOptions().apply {
        enabled = value.requireBoolean()
    }

    override fun compact(value: TailscaleSSHServerOptions) = with(value) {
        ifOrNull(disable_pty != true && disable_sftp != true && disable_forwarding != true) {
            JsonPrimitive(enabled == true)
        }
    }
}

internal object TailcatDERPServerSerializer :
    OptionSerializer<TailcatDERPServer>(TailcatDERPServer.generatedSerializer()) {
    override fun expand(value: JsonPrimitive) = TailcatDERPServer().apply {
        host = value.requireString()
    }

    override fun compact(value: TailcatDERPServer) = with(value) {
        ifOrNull(ipv4.isNullOrEmpty() && ipv6.isNullOrEmpty() && (derp_port ?: 0) == 0 &&
            (stun_port ?: 0) == 0 && cert_name.isNullOrEmpty()
        ) {
            JsonPrimitive(host.orEmpty())
        }
    }
}
