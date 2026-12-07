package fr.husi.ui.jsoneditor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ConfigJsonDocumentTest {

    @Test
    fun `lexer recognizes every JSON token type`() {
        val text = """{"key":"value","number":-1.5e+2,"enabled":true,"missing":null}"""

        val tokens = ConfigJsonDocument.parse(text).tokens

        assertEquals(
            setOf(
                ConfigJsonTokenType.OBJECT_KEY,
                ConfigJsonTokenType.STRING,
                ConfigJsonTokenType.NUMBER,
                ConfigJsonTokenType.BOOLEAN,
                ConfigJsonTokenType.NULL,
                ConfigJsonTokenType.PUNCTUATION,
            ),
            tokens.mapTo(mutableSetOf()) { it.type },
        )
    }

    @Test
    fun `lexer keeps escaped quote inside a string`() {
        val text = """{"key":"escaped \" quote"}"""

        val strings = ConfigJsonDocument.parse(text).tokens.filter { it.type.isStringLiteral }

        assertEquals(listOf("\"key\"", "\"escaped \\\" quote\""), strings.map { text.substring(it.start, it.end) })
    }

    @Test
    fun `lexer tells an object key from a string value`() {
        val text = """{"key" : "value", "array": ["item"]}"""

        val strings = ConfigJsonDocument.parse(text).tokens.filter { it.type.isStringLiteral }

        assertEquals(
            listOf(
                ConfigJsonTokenType.OBJECT_KEY,
                ConfigJsonTokenType.STRING,
                ConfigJsonTokenType.OBJECT_KEY,
                ConfigJsonTokenType.STRING,
            ),
            strings.map { it.type },
        )
    }

    @Test
    fun `lexer reports whether a string has its closing quote`() {
        val text = """{"key":"escaped \""""

        val tokens = ConfigJsonDocument.parse(text).tokens

        assertEquals(true, tokens.first { it.type == ConfigJsonTokenType.OBJECT_KEY }.isTerminated)
        assertEquals(false, tokens.last().isTerminated)
    }

    @Test
    fun `lexer highlights an unfinished string while editing`() {
        val text = """{"key":"unfinished"""

        val token = ConfigJsonDocument.parse(text).tokens.last()

        assertEquals(ConfigJsonTokenType.STRING, token.type)
        assertEquals(text.length, token.end)
    }

    @Test
    fun `unknown bare value is marked invalid`() {
        val document = ConfigJsonDocument.parse("""{"key":unknown}""")

        assertEquals(ConfigJsonTokenType.INVALID, document.tokens.first { it.type == ConfigJsonTokenType.INVALID }.type)
    }

    @Test
    fun `engine reuses the document for highlighting and completion`() {
        val engine = ConfigJsonEngine()

        assertSame(engine.document("{}"), engine.document("{}"))
    }

    @Test
    fun `lexer stops an unclosed string at newline`() {
        val lfText = "{\"key\":\"unfinished\n\"next\":\"value\"}"
        val lfDocument = ConfigJsonDocument.parse(lfText)
        val lfStrings = lfDocument.tokens.filter { it.type.isStringLiteral }

        assertEquals(
            listOf("\"key\"", "\"unfinished", "\"next\"", "\"value\""),
            lfStrings.map { lfText.substring(it.start, it.end) },
        )
        assertTrue(lfStrings[0].isTerminated)
        assertFalse(lfStrings[1].isTerminated)
        assertEquals(ConfigJsonTokenType.OBJECT_KEY, lfStrings[2].type)
        assertTrue(lfStrings[2].isTerminated)
        assertEquals(ConfigJsonTokenType.STRING, lfStrings[3].type)
        assertTrue(lfStrings[3].isTerminated)

        val crlfText = "{\"key\":\"unfinished\r\n\"next\":1}"
        val crlfDocument = ConfigJsonDocument.parse(crlfText)
        val crlfUnfinished = crlfDocument.tokens.first { it.type == ConfigJsonTokenType.STRING }
        assertEquals("\"unfinished", crlfText.substring(crlfUnfinished.start, crlfUnfinished.end))
        assertFalse(crlfUnfinished.isTerminated)
        assertTrue(crlfDocument.tokens.any { it.type == ConfigJsonTokenType.NUMBER })
    }

    @Test
    fun `stringValue decodes escapes and rejects non-string or unterminated tokens`() {
        val text = "{\"\\u006bey\":\"line1\\n\\\"quoted\\\"\",\"num\":1,\"bad\":\"\\x\",\"open\":\"abc"
        val document = ConfigJsonDocument.parse(text)

        val keyToken = document.tokens.first { it.type == ConfigJsonTokenType.OBJECT_KEY }
        val valueToken = document.tokens.first { it.type == ConfigJsonTokenType.STRING }
        val numberToken = document.tokens.first { it.type == ConfigJsonTokenType.NUMBER }
        val badEscapeToken = document.tokens.first {
            it.type == ConfigJsonTokenType.STRING && text.substring(it.start, it.end) == "\"\\x\""
        }
        val openToken = document.tokens.last()

        assertEquals("key", document.stringValue(keyToken))
        assertEquals("line1\n\"quoted\"", document.stringValue(valueToken))
        assertNull(document.stringValue(numberToken))
        assertNull(document.stringValue(badEscapeToken))
        assertNull(document.stringValue(openToken))
    }

    @Test
    fun `decodeJsonString rejects non-string literals and malformed escapes`() {
        assertEquals("hello", decodeJsonString("\"hello\""))
        assertNull(decodeJsonString("123"))
        assertNull(decodeJsonString("true"))
        assertNull(decodeJsonString("null"))
        assertNull(decodeJsonString("\"\\q\""))
        assertNull(decodeJsonString("not-json"))
    }
}
