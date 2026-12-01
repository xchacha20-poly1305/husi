package fr.husi.compose

import androidx.compose.ui.graphics.Color
import kotlinx.browser.document
import org.w3c.dom.Element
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
}
