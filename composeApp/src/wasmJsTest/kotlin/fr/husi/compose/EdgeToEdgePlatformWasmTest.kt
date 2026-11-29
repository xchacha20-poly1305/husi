@file:OptIn(ExperimentalCoroutinesApi::class)

package fr.husi.compose

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class EdgeToEdgePlatformWasmTest {
    private val addedElements = mutableListOf<Element>()

    @AfterTest
    fun cleanUpDom() {
        for (element in addedElements) {
            element.parentNode?.removeChild(element)
        }
        addedElements.clear()
        val remaining = document.querySelectorAll("meta[name=\"theme-color\"]")
        for (index in remaining.length - 1 downTo 0) {
            val node = remaining.item(index)
            node?.parentNode?.removeChild(node)
        }
        (document.documentElement as? HTMLElement)?.style?.apply {
            removeProperty("--safe-area-inset-top")
            removeProperty("--safe-area-inset-right")
            removeProperty("--safe-area-inset-bottom")
            removeProperty("--safe-area-inset-left")
        }
    }

    @Test
    fun `parseCssPixelInset parses px values and rejects invalid inputs`() {
        assertEquals(47.dp, parseCssPixelInset("47px"))
        assertEquals(34.5f.dp, parseCssPixelInset(" 34.5px "))
        assertEquals(59.dp, parseCssPixelInset("59PX"))
        assertEquals(0.dp, parseCssPixelInset("0px"))
        assertEquals(0.dp, parseCssPixelInset(""))
        assertEquals(0.dp, parseCssPixelInset("-8px"))
        assertEquals(0.dp, parseCssPixelInset("NaNpx"))
        assertEquals(0.dp, parseCssPixelInset("env(safe-area-inset-top, 0px)"))
    }

    @Test
    fun `formatHexRgb formats Color as lowercase six-digit hex`() {
        assertEquals("#fef7ff", formatHexRgb(Color(0xFFFEF7FF)))
        assertEquals("#141218", formatHexRgb(Color(0xFF141218)))
        assertEquals("#000102", formatHexRgb(Color(0x80000102)))
        assertEquals("#000000", formatHexRgb(Color.Black))
        assertEquals("#ffffff", formatHexRgb(Color.White))
    }

    @Test
    fun `updateDocumentThemeColor consolidates media-scoped tags into a single active tag`() {
        val head = document.head ?: return
        val light = document.createElement("meta").apply {
            setAttribute("name", "theme-color")
            setAttribute("content", "#fef7ff")
            setAttribute("media", "(prefers-color-scheme: light)")
        }
        val dark = document.createElement("meta").apply {
            setAttribute("name", "theme-color")
            setAttribute("content", "#141218")
            setAttribute("media", "(prefers-color-scheme: dark)")
        }
        head.appendChild(light)
        head.appendChild(dark)
        addedElements += light
        addedElements += dark

        updateDocumentThemeColor("#1b1111")
        val afterFirstUpdate = document.querySelectorAll("meta[name=\"theme-color\"]")
        assertEquals(1, afterFirstUpdate.length)
        val active = afterFirstUpdate.item(0) as Element
        assertFalse(active.hasAttribute("media"))
        assertEquals("#1b1111", active.getAttribute("content"))

        updateDocumentThemeColor("#fff8f7")
        val afterSecondUpdate = document.querySelectorAll("meta[name=\"theme-color\"]")
        assertEquals(1, afterSecondUpdate.length)
        assertEquals("#fff8f7", (afterSecondUpdate.item(0) as Element).getAttribute("content"))
    }

    @Test
    fun `ProvideBrowserSafeAreaInsets updates insets on resize and cleans up on dispose`() = runTest {
        val root = document.documentElement as HTMLElement
        root.style.setProperty("--safe-area-inset-top", "20px")
        root.style.setProperty("--safe-area-inset-right", "0px")
        root.style.setProperty("--safe-area-inset-bottom", "0px")
        root.style.setProperty("--safe-area-inset-left", "0px")

        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + clock)
        val recomposerJob = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(NoOpApplier, recomposer)

        var latestSafeDrawing = WindowInsets(0, 0, 0, 0)
        var latestNavBottom = WindowInsets(0, 0, 0, 0)
        val density = Density(1f)

        fun flushFrame(frameTime: Long) {
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()
            clock.sendFrame(frameTime)
            advanceUntilIdle()
        }

        try {
            composition.setContent {
                ProvideBrowserSafeAreaInsets {
                    latestSafeDrawing = safeDrawingInsets()
                    latestNavBottom = navigationBarsAlwaysInsets()
                }
            }
            flushFrame(1L)

            assertEquals(20, latestSafeDrawing.getTop(density))
            assertEquals(0, latestSafeDrawing.getRight(density, LayoutDirection.Ltr))
            assertEquals(0, latestSafeDrawing.getBottom(density))
            assertEquals(0, latestSafeDrawing.getLeft(density, LayoutDirection.Ltr))
            assertEquals(0, latestNavBottom.getBottom(density))

            root.style.setProperty("--safe-area-inset-top", "59px")
            root.style.setProperty("--safe-area-inset-right", "12px")
            root.style.setProperty("--safe-area-inset-bottom", "34px")
            root.style.setProperty("--safe-area-inset-left", "16px")
            window.dispatchEvent(Event("resize"))
            flushFrame(2L)

            assertEquals(59, latestSafeDrawing.getTop(density))
            assertEquals(12, latestSafeDrawing.getRight(density, LayoutDirection.Ltr))
            assertEquals(34, latestSafeDrawing.getBottom(density))
            assertEquals(16, latestSafeDrawing.getLeft(density, LayoutDirection.Ltr))
            assertEquals(34, latestNavBottom.getBottom(density))

            root.style.setProperty("--safe-area-inset-top", "0px")
            root.style.setProperty("--safe-area-inset-left", "44px")
            root.style.setProperty("--safe-area-inset-right", "44px")
            root.style.setProperty("--safe-area-inset-bottom", "21px")
            window.dispatchEvent(Event("orientationchange"))
            flushFrame(3L)

            assertEquals(0, latestSafeDrawing.getTop(density))
            assertEquals(44, latestSafeDrawing.getLeft(density, LayoutDirection.Ltr))
            assertEquals(44, latestSafeDrawing.getRight(density, LayoutDirection.Ltr))
            assertEquals(21, latestSafeDrawing.getBottom(density))
            assertEquals(21, latestNavBottom.getBottom(density))

            composition.dispose()
            root.style.setProperty("--safe-area-inset-top", "99px")
            window.dispatchEvent(Event("resize"))
            flushFrame(4L)

            assertEquals(0, latestSafeDrawing.getTop(density))
        } finally {
            if (!composition.isDisposed) {
                composition.dispose()
            }
            recomposer.cancel()
            recomposerJob.cancel()
        }
    }
}

private object NoOpApplier : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
}
