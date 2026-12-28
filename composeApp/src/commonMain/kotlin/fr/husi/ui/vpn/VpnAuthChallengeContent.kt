package fr.husi.ui.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import fr.husi.compose.QRCodeDialog
import fr.husi.compose.material3.Text
import fr.husi.resources.Res
import fr.husi.resources.auth_device_code
import fr.husi.resources.auth_open_url
import fr.husi.resources.auth_request_device_code
import fr.husi.resources.netbird_local_login_required
import fr.husi.resources.share_qr_nfc
import fr.husi.resources.tailscale_this_device
import fr.husi.resources.username
import fr.husi.vpn.VpnAuthChallengeState
import fr.husi.vpn.VpnBrowserMode
import fr.husi.vpn.VpnBrowserResultState
import fr.husi.vpn.formatVpnRemaining
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

internal class VpnAuthInputState(
    val values: SnapshotStateMap<String, String>,
    initialFinalUrl: String,
    val cookies: SnapshotStateMap<String, String>,
    val headers: SnapshotStateMap<String, String>,
) {
    var finalUrl by mutableStateOf(initialFinalUrl)
    var showBrowser by mutableStateOf(false)
    var qrUrl by mutableStateOf<String?>(null)

    fun buildBrowserResult(challenge: VpnAuthChallengeState): VpnBrowserResultState? =
        challenge.browser?.buildResult(finalUrl, cookies.toMap(), headers.toMap())
}

@Composable
internal fun rememberVpnAuthInputState(
    endpointTag: String,
    challenge: VpnAuthChallengeState,
): VpnAuthInputState = remember(endpointTag, challenge.id) {
    val form = challenge.form
    val browser = challenge.browser
    val mode = browser?.validatedMode
    val values = mutableStateMapOf<String, String>().also { map ->
        form?.let { map.putAll(initialAuthFormValues(it)) }
    }
    val initialFinalUrl = (mode as? VpnBrowserMode.Cookie)?.finalUrl.orEmpty()
    val cookies = mutableStateMapOf<String, String>().also { map ->
        if (mode is VpnBrowserMode.Cookie) {
            (mode.names + mode.earlyNames).distinct().forEach { map[it] = "" }
        }
    }
    val headers = mutableStateMapOf<String, String>().also { map ->
        if (mode is VpnBrowserMode.Header) {
            (mode.required + mode.alternatives).distinct().forEach { map[it] = "" }
        }
    }
    VpnAuthInputState(
        values = values,
        initialFinalUrl = initialFinalUrl,
        cookies = cookies,
        headers = headers,
    )
}

@Composable
internal fun rememberVpnAuthNowEpochSeconds(
    challenge: VpnAuthChallengeState,
): Long {
    var nowEpochSeconds by remember(challenge) {
        mutableLongStateOf(Clock.System.now().epochSeconds)
    }
    if (challenge.deadline > 0L || challenge.links?.urls?.any { it.deadline > 0L } == true) {
        LaunchedEffect(challenge) {
            nowEpochSeconds = Clock.System.now().epochSeconds
            while (true) {
                delay(1000.milliseconds)
                nowEpochSeconds = Clock.System.now().epochSeconds
            }
        }
    }
    return nowEpochSeconds
}

@Composable
internal fun VpnAuthChallengeContent(
    endpointTag: String,
    onError: (String) -> Unit,
    challenge: VpnAuthChallengeState,
    inputState: VpnAuthInputState,
    nowEpochSeconds: Long,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (challenge.error.isNotEmpty()) {
            Text(
                text = challenge.error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (challenge.banner.isNotEmpty()) {
            Text(challenge.banner, style = MaterialTheme.typography.bodyMedium)
        }
        if (challenge.username.isNotEmpty()) {
            Text(
                text = "${stringResource(Res.string.username)}: ${challenge.username}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (challenge.message.isNotEmpty()) {
            Text(challenge.message, style = MaterialTheme.typography.bodyMedium)
        }
        if (challenge.localLoginRequired) {
            Text(stringResource(Res.string.netbird_local_login_required))
        }
        val uriHandler = LocalUriHandler.current
        val urls = challenge.activeUrls(nowEpochSeconds)
        for (link in urls) {
            if (link.local) {
                Text(stringResource(Res.string.tailscale_this_device), style = MaterialTheme.typography.labelLarge)
            }
            Text(link.url, style = MaterialTheme.typography.bodyMedium)
            if (link.code.isNotEmpty()) {
                SelectionContainer {
                    Text(stringResource(Res.string.auth_device_code, link.code))
                }
            }
            formatVpnRemaining(link.deadline, nowEpochSeconds)?.let {
                Text(it, style = MaterialTheme.typography.labelLarge)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = enabled,
                    onClick = {
                        runCatching { uriHandler.openUri(link.url) }
                            .onFailure { onError(it.message ?: it.toString()) }
                    },
                ) {
                    Text(stringResource(Res.string.auth_open_url))
                }
                OutlinedButton(enabled = enabled, onClick = { inputState.qrUrl = link.url }) {
                    Text(stringResource(Res.string.share_qr_nfc))
                }
            }
        }
        val qrUrl = inputState.qrUrl
        if (qrUrl != null && urls.any { it.url == qrUrl }) {
            QRCodeDialog(
                url = qrUrl,
                name = endpointTag,
                onDismiss = { inputState.qrUrl = null },
                showSnackbar = onError,
            )
        }
        formatVpnRemaining(challenge.deadline, nowEpochSeconds)?.let { remaining ->
            val expired = challenge.deadline in 1..nowEpochSeconds
            Text(
                text = remaining,
                style = MaterialTheme.typography.labelLarge,
                color = if (expired) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.tertiary
                },
            )
        }
        challenge.form?.let { form ->
            VpnAuthFormContent(form, inputState.values, enabled)
        }
        challenge.browser?.let { browser ->
            PlatformVpnBrowserAuthContent(
                request = browser,
                finalUrl = inputState.finalUrl,
                onFinalUrlChange = { inputState.finalUrl = it },
                cookies = inputState.cookies,
                headers = inputState.headers,
                enabled = enabled,
            )
        }
    }
}

@Composable
internal fun VpnAuthAuxDialogs(
    dialogTitle: String,
    challenge: VpnAuthChallengeState,
    inputState: VpnAuthInputState,
    onBrowserResult: (VpnBrowserResultState) -> Unit,
    onError: (String) -> Unit,
) {
    challenge.browser?.let { request ->
        PlatformVpnBrowserDialog(
            challengeId = challenge.id,
            title = dialogTitle,
            request = request,
            visible = inputState.showBrowser,
            onDismiss = { inputState.showBrowser = false },
            onResult = { result ->
                inputState.showBrowser = false
                onBrowserResult(result)
            },
            onError = { error ->
                inputState.showBrowser = false
                onError(error)
            },
        )
    }
}

@Composable
internal fun VpnDeviceCodeRequestButton(
    endpointTag: String,
    challenge: VpnAuthChallengeState,
    actions: VpnAuthActions,
    enabled: Boolean,
    onError: (String) -> Unit,
) {
    if (challenge.links?.canRequestDeviceCode != true) return
    val scope = rememberCoroutineScope()
    var requesting by remember(endpointTag, challenge.id) { mutableStateOf(false) }
    OutlinedButton(
        enabled = enabled && !requesting,
        onClick = {
            scope.launch {
                requesting = true
                try {
                    actions.requestDeviceCode(endpointTag, challenge.id)?.let(onError)
                } finally {
                    requesting = false
                }
            }
        },
    ) {
        Text(stringResource(Res.string.auth_request_device_code))
    }
}
