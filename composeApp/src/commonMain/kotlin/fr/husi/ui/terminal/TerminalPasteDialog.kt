package fr.husi.ui.terminal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import fr.husi.compose.TextButton
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.resources.Res
import fr.husi.resources.cancel
import fr.husi.resources.confirm
import fr.husi.resources.terminal_paste_unsafe_message
import fr.husi.resources.terminal_paste_unsafe_title
import fr.husi.resources.warning_amber
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

private const val PASTE_PREVIEW_MAX_LENGTH = 4096
private const val ESCAPE_VISIBLE = '␛'
private const val CARRIAGE_RETURN_VISIBLE = '␍'
private const val ELLIPSIS = "…"

/**
 * Formats clipboard text for safe preview by bounding length and making control sequences visible.
 */
private fun formatTerminalPastePreview(text: String): String {
    val truncated = text.length > PASTE_PREVIEW_MAX_LENGTH
    val slice = if (truncated) text.take(PASTE_PREVIEW_MAX_LENGTH) else text
    val visible = slice
        .replace('\u001b', ESCAPE_VISIBLE)
        .replace('\r', CARRIAGE_RETURN_VISIBLE)
    return if (truncated) visible + ELLIPSIS else visible
}

/**
 * Husi-styled confirmation dialog shown before pasting multi-line or escape-containing text.
 */
@Composable
internal fun TerminalPasteConfirmationDialog(
    text: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(vectorResource(Res.drawable.warning_amber), null) },
        title = { Text(stringResource(Res.string.terminal_paste_unsafe_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.terminal_paste_unsafe_message))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val preview = remember(text) { formatTerminalPastePreview(text) }
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(stringResource(Res.string.confirm), onConfirm)
        },
        dismissButton = {
            TextButton(stringResource(Res.string.cancel), onDismiss)
        },
    )
}
