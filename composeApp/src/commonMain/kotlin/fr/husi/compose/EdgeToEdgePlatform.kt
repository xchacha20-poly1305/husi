package fr.husi.compose

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable

@Composable
expect fun navigationBarsAlwaysInsets(): WindowInsets

@Composable
fun safeDrawingInsets(): WindowInsets = WindowInsets.safeDrawing

@Composable
fun scaffoldContentWindowInsets(): WindowInsets = ScaffoldDefaults.contentWindowInsets

@Composable
expect fun ConsumeSafeDrawingInsets(
    sides: WindowInsetsSides?,
    content: @Composable () -> Unit,
)
