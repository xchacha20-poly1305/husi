package fr.husi.ui.dashboard

import androidx.compose.runtime.Composable

data class PlatformNetworkInfo(
    val interfaces: List<NetworkInterfaceInfo> = emptyList(),
    val ipv4: String? = null,
    val ipv6: String? = null,
)

@Composable
expect fun rememberLoadPlatformNetworkInfo(): suspend () -> PlatformNetworkInfo
