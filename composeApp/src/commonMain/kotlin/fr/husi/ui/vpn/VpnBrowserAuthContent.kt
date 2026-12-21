package fr.husi.ui.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.husi.compose.material3.Text
import fr.husi.resources.Res
import fr.husi.resources.auth_browser_callback_hint
import fr.husi.resources.auth_cookie
import fr.husi.resources.auth_final_url
import fr.husi.resources.auth_response_header
import fr.husi.vpn.VpnBrowserMode
import fr.husi.vpn.VpnBrowserRequestState
import org.jetbrains.compose.resources.stringResource

@Composable
fun VpnBrowserAuthContent(
    request: VpnBrowserRequestState,
    finalUrl: String,
    onFinalUrlChange: (String) -> Unit,
    cookies: SnapshotStateMap<String, String>,
    headers: SnapshotStateMap<String, String>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(Res.string.auth_browser_callback_hint))
        when (val mode = request.validatedMode) {
            is VpnBrowserMode.Callback -> {
                if (mode.prefixes.isNotEmpty()) {
                    Text(mode.prefixes.joinToString("\n"))
                }
                OutlinedTextField(
                    value = finalUrl,
                    onValueChange = onFinalUrlChange,
                    label = { Text(stringResource(Res.string.auth_final_url)) },
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            is VpnBrowserMode.Cookie -> {
                if (mode.finalUrl.isNotEmpty()) {
                    OutlinedTextField(
                        value = finalUrl,
                        onValueChange = onFinalUrlChange,
                        label = { Text(stringResource(Res.string.auth_final_url)) },
                        singleLine = true,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                for (name in mode.names) {
                    OutlinedTextField(
                        value = cookies[name].orEmpty(),
                        onValueChange = { cookies[name] = it },
                        label = { Text("${stringResource(Res.string.auth_cookie)}: $name") },
                        singleLine = true,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                for (name in mode.earlyNames) {
                    if (name in mode.names) continue
                    OutlinedTextField(
                        value = cookies[name].orEmpty(),
                        onValueChange = { cookies[name] = it },
                        label = { Text("${stringResource(Res.string.auth_cookie)}: $name") },
                        singleLine = true,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            is VpnBrowserMode.Header -> {
                for (name in (mode.required + mode.alternatives).distinct()) {
                    OutlinedTextField(
                        value = headers[name].orEmpty(),
                        onValueChange = { headers[name] = it },
                        label = { Text("${stringResource(Res.string.auth_response_header)}: $name") },
                        singleLine = true,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            VpnBrowserMode.Invalid -> Unit
        }
    }
}
