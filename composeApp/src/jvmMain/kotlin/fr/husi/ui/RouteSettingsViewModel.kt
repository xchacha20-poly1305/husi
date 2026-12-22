package fr.husi.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.husi.database.ProfileManager
import fr.husi.database.RuleEntity
import fr.husi.database.SagerDatabase
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.ktx.runOnIoDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable

@Serializable
@Immutable
data class RouteSettingsUiState(
    val name: String = "",
    val invert: Boolean = false,
    val action: String = "",

    val domains: String = "",
    val ip: String = "",
    val port: String = "",
    val sourcePort: String = "",
    val network: Set<String> = emptySet(),
    val source: String = "",
    val protocol: Set<String> = emptySet(),
    val ssid: String = "",
    val bssid: String = "",
    val client: String = "",
    val clashMode: String = "",
    val networkType: Set<String> = emptySet(),
    val networkIsExpensive: Boolean = false,
    val networkInterfaceAddress: LinkedHashMap<String, String> = LinkedHashMap(),

    val overrideAddress: String = "",
    val overridePort: Int = 0,
    val tlsFragment: String = "",
    val tlsFragmentFallbackDelay: String = "",
    val tlsSpoof: String = "",
    val tlsSpoofMethod: String = "",

    val resolveRouteOnly: Boolean = false,
    val resolveStrategy: String = "",
    val resolveDisableCache: Boolean = false,
    val resolveRewriteTTL: Int = 0,
    val resolveClientSubnet: String = "",

    val sniffTimeout: String = "",
    val sniffers: Set<String> = emptySet(),

    val outbound: Long = RuleEntity.OUTBOUND_PROXY,
    val outboundParameters: OutboundRefParameters = OutboundRefParameters.EMPTY,
    val packages: Set<String> = emptySet(),
    val packageNameRegex: String = "",

    val dnsOnly: Boolean = false,
    val customConfig: String = "",
    val customDnsConfig: String = "",
) {
    private fun isEmpty(): Boolean =
        domains.isBlank() &&
            ip.isBlank() &&
            port.isBlank() &&
            sourcePort.isBlank() &&
            network.isEmpty() &&
            source.isBlank() &&
            protocol.isEmpty() &&
            ssid.isBlank() &&
            bssid.isBlank() &&
            client.isBlank() &&
            clashMode.isBlank() &&
            networkType.isEmpty() &&
            !networkIsExpensive &&
            networkInterfaceAddress.isEmpty() &&
            packages.isEmpty() &&
            packageNameRegex.isBlank() &&
            customConfig.isBlank() &&
            customDnsConfig.isBlank()

    fun needsRules(): Boolean =
        isEmpty()
                && (action == "" || action == SingBoxConstants.ACTION_ROUTE)
                && (outbound != RuleEntity.OUTBOUND_PROXY)
}

@Stable
internal class RouteSettingsViewModel(
    routeId: Long,
    state: RouteSettingsUiState?,
) : ViewModel() {

    val uiState: StateFlow<RouteSettingsUiState>
        field = MutableStateFlow(RouteSettingsUiState())

    private var editingId = -1L
    val isNew get() = editingId < 0L

    private val initialState = MutableStateFlow<RouteSettingsUiState?>(null)
    val isDirty = combine(uiState, initialState) { currentState, initialState ->
        initialState?.let {
            it != currentState
        } ?: false
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false,
    )

    init {
        initialize(routeId, state)
    }

    fun initialize(
        routeId: Long,
        state: RouteSettingsUiState?,
    ) {
        initialState.value = null
        if (state != null) {
            editingId = -1L
            initialState.value = RouteSettingsUiState()
            uiState.value = state
        } else {
            loadRule(routeId)
        }
    }

    fun loadRule(id: Long) {
        editingId = id
        val entity = if (isNew) {
            RuleEntity()
        } else {
            runBlocking { SagerDatabase.rulesDao.getById(id) }!!
        }
        uiState.update { state ->
            state.copy(
                name = entity.name,
                invert = entity.invert,
                action = entity.action,

                domains = entity.domains,
                ip = entity.ip,
                port = entity.port,
                sourcePort = entity.sourcePort,
                network = entity.network,
                source = entity.source,
                protocol = entity.protocol,
                ssid = entity.ssid,
                bssid = entity.bssid,
                client = entity.clientType,
                clashMode = entity.clashMode,
                networkType = entity.networkType,
                networkIsExpensive = entity.networkIsExpensive,
                networkInterfaceAddress = entity.networkInterfaceAddress,

                dnsOnly = entity.dnsOnly,

                outbound = entity.outbound,
                outboundParameters = OutboundRefParameters.parse(entity.outboundParameters),
                packages = entity.packages,
                packageNameRegex = entity.packageNameRegex,

                overrideAddress = entity.overrideAddress,
                overridePort = entity.overridePort,
                tlsFragment = entity.tlsFragment,
                tlsFragmentFallbackDelay = entity.tlsFragmentFallbackDelay,
                tlsSpoof = entity.tlsSpoof,
                tlsSpoofMethod = entity.tlsSpoofMethod,

                resolveRouteOnly = entity.resolveRouteOnly,
                resolveStrategy = entity.resolveStrategy,
                resolveDisableCache = entity.resolveDisableCache,
                resolveRewriteTTL = entity.resolveRewriteTTL,
                resolveClientSubnet = entity.resolveClientSubnet,

                sniffTimeout = entity.sniffTimeout,
                sniffers = entity.sniffers,

                customConfig = entity.customConfig,
                customDnsConfig = entity.customDnsConfig,
            ).also {
                initialState.value = it
            }
        }
    }

    private fun RuleEntity.loadFromUiState(state: RouteSettingsUiState) {
        name = state.name
        invert = state.invert
        action = state.action

        domains = state.domains
        ip = state.ip
        port = state.port
        sourcePort = state.sourcePort
        network = state.network
        source = state.source
        protocol = state.protocol
        ssid = state.ssid
        bssid = state.bssid
        clientType = state.client
        clashMode = state.clashMode
        networkType = state.networkType
        networkIsExpensive = state.networkIsExpensive
        networkInterfaceAddress = state.networkInterfaceAddress

        dnsOnly = state.dnsOnly

        outbound = state.outbound
        outboundParameters = state.outboundParameters.toJsonString()
        packages = state.packages
        packageNameRegex = state.packageNameRegex

        overrideAddress = state.overrideAddress
        overridePort = state.overridePort
        tlsFragment = state.tlsFragment
        tlsFragmentFallbackDelay = state.tlsFragmentFallbackDelay
        tlsSpoof = state.tlsSpoof
        tlsSpoofMethod = state.tlsSpoofMethod

        resolveRouteOnly = state.resolveRouteOnly
        resolveStrategy = state.resolveStrategy
        resolveDisableCache = state.resolveDisableCache
        resolveRewriteTTL = state.resolveRewriteTTL
        resolveClientSubnet = state.resolveClientSubnet

        sniffTimeout = state.sniffTimeout
        sniffers = state.sniffers

        customConfig = state.customConfig
        customDnsConfig = state.customDnsConfig
    }

    fun save() {
        runOnIoDispatcher {
            if (isNew) {
                ProfileManager.createRule(
                    RuleEntity().apply {
                        enabled = true
                        loadFromUiState(uiState.value)
                    },
                )
            } else {
                val entity = SagerDatabase.rulesDao.getById(editingId) ?: return@runOnIoDispatcher
                ProfileManager.updateRule(
                    entity.apply {
                        loadFromUiState(uiState.value)
                    },
                )
            }
        }
    }

    fun deleteRule() {
        runOnIoDispatcher {
            if (!isNew) {
                ProfileManager.deleteRule(editingId)
            }
        }
    }

    fun setName(name: String) {
        viewModelScope.launch {
            uiState.update { it.copy(name = name) }
        }
    }

    fun setInvert(invert: Boolean) {
        viewModelScope.launch {
            uiState.update { it.copy(invert = invert) }
        }
    }

    fun setAction(action: String) {
        viewModelScope.launch {
            uiState.update { it.copy(action = action) }
        }
    }

    fun setDomains(domains: String) {
        viewModelScope.launch {
            uiState.update { it.copy(domains = domains) }
        }
    }

    fun setIp(ip: String) {
        viewModelScope.launch {
            uiState.update { it.copy(ip = ip) }
        }
    }

    fun setPort(port: String) {
        viewModelScope.launch {
            uiState.update { it.copy(port = port) }
        }
    }

    fun setSourcePort(sourcePort: String) {
        viewModelScope.launch {
            uiState.update { it.copy(sourcePort = sourcePort) }
        }
    }

    fun setNetwork(network: Set<String>) {
        viewModelScope.launch {
            uiState.update { it.copy(network = network) }
        }
    }

    fun setSource(source: String) {
        viewModelScope.launch {
            uiState.update { it.copy(source = source) }
        }
    }

    fun setProtocol(protocol: Set<String>) {
        viewModelScope.launch {
            uiState.update { it.copy(protocol = protocol) }
        }
    }

    fun setSsid(ssid: String) {
        viewModelScope.launch {
            uiState.update { it.copy(ssid = ssid) }
        }
    }

    fun setBssid(bssid: String) {
        viewModelScope.launch {
            uiState.update { it.copy(bssid = bssid) }
        }
    }

    fun setClient(client: String) {
        viewModelScope.launch {
            uiState.update { it.copy(client = client) }
        }
    }

    fun setClashMode(clashMode: String) {
        viewModelScope.launch {
            uiState.update { it.copy(clashMode = clashMode) }
        }
    }

    fun setNetworkType(networkType: Set<String>) {
        viewModelScope.launch {
            uiState.update { it.copy(networkType = networkType) }
        }
    }

    fun setNetworkIsExpensive(networkIsExpensive: Boolean) {
        viewModelScope.launch {
            uiState.update { it.copy(networkIsExpensive = networkIsExpensive) }
        }
    }

    fun setNetworkInterfaceAddress(networkInterfaceAddress: LinkedHashMap<String, String>) {
        viewModelScope.launch {
            uiState.update { it.copy(networkInterfaceAddress = networkInterfaceAddress) }
        }
    }

    fun setDnsOnly(dnsOnly: Boolean) {
        viewModelScope.launch {
            uiState.update { it.copy(dnsOnly = dnsOnly) }
        }
    }

    fun setOverrideAddress(overrideAddress: String) {
        viewModelScope.launch {
            uiState.update { it.copy(overrideAddress = overrideAddress) }
        }
    }

    fun setOverridePort(overridePort: Int) {
        viewModelScope.launch {
            uiState.update { it.copy(overridePort = overridePort) }
        }
    }

    fun setTlsFragment(tlsFragment: String) {
        viewModelScope.launch {
            uiState.update { it.copy(tlsFragment = tlsFragment) }
        }
    }

    fun setTlsFragmentFallbackDelay(tlsFragmentFallbackDelay: String) {
        viewModelScope.launch {
            uiState.update { it.copy(tlsFragmentFallbackDelay = tlsFragmentFallbackDelay) }
        }
    }

    fun setTlsSpoof(tlsSpoof: String) {
        viewModelScope.launch {
            uiState.update { it.copy(tlsSpoof = tlsSpoof) }
        }
    }

    fun setTlsSpoofMethod(tlsSpoofMethod: String) {
        viewModelScope.launch {
            uiState.update { it.copy(tlsSpoofMethod = tlsSpoofMethod) }
        }
    }

    fun setResolveRouteOnly(resolveRouteOnly: Boolean) {
        viewModelScope.launch {
            uiState.update { it.copy(resolveRouteOnly = resolveRouteOnly) }
        }
    }

    fun setResolveStrategy(resolveStrategy: String) {
        viewModelScope.launch {
            uiState.update { it.copy(resolveStrategy = resolveStrategy) }
        }
    }

    fun setResolveDisableCache(resolveDisableCache: Boolean) {
        viewModelScope.launch {
            uiState.update { it.copy(resolveDisableCache = resolveDisableCache) }
        }
    }

    fun setResolveRewriteTTL(resolveRewriteTTL: Int) {
        viewModelScope.launch {
            uiState.update { it.copy(resolveRewriteTTL = resolveRewriteTTL) }
        }
    }

    fun setResolveClientSubnet(resolveClientSubnet: String) {
        viewModelScope.launch {
            uiState.update { it.copy(resolveClientSubnet = resolveClientSubnet) }
        }
    }

    fun setSniffTimeout(sniffTimeout: String) {
        viewModelScope.launch {
            uiState.update { it.copy(sniffTimeout = sniffTimeout) }
        }
    }

    fun setSniffers(sniffers: Set<String>) {
        viewModelScope.launch {
            uiState.update { it.copy(sniffers = sniffers) }
        }
    }

    fun setOutbound(outbound: Long) {
        viewModelScope.launch {
            uiState.update { state ->
                if (state.outbound == outbound) {
                    state
                } else {
                    state.copy(
                        outbound = outbound,
                        outboundParameters = OutboundRefParameters.EMPTY,
                    )
                }
            }
        }
    }

    fun setOutboundParameters(parameters: OutboundRefParameters) {
        viewModelScope.launch {
            uiState.update { it.copy(outboundParameters = parameters) }
        }
    }

    fun setPackages(packages: Set<String>) {
        viewModelScope.launch {
            uiState.update { it.copy(packages = packages) }
        }
    }

    fun setPackageNameRegex(packageNameRegex: String) {
        viewModelScope.launch {
            uiState.update { it.copy(packageNameRegex = packageNameRegex) }
        }
    }

    fun setCustomConfig(config: String) {
        viewModelScope.launch {
            uiState.update { it.copy(customConfig = config) }
        }
    }

    fun setCustomDnsConfig(dnsConfig: String) {
        viewModelScope.launch {
            uiState.update { it.copy(customDnsConfig = dnsConfig) }
        }
    }
}
