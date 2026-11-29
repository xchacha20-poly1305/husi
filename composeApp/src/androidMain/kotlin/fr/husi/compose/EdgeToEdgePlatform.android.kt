package fr.husi.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@OptIn(ExperimentalLayoutApi::class)
@Composable
actual fun navigationBarsAlwaysInsets(): WindowInsets =
    WindowInsets.navigationBarsIgnoringVisibility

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
        WindowInsets.safeDrawing.exclude(WindowInsets.ime).only(sides)
    } else {
        WindowInsets(0, 0, 0, 0)
    }
    Box(Modifier.consumeWindowInsets(consumed)) {
        content()
    }
}