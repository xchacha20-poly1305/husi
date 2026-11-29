package fr.husi.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun navigationBarsAlwaysInsets(): WindowInsets = WindowInsets(0, 0, 0, 0)

@Composable
actual fun safeDrawingInsets(): WindowInsets = WindowInsets.safeDrawing

@Composable
actual fun scaffoldContentWindowInsets(): WindowInsets = ScaffoldDefaults.contentWindowInsets

@Composable
actual fun ConsumeSafeDrawingInsets(
    sides: WindowInsetsSides?,
    content: @Composable () -> Unit,
) {
    val consumed = if (sides != null) {
        WindowInsets.safeDrawing.only(sides)
    } else {
        WindowInsets(0, 0, 0, 0)
    }
    Box(Modifier.consumeWindowInsets(consumed)) {
        content()
    }
}