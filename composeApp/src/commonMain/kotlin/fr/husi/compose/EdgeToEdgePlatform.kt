package fr.husi.compose

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.runtime.Composable

@Composable
expect fun navigationBarsAlwaysInsets(): WindowInsets

@Composable
expect fun safeDrawingInsets(): WindowInsets

@Composable
expect fun scaffoldContentWindowInsets(): WindowInsets

@Composable
expect fun ConsumeSafeDrawingInsets(
    sides: WindowInsetsSides?,
    content: @Composable () -> Unit,
)
