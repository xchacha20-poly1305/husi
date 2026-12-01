package fr.husi.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun navigationBarsAlwaysInsets(): WindowInsets =
    WindowInsets.navigationBarsIgnoringVisibility

@Composable
actual fun ConsumeSafeDrawingInsets(
    sides: WindowInsetsSides?,
    content: @Composable () -> Unit,
) {
    val consumed = if (sides != null) {
        WindowInsets.safeDrawing.exclude(WindowInsets.ime).only(sides)
    } else {
        WindowInsets(0, 0, 0, 0)
    }
    Box(Modifier.consumeWindowInsets(consumed)) {
        content()
    }
}
