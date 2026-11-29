package fr.husi.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.events.Event
import org.w3c.dom.events.EventTarget

private val LocalBrowserSafeAreaInsets = compositionLocalOf {
    WindowInsets(0, 0, 0, 0)
}
private val LocalNavigationBottomInsetConsumed = compositionLocalOf { false }

@Composable
actual fun navigationBarsAlwaysInsets(): WindowInsets =
    if (LocalNavigationBottomInsetConsumed.current) {
        WindowInsets(0, 0, 0, 0)
    } else {
        safeDrawingInsets().only(WindowInsetsSides.Bottom)
    }

@Composable
actual fun safeDrawingInsets(): WindowInsets = LocalBrowserSafeAreaInsets.current

@Composable
actual fun scaffoldContentWindowInsets(): WindowInsets = safeDrawingInsets()

@Composable
actual fun ConsumeSafeDrawingInsets(
    sides: WindowInsetsSides?,
    content: @Composable () -> Unit,
) {
    val current = LocalBrowserSafeAreaInsets.current
    val consumed = if (sides != null) {
        current.only(sides)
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
 * Observes CSS `--safe-area-inset-*` custom properties and provides them as Compose [WindowInsets].
 */
@Composable
fun ProvideBrowserSafeAreaInsets(content: @Composable () -> Unit) {
    val safeAreaState = remember { mutableStateOf(readBrowserSafeAreaInsets()) }
    DisposableEffect(Unit) {
        val refresh = {
            val updated = readBrowserSafeAreaInsets()
            if (updated != safeAreaState.value) {
                safeAreaState.value = updated
            }
        }
        val listener: (Event) -> Unit = { refresh() }
        refresh()
        window.addEventListener("resize", listener)
        window.addEventListener("orientationchange", listener)
        val viewport = visualViewport
        viewport?.addEventListener("resize", listener)
        onDispose {
            window.removeEventListener("resize", listener)
            window.removeEventListener("orientationchange", listener)
            viewport?.removeEventListener("resize", listener)
        }
    }
    CompositionLocalProvider(
        LocalBrowserSafeAreaInsets provides safeAreaState.value ,
        content = content,
    )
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

internal fun parseCssPixelInset(raw: String): Dp {
    val normalized = raw.trim().lowercase().removeSuffix("px")
    if (normalized.isEmpty()) {
        return 0.dp
    }
    val value = normalized.toFloatOrNull() ?: return 0.dp
    return if (value.isFinite() && value > 0f) {
        value.dp
    } else {
        0.dp
    }
}

internal fun formatHexRgb(color: Color): String {
    return "#${color.toArgb().toHexString().substring(2)}"
}

private fun readBrowserSafeAreaInsets(): WindowInsets {
    val root = document.documentElement ?: return WindowInsets()
    val style = window.getComputedStyle(root)
    return WindowInsets(
        left = parseCssPixelInset(style.getPropertyValue("--safe-area-inset-left")),
        top = parseCssPixelInset(style.getPropertyValue("--safe-area-inset-top")),
        right = parseCssPixelInset(style.getPropertyValue("--safe-area-inset-right")),
        bottom = parseCssPixelInset(style.getPropertyValue("--safe-area-inset-bottom")),
    )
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

private external val visualViewport: EventTarget?
