package fr.husi.ui.profile

import androidx.compose.runtime.Immutable
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.isTlsSpoofWrongTTLEffective
import fr.husi.platform.PlatformInfo
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class TlsCamouflageState(
    val fragment: String = "",
    val fragmentFallbackDelay: String = "",
    val spoof: String = "",
    val spoofMethod: String = "",
    val spoofTTL: Int = 0,
) {
    val fragmentEnabled: Boolean
        get() {
            val wrongTTLFragmentExclusive = PlatformInfo.isLinux || PlatformInfo.isAndroid
            val wrongTTLActive = spoof.isNotBlank() && isTlsSpoofWrongTTLEffective(spoofMethod)
            return !(wrongTTLFragmentExclusive && wrongTTLActive && fragment.isBlank())
        }

    val spoofEnabled: Boolean
        get() = !(PlatformInfo.isAndroid && fragment.isNotBlank() && spoof.isBlank())

    fun withFragment(
        method: String,
        isAndroid: Boolean = PlatformInfo.isAndroid,
        isLinux: Boolean = PlatformInfo.isLinux,
    ): TlsCamouflageState {
        if (method.isNotBlank()) {
            if (isAndroid) {
                return copy(
                    fragment = method,
                    spoof = "",
                    spoofTTL = 0,
                )
            }
            if (isLinux && spoofMethod == SingBoxConstants.TLS_SPOOF_WRONG_TTL) {
                return copy(
                    fragment = method,
                    spoofMethod = "",
                    spoofTTL = 0,
                )
            }
        }
        return copy(fragment = method)
    }

    fun withSpoof(
        value: String = spoof,
        method: String = spoofMethod,
        isAndroid: Boolean = PlatformInfo.isAndroid,
        isLinux: Boolean = PlatformInfo.isLinux,
    ): TlsCamouflageState {
        val wrongTTLActive = value.isNotBlank() && isTlsSpoofWrongTTLEffective(method, isAndroid)
        if ((isLinux || isAndroid) && wrongTTLActive) {
            return copy(
                spoof = value,
                spoofMethod = method,
                fragment = "",
                fragmentFallbackDelay = "",
            )
        }
        return copy(
            spoof = value,
            spoofMethod = method,
        )
    }
}

internal interface TlsCamouflageEditor {
    fun updateTlsCamouflage(transform: (TlsCamouflageState) -> TlsCamouflageState)

    fun setTlsFragment(method: String) {
        updateTlsCamouflage { it.withFragment(method) }
    }

    fun setTlsFragmentFallbackDelay(delay: String) {
        updateTlsCamouflage { it.copy(fragmentFallbackDelay = delay) }
    }

    fun setTlsSpoof(value: String) {
        updateTlsCamouflage { it.withSpoof(value = value) }
    }

    fun setTlsSpoofMethod(value: String) {
        updateTlsCamouflage { it.withSpoof(method = value) }
    }

    fun setTlsSpoofTTL(value: Int) {
        updateTlsCamouflage { it.copy(spoofTTL = value.coerceIn(0, 255)) }
    }
}
