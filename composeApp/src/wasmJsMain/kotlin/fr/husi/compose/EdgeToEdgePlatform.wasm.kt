package fr.husi.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.browser.document
import org.w3c.dom.Element

private val LocalNavigationBottomInsetConsumed = compositionLocalOf { false }

@Composable
actual fun navigationBarsAlwaysInsets(): WindowInsets =
    if (LocalNavigationBottomInsetConsumed.current) {
        WindowInsets(0, 0, 0, 0)
    } else {
        WindowInsets.safeDrawing
            .exclude(WindowInsets.ime)
            .only(WindowInsetsSides.Bottom)
    }

@Composable
actual fun ConsumeSafeDrawingInsets(
    sides: WindowInsetsSides?,
    content: @Composable () -> Unit,
) {
    val consumed = if (sides != null) {
        WindowInsets.safeDrawing
            .exclude(WindowInsets.ime)
            .only(sides)
    } else {
        WindowInsets(0, 0, 0, 0)
    }
    val bottomConsumed = LocalNavigationBottomInsetConsumed.current
        || (sides != null && sides.contains(WindowInsetsSides.Bottom))
    CompositionLocalProvider(
        LocalNavigationBottomInsetConsumed provides bottomConsumed,
    ) {
        Box(Modifier.consumeWindowInsets(consumed)) {
            content()
        }
    }
}

private fun WindowInsetsSides.contains(side: WindowInsetsSides): Boolean {
    return (this + side) == this
}

/**
 * Keeps the document `<meta name="theme-color">` aligned with [MaterialTheme.colorScheme.surface].
 */
@Composable
fun SyncBrowserThemeColor() {
    val hexColor = formatHexRgb(MaterialTheme.colorScheme.surface)
    LaunchedEffect(hexColor) {
        updateDocumentThemeColor(hexColor)
    }
}

internal fun formatHexRgb(color: Color): String {
    return "#${color.toArgb().toHexString().substring(2)}"
}

internal fun updateDocumentThemeColor(hexColor: String) {
    val metaTags = document.querySelectorAll("meta[name=\"theme-color\"]")
    if (metaTags.length == 0) {
        val meta = document.createElement("meta")
        meta.setAttribute("name", "theme-color")
        meta.setAttribute("content", hexColor)
        document.head?.appendChild(meta)
        return
    }
    val primary = metaTags.item(0) as? Element
    if (primary != null) {
        // Static media-scoped tags from index.html would override dynamic theme changes otherwise.
        primary.removeAttribute("media")
        primary.setAttribute("content", hexColor)
    }
    for (i in metaTags.length - 1 downTo 1) {
        val extra = metaTags.item(i)
        extra?.parentNode?.removeChild(extra)
    }
}
