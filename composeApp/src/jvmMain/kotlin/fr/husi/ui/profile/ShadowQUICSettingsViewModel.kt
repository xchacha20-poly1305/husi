@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.profile

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import fr.husi.fmt.shadowquic.ShadowQUICBean
import fr.husi.fmt.shadowquic.ShadowQUICFecDirection
import fr.husi.fmt.shadowquic.ShadowQUICFecDirection.Companion.DEFAULT_K
import fr.husi.fmt.shadowquic.ShadowQUICFecDirection.Companion.DEFAULT_N
import fr.husi.fmt.shadowquic.ShadowQUICFecDirection.Companion.DEFAULT_REDUNDANCY
import fr.husi.fmt.shadowquic.ShadowQUICFecMode
import fr.husi.fmt.shadowquic.parseSunnyQUICExtraPaths
import fr.husi.ktx.applyDefaultValues
import fr.husi.ktx.parseGoDuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal enum class FecSide { TX, RX }

internal fun parseFecFlushTimeout(text: String): String? {
    if (text.isBlank()) return ""
    val duration = runCatching { parseGoDuration(text) }.getOrNull() ?: return null
    return text.takeIf { duration in Duration.ZERO..UInt.MAX_VALUE.toLong().milliseconds }
}

@Immutable
internal data class ShadowQUICUiState(
    override val customConfig: String = "",
    override val customOutbound: String = "",
    val name: String = "",
    val address: String = "127.0.0.1",
    val port: Int = 443,
    val username: String = "",
    val password: String = "",
    val sni: String = "",
    val alpn: String = "h3",
    val initialMtu: Int = 1300,
    val minMtu: Int = 1290,
    val congestionControl: String = "bbr",
    val zeroRTT: Boolean = false,
    val udpOverStream: Boolean = false,
    val gso: Boolean = false,
    val keepAliveInterval: Int = 0,
    val mtuDiscovery: Boolean = false,
    val blackholeDetection: Boolean = false,
    val subProtocol: Int = ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC,
    val hopInterval: String = "",
    val hopIntervalJitter: String = "",

    val fecTx: ShadowQUICFecDirection? = null,
    val fecRx: ShadowQUICFecDirection? = null,

    val extraPaths: String = "",
    val maxPaths: Int = 0,
    val certificates: String = "",
) : ProfileEditorUiState

@Stable
internal class ShadowQUICSettingsViewModel : ProfileEditorViewModel<ShadowQUICBean>() {
    override fun createBean() = ShadowQUICBean().applyDefaultValues()

    override val uiState: StateFlow<ShadowQUICUiState>
        field = MutableStateFlow(ShadowQUICUiState())

    override suspend fun ShadowQUICBean.writeToUiState() {
        uiState.update {
            it.copy(
                customConfig = customConfigJson,
                customOutbound = customOutboundJson,
                name = name,
                address = serverAddress,
                port = serverPort,
                username = username,
                password = password,
                sni = sni,
                alpn = alpn,
                initialMtu = initialMTU,
                minMtu = minimumMTU,
                congestionControl = congestionControl,
                zeroRTT = zeroRTT,
                udpOverStream = udpOverStream,
                gso = gso,
                keepAliveInterval = keepAliveInterval,
                mtuDiscovery = mtuDiscovery,
                blackholeDetection = blackholeDetection,
                subProtocol = subProtocol,
                hopInterval = hopInterval,
                hopIntervalJitter = hopIntervalJitter,

                fecTx = fecTx,
                fecRx = fecRx,

                extraPaths = extraPaths,
                maxPaths = maxPaths.coerceIn(
                    0,
                    parseSunnyQUICExtraPaths(extraPaths).size,
                ),
                certificates = certificates,
            )
        }
    }

    override fun ShadowQUICBean.loadFromUiState() {
        val state = uiState.value
        customConfigJson = state.customConfig
        customOutboundJson = state.customOutbound
        name = state.name
        serverAddress = state.address
        serverPort = state.port
        username = state.username
        password = state.password
        sni = state.sni
        alpn = state.alpn
        initialMTU = state.initialMtu
        minimumMTU = state.minMtu
        congestionControl = state.congestionControl
        zeroRTT = state.zeroRTT
        udpOverStream = state.udpOverStream
        gso = state.gso
        keepAliveInterval = state.keepAliveInterval
        mtuDiscovery = state.mtuDiscovery
        blackholeDetection = state.blackholeDetection
        subProtocol = state.subProtocol
        hopInterval = state.hopInterval
        hopIntervalJitter = state.hopIntervalJitter

        fecTx = state.fecTx
        fecRx = state.fecRx

        extraPaths = state.extraPaths
        maxPaths = state.maxPaths
        certificates = state.certificates
    }

    override fun setCustomConfig(config: String) {
        uiState.update {
            it.copy(customConfig = config)
        }
    }

    override fun setCustomOutbound(outbound: String) {
        uiState.update {
            it.copy(customOutbound = outbound)
        }
    }

    fun setName(name: String) {
        uiState.update { it.copy(name = name) }
    }

    fun setAddress(address: String) {
        uiState.update { it.copy(address = address) }
    }

    fun setPort(port: Int) {
        uiState.update { it.copy(port = port) }
    }

    fun setHopInterval(interval: String) {
        uiState.update { it.copy(hopInterval = interval) }
    }

    fun setHopIntervalJitter(jitter: String) {
        uiState.update { it.copy(hopIntervalJitter = jitter) }
    }

    fun setUsername(username: String) {
        uiState.update { it.copy(username = username) }
    }

    fun setPassword(password: String) {
        uiState.update { it.copy(password = password) }
    }

    fun setSni(sni: String) {
        uiState.update { it.copy(sni = sni) }
    }

    fun setAlpn(alpn: String) {
        uiState.update { it.copy(alpn = alpn) }
    }

    fun setInitialMtu(mtu: Int) {
        uiState.update { it.copy(initialMtu = mtu) }
    }

    fun setMinMtu(mtu: Int) {
        uiState.update { it.copy(minMtu = mtu) }
    }

    fun setCongestionControl(control: String) {
        uiState.update { it.copy(congestionControl = control) }
    }

    fun setZeroRTT(enabled: Boolean) {
        uiState.update { it.copy(zeroRTT = enabled) }
    }

    fun setUdpOverStream(enabled: Boolean) {
        uiState.update { it.copy(udpOverStream = enabled) }
    }

    fun setGso(enabled: Boolean) {
        uiState.update { it.copy(gso = enabled) }
    }

    fun setKeepAliveInterval(interval: Int) {
        uiState.update { it.copy(keepAliveInterval = interval) }
    }

    fun setMtuDiscovery(enabled: Boolean) {
        uiState.update { it.copy(mtuDiscovery = enabled) }
    }

    fun setBlackholeDetection(enabled: Boolean) {
        uiState.update { it.copy(blackholeDetection = enabled) }
    }

    fun setSubProtocol(protocol: Int) {
        uiState.update { it.copy(subProtocol = protocol) }
    }

    fun setExtraPaths(extraPaths: String) {
        uiState.update { state ->
            state.copy(
                extraPaths = extraPaths,
                maxPaths = state.maxPaths.coerceIn(
                    0,
                    parseSunnyQUICExtraPaths(extraPaths).size,
                ),
            )
        }
    }

    fun setMaxPaths(maxPaths: Int) {
        uiState.update { state ->
            state.copy(
                maxPaths = maxPaths.coerceIn(
                    0,
                    parseSunnyQUICExtraPaths(state.extraPaths).size,
                ),
            )
        }
    }

    fun setCertificates(certificates: String) {
        uiState.update { it.copy(certificates = certificates) }
    }

    private fun updateFec(side: FecSide, transform: (ShadowQUICFecDirection?) -> ShadowQUICFecDirection?) {
        uiState.update { state ->
            when (side) {
                FecSide.TX -> state.copy(fecTx = transform(state.fecTx))
                FecSide.RX -> state.copy(fecRx = transform(state.fecRx))
            }
        }
    }

    private fun editFec(side: FecSide, edit: ShadowQUICFecDirection.() -> ShadowQUICFecDirection) {
        updateFec(side) { it?.edit() }
    }

    fun setFecEnabled(side: FecSide, enabled: Boolean) {
        updateFec(side) { current ->
            ifOrNull(enabled) { current ?: ShadowQUICFecDirection() }
        }
    }

    fun setFecInitial(side: FecSide, enabled: Boolean) {
        editFec(side) {
            when {
                enabled && mode == ShadowQUICFecMode.DEFAULT -> copy(
                    initial = true,
                    mode = ShadowQUICFecMode.EXPLICIT,
                    n = DEFAULT_N,
                    k = DEFAULT_K,
                )
                enabled && mode == ShadowQUICFecMode.REDUNDANCY && n !in 2..255 ->
                    copy(initial = true, n = DEFAULT_N)
                else -> copy(initial = enabled)
            }
        }
    }

    fun setFecAdaptive(side: FecSide, enabled: Boolean) {
        editFec(side) { copy(adaptive = enabled) }
    }

    fun setFecMode(side: FecSide, mode: ShadowQUICFecMode) {
        editFec(side) {
            when (mode) {
                ShadowQUICFecMode.DEFAULT -> {
                    require(!initial)
                    copy(mode = mode)
                }
                ShadowQUICFecMode.REDUNDANCY -> copy(
                    mode = mode,
                    n = if (initial && n !in 2..255) DEFAULT_N else n,
                    redundancy = redundancy.takeIf { it in 0.01..0.99 } ?: DEFAULT_REDUNDANCY,
                )
                ShadowQUICFecMode.EXPLICIT -> {
                    val total = n.takeIf { it in 2..255 } ?: DEFAULT_N
                    copy(
                        mode = mode,
                        n = total,
                        k = k.takeIf { it in 1 until total } ?: minOf(DEFAULT_K, total - 1),
                    )
                }
            }
        }
    }

    fun setFecN(side: FecSide, value: Int) {
        editFec(side) {
            val optional = mode == ShadowQUICFecMode.REDUNDANCY && !initial
            require(value in 2..255 || (optional && value == 0))
            if (mode == ShadowQUICFecMode.EXPLICIT) {
                copy(n = value, k = minOf(k, value - 1))
            } else {
                copy(n = value)
            }
        }
    }

    fun setFecK(side: FecSide, value: Int) {
        editFec(side) {
            require(value in 1 until n)
            copy(k = value)
        }
    }

    fun setFecRedundancy(side: FecSide, percent: Int) {
        require(percent in 1..99)
        editFec(side) { copy(redundancy = percent / 100.0) }
    }

    fun setFecFlushTimeout(side: FecSide, value: String) {
        val timeout = requireNotNull(parseFecFlushTimeout(value))
        editFec(side) { copy(flushTimeout = timeout) }
    }
}
