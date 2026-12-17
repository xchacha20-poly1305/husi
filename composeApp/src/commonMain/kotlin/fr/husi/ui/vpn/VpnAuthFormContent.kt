package fr.husi.ui.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.husi.compose.DropDownSelector
import fr.husi.compose.material3.Text
import fr.husi.vpn.VPN_FIELD_KIND_PASSWORD
import fr.husi.vpn.VPN_FIELD_KIND_SELECT
import fr.husi.vpn.VpnAuthFormChoice
import fr.husi.vpn.VpnAuthFormField
import fr.husi.vpn.VpnAuthFormState

fun initialAuthFormValues(form: VpnAuthFormState): Map<String, String> {
    return form.fields.associate { field ->
        field.submissionKey to initialFieldValue(field)
    }
}

private fun initialFieldValue(field: VpnAuthFormField): String {
    if (field.kind != VPN_FIELD_KIND_SELECT) return field.value
    if (field.options.any { it.value == field.value }) return field.value
    return field.options.firstOrNull()?.value.orEmpty()
}

@Composable
fun VpnAuthFormContent(
    form: VpnAuthFormState,
    values: SnapshotStateMap<String, String>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (field in form.fields) {
            AuthFieldInput(
                field = field,
                value = values[field.submissionKey].orEmpty(),
                onValueChange = { values[field.submissionKey] = it },
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun AuthFieldInput(
    field: VpnAuthFormField,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
) {
    val label = field.label.ifEmpty { field.name }
    when (field.kind) {
        VPN_FIELD_KIND_SELECT -> {
            val selected = remember(field, value) {
                field.options.firstOrNull { it.value == value }
                    ?: VpnAuthFormChoice(value = value, label = value)
            }
            DropDownSelector(
                label = { Text(label) },
                value = selected,
                values = field.options,
                onValueChange = { onValueChange(it.value) },
                displayValue = { it.label.ifEmpty { it.value } },
            )
        }

        VPN_FIELD_KIND_PASSWORD -> {
            val state = rememberTextFieldState(initialText = value)
            val currentValue by rememberUpdatedState(value)
            val currentOnValueChange by rememberUpdatedState(onValueChange)
            LaunchedEffect(state) {
                snapshotFlow { state.text.toString() }.collect { text ->
                    if (text != currentValue) {
                        currentOnValueChange(text)
                    }
                }
            }
            LaunchedEffect(value) {
                if (state.text.toString() != value) {
                    state.setTextAndPlaceCursorAtEnd(value)
                }
            }
            OutlinedSecureTextField(
                state = state,
                label = { Text(label) },
                enabled = enabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        else -> OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
