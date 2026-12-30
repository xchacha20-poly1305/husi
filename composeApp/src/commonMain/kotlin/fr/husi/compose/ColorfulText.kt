@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.compose

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import fr.husi.compose.theme.LogColors

private val ansiRegex = Regex("\u001B\\[[;\\d]*m")

private val basicColors = listOf(
    Color.Gray,
    LogColors.red,
    LogColors.green,
    LogColors.yellow,
    LogColors.blue,
    LogColors.purple,
    LogColors.blueLight,
    LogColors.white,
)

@Composable
fun String.ansiEscape(highlightQuery: String? = null): AnnotatedString {
    val ansiParsed = remember(this) { parseAnsi() }

    if (highlightQuery.isNullOrEmpty()) return ansiParsed

    val highlightColor = MaterialTheme.colorScheme.onTertiaryContainer
    val highlightBg = MaterialTheme.colorScheme.tertiaryContainer

    return remember(ansiParsed, highlightQuery, highlightColor, highlightBg) {
        buildAnnotatedString {
            append(ansiParsed)
            val highlightStyle = SpanStyle(color = highlightColor, background = highlightBg)
            val lowerText = ansiParsed.text.lowercase()
            var searchStart = 0
            while (true) {
                val index = lowerText.indexOf(highlightQuery, searchStart)
                if (index < 0) break
                addStyle(highlightStyle, index, index + highlightQuery.length)
                searchStart = index + highlightQuery.length
            }
        }
    }
}

internal fun String.parseAnsi(): AnnotatedString {
    val plainText = replace(ansiRegex, "")
    val matches = ansiRegex.findAll(this).toList()

    if (matches.isEmpty()) {
        return AnnotatedString(plainText)
    }

    return buildAnnotatedString {
        append(plainText)

        var currentStyle: SpanStyle? = null
        var currentStart = 0
        var offset = 0

        matches.forEach { match ->
            val code = match.value
            val codeStart = match.range.first - offset
            val style = parseAnsiCode(code)

            if (style == null) {
                if (currentStyle != null && currentStart < codeStart) {
                    addStyle(currentStyle, currentStart, codeStart)
                }
                currentStyle = null
                currentStart = codeStart
            } else {
                if (currentStyle != null && currentStart < codeStart) {
                    addStyle(currentStyle, currentStart, codeStart)
                }
                currentStyle = style
                currentStart = codeStart
            }

            offset += code.length
        }

        if (currentStyle != null && currentStart < plainText.length) {
            addStyle(currentStyle, currentStart, plainText.length)
        }
    }
}

private fun parseAnsiCode(code: String): SpanStyle? {
    val codes = code.substringAfter('[').substringBefore('m').split(';')

    var color: Color? = null
    var fontWeight: FontWeight? = null
    var fontStyle: FontStyle? = null
    var textDecoration: TextDecoration? = null

    var index = 0
    while (index < codes.size) {
        when (val codeStr = codes[index]) {
            "0" -> return null // Reset
            "1" -> fontWeight = FontWeight.Bold
            "3" -> fontStyle = FontStyle.Italic
            "4" -> textDecoration = TextDecoration.Underline
            "30", "31", "32", "33", "34", "35", "36", "37" -> {
                color = basicColors[codeStr.toInt() - 30]
            }
            "38" -> if (index + 2 < codes.size && codes[index + 1] == "5") {
                codes[index + 2].toUByteOrNull()?.let { color = indexedColor(it.toInt()) }
                index += 2
            }
        }
        index++
    }

    return ifOrNull(color != null || fontWeight != null || fontStyle != null || textDecoration != null) {
        SpanStyle(
            color = color ?: Color.Unspecified,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            textDecoration = textDecoration,
        )
    }
}

private fun indexedColor(index: Int): Color = when (index) {
    in 0..15 -> basicColors[index % 8]
    in 16..231 -> {
        val value = index - 16
        Color(
            red = value / 36 * 51,
            green = value / 6 % 6 * 51,
            blue = value % 6 * 51,
        )
    }
    else -> {
        val gray = 8 + (index - 232) * 10
        Color(red = gray, green = gray, blue = gray)
    }
}

