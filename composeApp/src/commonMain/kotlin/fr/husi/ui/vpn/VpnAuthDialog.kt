package fr.husi.ui.vpn

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.compose.SnackbarEmitter
import fr.husi.compose.TextButton
import fr.husi.compose.VerticalScrollColumn
import fr.husi.compose.WindowedDialog
import fr.husi.compose.material3.Text
import fr.husi.resources.Res
import fr.husi.resources.auth_open_url
import fr.husi.resources.auth_submit
import fr.husi.resources.auth_verifying
import fr.husi.resources.later
import fr.husi.resources.share_qr_nfc
import fr.husi.resources.vpn_authentication
import fr.husi.resources.vpn_authentication_protocol
import fr.husi.ui.AuthDialogWindowSize
import fr.husi.ui.StringOrRes
import fr.husi.vpn.PendingVpnAuth
import fr.husi.vpn.VpnBrowserResultState
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import androidx.compose.material3.TextButton as Material3TextButton

/**
 * Global dialog for a pending VPN auth challenge.
 *
 * Dismissing it (back press, outside touch or "Later") only hides the
 * dialog; the challenge stays pending in the core and can be picked up again
 * from the endpoint detail page.
 */
@Composable
fun VpnAuthDialog(
    pending: PendingVpnAuth,
    actions: VpnAuthActions,
    onDismiss: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val challenge = pending.challenge
    val inputState = rememberVpnAuthInputState(pending.endpointTag, challenge)
    val nowEpochSeconds = rememberVpnAuthNowEpochSeconds(challenge.id, challenge.deadline)
    var submitting by remember(challenge.id) { mutableStateOf(false) }
    var submitted by remember(challenge.id) { mutableStateOf(false) }
    val expired = challenge.deadline in 1..nowEpochSeconds
    val editable = !submitting && !expired
    val dialogTitle = if (pending.protocolName.isNotEmpty()) {
        stringResource(Res.string.vpn_authentication_protocol, pending.protocolName)
    } else {
        stringResource(Res.string.vpn_authentication)
    }

    fun submit(
        snackbar: SnackbarEmitter,
        browserResult: VpnBrowserResultState? = inputState.buildBrowserResult(challenge),
    ) {
        scope.launch {
            submitting = true
            val error = actions.submitAuthChallenge(
                endpointTag = pending.endpointTag,
                challenge = challenge,
                formValues = challenge.form?.let { inputState.values.toMap() },
                browserResult = browserResult,
            )
            submitting = false
            if (error != null) {
                snackbar.show(StringOrRes.Direct(error))
            } else {
                submitted = true
            }
        }
    }

    WindowedDialog(
        onDismissRequest = onDismiss,
        title = dialogTitle,
        windowSize = AuthDialogWindowSize,
        buttons = {
            val snackbar = LocalSnackbarEmitter.current
            val uriHandler = LocalUriHandler.current
            TextButton(stringResource(Res.string.later), onClick = onDismiss)
            if (!submitted) {
                if (challenge.browser != null) {
                    TextButton(stringResource(Res.string.auth_open_url)) {
                        inputState.showBrowser = true
                    }
                }
                val openUrl = challenge.openUrl
                if (!openUrl.isNullOrEmpty()) {
                    TextButton(stringResource(Res.string.auth_open_url)) {
                        runCatching { uriHandler.openUri(openUrl) }
                            .onFailure { snackbar.show(StringOrRes.Direct(it.message ?: it.toString())) }
                    }
                    TextButton(stringResource(Res.string.share_qr_nfc)) {
                        inputState.showQr = true
                    }
                }
                if (challenge.answerable) {
                    Material3TextButton(
                        enabled = editable,
                        onClick = { submit(snackbar) },
                    ) {
                        Text(stringResource(Res.string.auth_submit))
                    }
                }
            }
        },
        content = {
            val snackbar = LocalSnackbarEmitter.current
            VerticalScrollColumn(contentPadding = PaddingValues(horizontal = 24.dp)) {
                if (pending.endpointTag.isNotEmpty()) {
                    Text(
                        text = pending.endpointTag,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                if (submitted) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            stringResource(Res.string.auth_verifying),
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                } else {
                    VpnDeviceCodeRequestButton(pending.endpointTag, challenge, actions, editable) {
                        snackbar.show(StringOrRes.Direct(it))
                    }
                    VpnAuthChallengeContent(
                        challenge = challenge,
                        inputState = inputState,
                        nowEpochSeconds = nowEpochSeconds,
                        enabled = editable,
                    )
                }
            }
            VpnAuthAuxDialogs(
                endpointTag = pending.endpointTag,
                dialogTitle = dialogTitle,
                challenge = challenge,
                inputState = inputState,
                onBrowserResult = { result -> submit(snackbar, browserResult = result) },
                onError = { error -> snackbar.show(StringOrRes.Direct(error)) },
            )
        },
    )
}
