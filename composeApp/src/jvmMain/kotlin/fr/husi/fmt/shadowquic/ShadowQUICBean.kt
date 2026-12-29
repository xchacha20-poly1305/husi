@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.fmt.shadowquic

import kotlinx.serialization.Serializable as KxsSerializable
import fr.husi.fmt.AbstractBean
import fr.husi.fmt.BeanConverters
import fr.husi.fmt.ValidateResult
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.platform.PlatformInfo
import fr.husi.resources.Res
import fr.husi.resources.warn_quic_0_rtt

@KxsSerializable
enum class ShadowQUICFecMode(val value: Int) {
    DEFAULT(0),
    REDUNDANCY(1),
    EXPLICIT(2);

    companion object {
        fun fromValue(value: Int): ShadowQUICFecMode =
            entries.firstOrNull { it.value == value }
                ?: throw IllegalArgumentException("Unknown ShadowQUIC FEC mode: $value")
    }
}

@KxsSerializable
data class ShadowQUICFecDirection(
    val initial: Boolean = false,
    val adaptive: Boolean = false,
    val mode: ShadowQUICFecMode = ShadowQUICFecMode.DEFAULT,
    val n: Int = 0,
    val k: Int = DEFAULT_K,
    val redundancy: Double = DEFAULT_REDUNDANCY,
    val flushTimeout: String = "",
) {
    companion object {
        const val DEFAULT_N = 255
        const val DEFAULT_K = 233
        const val DEFAULT_REDUNDANCY = 0.1
        const val CURRENT_VERSION = 0

        fun deserialize(input: BinaryInput): ShadowQUICFecDirection {
            val version = input.readInt()
            require(version == CURRENT_VERSION) { "Unsupported ShadowQUIC FEC version: $version" }
            return ShadowQUICFecDirection(
                initial = input.readBoolean(),
                adaptive = input.readBoolean(),
                mode = ShadowQUICFecMode.fromValue(input.readInt()),
                n = input.readInt(),
                k = input.readInt(),
                redundancy = input.readDouble(),
                flushTimeout = input.readString(),
            )
        }
    }

    fun serialize(output: BinaryOutput) {
        output.writeInt(CURRENT_VERSION)
        output.writeBoolean(initial)
        output.writeBoolean(adaptive)
        output.writeInt(mode.value)
        output.writeInt(n)
        output.writeInt(k)
        output.writeDouble(redundancy)
        output.writeString(flushTimeout)
    }
}

@KxsSerializable
class ShadowQUICBean : AbstractBean() {

    companion object {
        const val SUB_PROTOCOL_SHADOW_QUIC = 0
        const val SUB_PROTOCOL_SUNNY_QUIC = 1

        const val CONGESTION_CONTROL_BRUTAL = "brutal"

        @JvmField
        val CREATOR = object : CREATOR<ShadowQUICBean>() {
            override fun newInstance(): ShadowQUICBean {
                return ShadowQUICBean()
            }

            override fun newArray(size: Int): Array<ShadowQUICBean?> {
                return arrayOfNulls(size)
            }
        }
    }

    var username: String = "" // JLS IV
    var password: String = "" // JLS password
    var sni: String = ""
    var alpn: String = ""
    var initialMTU: Int = 1300
    var minimumMTU: Int = 1290
    var congestionControl: String = "bbr"
    var zeroRTT: Boolean = false
    var udpOverStream: Boolean = false
    var gso: Boolean = false
    var keepAliveInterval: Int = 0
    var mtuDiscovery: Boolean = false
    var blackholeDetection: Boolean = false
    var subProtocol: Int = SUB_PROTOCOL_SHADOW_QUIC
    var hopInterval: String = ""
    var hopIntervalJitter: String = ""
    var fecTx: ShadowQUICFecDirection? = null
    var fecRx: ShadowQUICFecDirection? = null

    // Sunny QUIC
    var extraPaths: String = ""
    var maxPaths: Int = 0
    var certificates: String = ""

    override val canSelfProtect get() = PlatformInfo.isAndroid

    override fun isInsecure(): ValidateResult {
        val result = super.isInsecure()
        if (shouldReturnFromInsecureCheck(result)) return result

        if (zeroRTT) return ValidateResult.Insecure(Res.string.warn_quic_0_rtt)
        return ValidateResult.Secure.Continue
    }

    override fun serialize(output: BinaryOutput) {
        output.writeInt(6)
        super.serialize(output)
        output.writeString(password)
        output.writeString(username)
        output.writeString(sni)
        output.writeString(alpn)
        output.writeInt(initialMTU)
        output.writeInt(minimumMTU)
        output.writeString(congestionControl)
        output.writeBoolean(zeroRTT)
        output.writeBoolean(udpOverStream)
        output.writeBoolean(gso)

        // version 1
        output.writeInt(subProtocol)

        // version 2
        output.writeInt(keepAliveInterval)
        output.writeBoolean(mtuDiscovery)
        output.writeString(extraPaths)
        output.writeInt(maxPaths)

        // version 3
        output.writeString(certificates)

        // version 4
        output.writeBoolean(blackholeDetection)

        // version 5
        output.writeString(hopInterval)
        output.writeString(hopIntervalJitter)

        // version 6
        output.writeBoolean(fecTx != null)
        fecTx?.serialize(output)
        output.writeBoolean(fecRx != null)
        fecRx?.serialize(output)
    }

    override fun deserialize(input: BinaryInput) {
        val version = input.readInt()
        super.deserialize(input)
        password = input.readString()
        username = input.readString()
        sni = input.readString()
        alpn = input.readString()
        initialMTU = input.readInt()
        minimumMTU = input.readInt()
        congestionControl = input.readString().replace("_", "-") // Fix invalid old value `new_reno`
        zeroRTT = input.readBoolean()
        udpOverStream = input.readBoolean()

        if (version >= 1) {
            gso = input.readBoolean()
            subProtocol = input.readInt()
        }

        if (version >= 2) {
            keepAliveInterval = input.readInt()
            mtuDiscovery = input.readBoolean()
            extraPaths = input.readString()
            maxPaths = input.readInt()
        }

        if (version >= 3) {
            certificates = input.readString()
        }

        if (version >= 4) {
            blackholeDetection = input.readBoolean()
        }

        if (version >= 5) {
            hopInterval = input.readString()
            hopIntervalJitter = input.readString()
        }

        if (version >= 6) {
            fecTx = ifOrNull(input.readBoolean()) { ShadowQUICFecDirection.deserialize(input) }
            fecRx = ifOrNull(input.readBoolean()) { ShadowQUICFecDirection.deserialize(input) }
        }
    }

    override fun applyFeatureSettings(other: AbstractBean) {
        if (other !is ShadowQUICBean) return
        other.initialMTU = initialMTU
        other.minimumMTU = minimumMTU
        other.congestionControl = congestionControl
        other.zeroRTT = zeroRTT
        other.udpOverStream = udpOverStream
        other.gso = gso
        other.keepAliveInterval = keepAliveInterval
        other.mtuDiscovery = mtuDiscovery
        other.blackholeDetection = blackholeDetection
        other.subProtocol = subProtocol
        other.hopInterval = hopInterval
        other.hopIntervalJitter = hopIntervalJitter
        other.fecTx = fecTx
        other.fecRx = fecRx
        other.extraPaths = extraPaths
        other.maxPaths = maxPaths
        other.certificates = certificates
    }

    override fun clone(): AbstractBean {
        return BeanConverters.deserialize(ShadowQUICBean(), BeanConverters.serialize(this))
    }

    override val defaultPort get() = 443
    override val canTCPing get() = false

    fun displayType(): String {
        return if (subProtocol == SUB_PROTOCOL_SHADOW_QUIC) {
            "ShadowQUIC"
        } else {
            "SunnyQUIC"
        }
    }
}
