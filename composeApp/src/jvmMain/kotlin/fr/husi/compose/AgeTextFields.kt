@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.net.AgeKeyInspection
import fr.husi.net.AgeRecipientInspection
import fr.husi.net.inspectAgeIdentities
import fr.husi.net.inspectAgeRecipient
import fr.husi.resources.Res
import fr.husi.resources.age_identity_invalid
import fr.husi.resources.age_x25519_warning
import fr.husi.resources.backup_age_private_key
import fr.husi.resources.backup_age_recipient
import fr.husi.resources.backup_age_recipient_invalid
import fr.husi.resources.backup_age_recipient_optional
import fr.husi.resources.hide
import fr.husi.resources.show
import fr.husi.resources.visibility
import fr.husi.resources.visibility_off
import fr.husi.resources.warning_amber
import io.github.xchacha20_poly1305.yan.Recipient
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
private fun AgeKeySupportingText(
    errorText: String? = null,
    showLegacyX25519Warning: Boolean = false,
    hintText: String? = null,
) {
    when {
        errorText != null -> Text(errorText)
        showLegacyX25519Warning -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.warning_amber),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(Res.string.age_x25519_warning),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        hintText != null -> Text(hintText)
    }
}

@Composable
internal fun AgeIdentitiesTextField(
    state: TextFieldState,
    onOk: () -> Unit,
    modifier: Modifier = Modifier,
    maxLines: Int = 8,
) {
    val inspection by remember(state) {
        derivedStateOf { inspectAgeIdentities(state.text.toString(), singleOnly = false) }
    }
    val isInvalid = inspection == AgeKeyInspection.Invalid
    val showWarning = (inspection as? AgeKeyInspection.Valid)?.isLegacyX25519 == true

    OutlinedTextField(
        state = state,
        modifier = modifier.fillMaxWidth(),
        onKeyboardAction = { onOk() },
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        isError = isInvalid,
        supportingText = ifOrNull(isInvalid || showWarning) {
            {
                AgeKeySupportingText(
                    errorText = ifOrNull(isInvalid) {
                        stringResource(Res.string.age_identity_invalid)
                    },
                    showLegacyX25519Warning = showWarning,
                )
            }
        },
    )
}

@Stable
internal class AgeRecipientFieldState(
    val textFieldState: TextFieldState,
) {
    val inspection: AgeRecipientInspection by derivedStateOf {
        inspectAgeRecipient(textFieldState.text.toString())
    }
    val isNotBlank: Boolean by derivedStateOf {
        textFieldState.text.isNotBlank()
    }
    var showInvalidError by mutableStateOf(false)

    fun resolveOrMarkInvalid(onValid: (Recipient?) -> Unit) {
        when (val current = inspection) {
            AgeRecipientInspection.Blank -> onValid(null)
            AgeRecipientInspection.Invalid -> showInvalidError = true
            is AgeRecipientInspection.Valid -> onValid(current.recipient)
        }
    }
}

@Composable
internal fun rememberAgeRecipientFieldState(): AgeRecipientFieldState {
    val textFieldState = rememberTextFieldState()
    return remember(textFieldState) {
        AgeRecipientFieldState(textFieldState)
    }
}

@Composable
internal fun AgeRecipientTextField(
    state: AgeRecipientFieldState,
    modifier: Modifier = Modifier,
    onOk: (() -> Unit)? = null,
) {
    val currentText = state.textFieldState.text.toString()
    LaunchedEffect(currentText) {
        state.showInvalidError = false
    }
    val showWarning = (state.inspection as? AgeRecipientInspection.Valid)?.isLegacyX25519 == true

    OutlinedTextField(
        state = state.textFieldState,
        modifier = modifier.fillMaxWidth(),
        label = { Text(stringResource(Res.string.backup_age_recipient)) },
        supportingText = {
            AgeKeySupportingText(
                errorText = ifOrNull(state.showInvalidError) {
                    stringResource(Res.string.backup_age_recipient_invalid)
                },
                showLegacyX25519Warning = showWarning,
                hintText = stringResource(Res.string.backup_age_recipient_optional),
            )
        },
        isError = state.showInvalidError,
        lineLimits = TextFieldLineLimits.SingleLine,
        onKeyboardAction = onOk?.let { action ->
            KeyboardActionHandler { action() }
        },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
    )
}

@Composable
internal fun AgeSecretKeyTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    error: StringResource? = null,
    enabled: Boolean = true,
    onOk: (() -> Unit)? = null,
) {
    var identityVisible by remember { mutableStateOf(false) }
    val inspection by remember(state) {
        derivedStateOf { inspectAgeIdentities(state.text.toString(), singleOnly = true) }
    }
    val showWarning = (inspection as? AgeKeyInspection.Valid)?.isLegacyX25519 == true

    OutlinedSecureTextField(
        state = state,
        modifier = modifier.fillMaxWidth(),
        label = { Text(stringResource(Res.string.backup_age_private_key)) },
        supportingText = ifOrNull(error != null || showWarning) {
            {
                AgeKeySupportingText(
                    errorText = error?.let { stringResource(it) },
                    showLegacyX25519Warning = showWarning,
                )
            }
        },
        isError = error != null,
        enabled = enabled,
        textObfuscationMode = if (identityVisible) {
            TextObfuscationMode.Visible
        } else {
            TextObfuscationMode.System
        },
        trailingIcon = {
            SimpleIconButton(
                imageVector = vectorResource(
                    if (identityVisible) {
                        Res.drawable.visibility_off
                    } else {
                        Res.drawable.visibility
                    },
                ),
                contentDescription = stringResource(
                    if (identityVisible) {
                        Res.string.hide
                    } else {
                        Res.string.show
                    },
                ),
                enabled = enabled,
                onClick = { identityVisible = !identityVisible },
            )
        },
        onKeyboardAction = onOk?.let { action ->
            KeyboardActionHandler { action() }
        },
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
        ),
    )
}
