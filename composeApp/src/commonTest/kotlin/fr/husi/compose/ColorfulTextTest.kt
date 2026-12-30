package fr.husi.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import fr.husi.compose.theme.LogColors
import kotlin.test.Test
import kotlin.test.assertEquals

class ColorfulTextTest {

    @Test
    fun `parseAnsi parses basic foreground colors`() {
        val result = "\u001B[30mgray\u001B[31mred\u001B[36mcyan\u001B[0mplain".parseAnsi()

        assertEquals("grayredcyanplain", result.text)
        assertEquals(3, result.spanStyles.size)
        assertEquals(Color.Gray, result.spanStyles[0].item.color)
        assertEquals(0..4, result.spanStyles[0].start..result.spanStyles[0].end)
        assertEquals(LogColors.red, result.spanStyles[1].item.color)
        assertEquals(4..7, result.spanStyles[1].start..result.spanStyles[1].end)
        assertEquals(LogColors.blueLight, result.spanStyles[2].item.color)
        assertEquals(7..11, result.spanStyles[2].start..result.spanStyles[2].end)
    }

    @Test
    fun `parseAnsi parses 256-color indexed sequences`() {
        // 0 -> basicColors[0] (Color.Gray), must not be treated as SGR 0 reset
        // 196 -> 6x6x6 cube (196 - 16 = 180 -> r=5*51=255, g=0, b=0)
        // 244 -> grayscale (8 + (244 - 232) * 10 = 128)
        val result = "\u001B[38;5;0mzero\u001B[38;5;196mred\u001B[38;5;244mgray\u001B[0m".parseAnsi()

        assertEquals("zeroredgray", result.text)
        assertEquals(3, result.spanStyles.size)
        assertEquals(Color.Gray, result.spanStyles[0].item.color)
        assertEquals(Color(red = 255, green = 0, blue = 0), result.spanStyles[1].item.color)
        assertEquals(Color(red = 128, green = 128, blue = 128), result.spanStyles[2].item.color)
    }

    @Test
    fun `parseAnsi combines 256-color with text styles`() {
        val result = "\u001B[1;38;5;208;4mstyled\u001B[0m".parseAnsi()

        assertEquals("styled", result.text)
        assertEquals(1, result.spanStyles.size)
        val style = result.spanStyles.single().item
        // 208 - 16 = 192 -> r=5*51=255, g=2*51=102, b=0
        assertEquals(Color(red = 255, green = 102, blue = 0), style.color)
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(TextDecoration.Underline, style.textDecoration)
    }

    @Test
    fun `parseAnsi ignores malformed or out-of-range 256-color sequences`() {
        val result = "\u001B[38;5;999moob\u001B[38;5mtruncated\u001B[0m".parseAnsi()

        assertEquals("oobtruncated", result.text)
        assertEquals(0, result.spanStyles.size)
    }
}
