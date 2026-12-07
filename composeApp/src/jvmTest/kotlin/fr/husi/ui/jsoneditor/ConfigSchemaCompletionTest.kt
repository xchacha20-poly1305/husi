package fr.husi.ui.jsoneditor

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ConfigSchemaCompletionTest {

    private val completer = ConfigSchemaCompleter(
        Json.parseToJsonElement(
            $$"""
            {
              "$ref": "#/$defs/Options",
              "$defs": {
                "Options": {
                  "type": "object",
                  "properties": {
                    "log": {"$ref": "#/$defs/Log"},
                    "outbounds": {"type": "array", "items": {"$ref": "#/$defs/Outbound"}},
                    "endpoints": {"type": "array", "items": {"$ref": "#/$defs/Outbound"}},
                    "dns": {"$ref": "#/$defs/Dns"},
                    "route": {"$ref": "#/$defs/Route"}
                  }
                },
                "Dns": {
                  "type": "object",
                  "properties": {
                    "servers": {"type": "array", "items": {"$ref": "#/$defs/DnsServer"}},
                    "final": {"type": "string", "x-tag-reference": "dns_server"}
                  }
                },
                "DnsServer": {
                  "type": "object",
                  "properties": {
                    "tag": {"type": "string"},
                    "detour": {"type": "string", "x-tag-reference": "outbound"}
                  }
                },
                "Route": {
                  "type": "object",
                  "properties": {
                    "final": {"type": "string", "x-tag-reference": "outbound"},
                    "default_domain_resolver": {"type": "string", "x-tag-reference": "dns_server"},
                    "inbound": {"type": "string", "x-tag-reference": "inbound"},
                    "hybrid": {
                      "anyOf": [
                        {"type": "string", "x-tag-reference": "outbound"},
                        {"enum": ["direct", "block"]}
                      ]
                    }
                  }
                },
                "Log": {
                  "allOf": [
                    {"type": "object", "properties": {"disabled": {"type": "boolean"}}},
                    {"type": "object", "properties": {"level": {"enum": ["debug", "info"]}}}
                  ]
                },
                "Outbound": {
                  "oneOf": [
                    {
                      "allOf": [
                        {"$ref": "#/$defs/OutboundBase"},
                        {"properties": {"type": {"const": "direct"}}}
                      ]
                    },
                    {
                      "allOf": [
                        {"$ref": "#/$defs/OutboundBase"},
                        {"properties": {"type": {"const": "shadowsocks"}, "server": {"type": "string"}}}
                      ]
                    }
                  ]
                },
                "OutboundBase": {
                  "type": "object",
                  "properties": {
                    "tag": {"type": "string"},
                    "detour": {"type": "string", "x-tag-reference": "outbound"},
                    "outbounds": {"type": "array", "items": {"type": "string", "x-tag-reference": "outbound"}}
                  }
                }
              }
            }
            """.trimIndent(),
        ).jsonObject,
    )

    @Test
    fun `empty object does not automatically offer schema properties`() {
        assertEquals(emptyList(), completer.complete("{", 1))
    }

    @Test
    fun `opening a key string follows root ref`() {
        val completions = completer.complete("{\"", 2)

        assertContains(completions.map { it.label }, "log")
        assertContains(completions.map { it.label }, "outbounds")
        assertContains(completions.map { it.label }, "route")
    }

    @Test
    fun `allOf exposes matching nested property`() {
        val text = "{\"log\": {\"l"

        val completion = completer.complete(text, text.length).single()

        assertEquals("level", completion.label)
    }

    @Test
    fun `const values from oneOf branches are offered`() {
        val text = "{\"outbounds\": [{\"type\": \"d"

        val completions = completer.complete(text, text.length)

        assertContains(completions.map { it.label }, "direct")
    }

    @Test
    fun `oneOf and allOf expose properties from every branch`() {
        val text = "{\"outbounds\": [{\"s"

        val completions = completer.complete(text, text.length)

        assertContains(completions.map { it.label }, "server")
    }

    @Test
    fun `const completion replaces an existing closing quote`() {
        val text = "{\"outbounds\": [{\"type\": \"d\"}] }"
        val cursor = text.indexOf("\"d\"") + 2

        val completion = completer.complete(text, cursor).first { it.label == "direct" }

        assertEquals(cursor + 1, completion.replaceEnd)
    }

    @Test
    fun `string value does not offer an empty string while editing`() {
        val text = "{\"outbounds\": [{\"tag\": \"tag"

        assertEquals(emptyList(), completer.complete(text, text.length))
    }

    @Test
    fun `cursor after a completed string is no longer treated as inside it`() {
        val text = "{\"log\"}"
        val cursor = text.indexOf('}')

        assertEquals(emptyList(), completer.complete(text, cursor))
    }

    @Test
    fun `tag references are omitted unless includeTagReferences is enabled`() {
        val text = """{"outbounds": [{"tag": "proxy"}], "route": {"final": """"

        assertEquals(emptyList(), completer.complete(text, text.length))
        assertEquals(emptyList(), completer.complete(text, text.length, includeTagReferences = false))
    }

    @Test
    fun `suggests outbound and endpoint tags for outbound reference fields`() {
        val text = """{"outbounds": [{"tag": "proxy"}], "endpoints": [{"tag": "wg"}], "dns": {"servers": [{"tag": "local"}]}, "route": {"final": """"

        val completions = completer.complete(text, text.length, includeTagReferences = true)

        assertEquals(listOf("proxy", "wg"), completions.map { it.label })
        assertEquals(listOf("outbound", "outbound"), completions.map { it.description })
        assertEquals(listOf("\"proxy\"", "\"wg\""), completions.map { it.replacement })
    }

    @Test
    fun `suggests dns server tags for dns_server reference fields`() {
        val text = """{"outbounds": [{"tag": "proxy"}], "dns": {"servers": [{"tag": "local"}, {"tag": "remote"}], "final": "R"""

        val completions = completer.complete(text, text.length, includeTagReferences = true)

        assertEquals(listOf("remote"), completions.map { it.label })
        assertEquals(listOf("dns_server"), completions.map { it.description })
    }

    @Test
    fun `ignores unsupported x-tag-reference kinds`() {
        val text = """{"outbounds": [{"tag": "proxy"}], "route": {"inbound": """"

        assertEquals(emptyList(), completer.complete(text, text.length, includeTagReferences = true))
    }

    @Test
    fun `excludes enclosing object own tag from self-reference suggestions`() {
        val text = """{"outbounds": [{"tag": "direct"}, {"tag": "proxy", "detour": ""}, {"tag": "group", "outbounds": [""]}], "endpoints": [{"tag": "wg"}]}"""

        val detourCursor = text.indexOf("\"detour\": \"\"") + "\"detour\": \"".length
        val detourCompletions = completer.complete(text, detourCursor, includeTagReferences = true)
        assertEquals(listOf("direct", "group", "wg"), detourCompletions.map { it.label })

        val arrayCursor = text.indexOf("\"outbounds\": [\"\"]") + "\"outbounds\": [\"".length
        val arrayCompletions = completer.complete(text, arrayCursor, includeTagReferences = true)
        assertEquals(listOf("direct", "proxy", "wg"), arrayCompletions.map { it.label })
    }

    @Test
    fun `suggests tag references at empty value positions in objects and arrays`() {
        val objectText = """{"outbounds": [{"tag": "proxy"}], "route": {"final": }}"""
        val objectCursor = objectText.indexOf("}}")
        val objectCompletions = completer.complete(objectText, objectCursor, includeTagReferences = true)
        assertEquals(listOf("proxy", "\"\""), objectCompletions.map { it.label })
        assertEquals(objectCursor, objectCompletions.first().replaceStart)
        assertEquals(objectCursor, objectCompletions.first().replaceEnd)

        val arrayStartText = """{"outbounds": [{"tag": "direct"}, {"tag": "group", "outbounds": []}]}"""
        val arrayStartCursor = arrayStartText.indexOf("[]") + 1
        assertEquals(
            listOf("direct", "\"\""),
            completer.complete(arrayStartText, arrayStartCursor, includeTagReferences = true).map { it.label },
        )

        val arrayAfterCommaText = """{"outbounds": [{"tag": "direct"}, {"tag": "proxy"}, {"tag": "group", "outbounds": ["direct", ]}]}"""
        val arrayAfterCommaCursor = arrayAfterCommaText.indexOf(", ]") + 2
        assertEquals(
            listOf("direct", "proxy", "\"\""),
            completer.complete(arrayAfterCommaText, arrayAfterCommaCursor, includeTagReferences = true).map { it.label },
        )
    }

    @Test
    fun `does not suggest tag references when cursor precedes an existing value token`() {
        val text = """{"outbounds": [{"tag": "proxy"}], "route": {"final": "direct"}}"""
        val cursor = text.indexOf("\"direct\"") - 1

        assertEquals(emptyList(), completer.complete(text, cursor, includeTagReferences = true))
    }

    @Test
    fun `replaces entire string token when completing tag reference in the middle of a string`() {
        val text = """{"outbounds": [{"tag": "proxy"}], "route": {"final": "pr_old"}}"""
        val tokenStart = text.indexOf("\"pr_old\"")
        val tokenEnd = tokenStart + "\"pr_old\"".length
        val cursor = tokenStart + 3

        val completion = completer.complete(text, cursor, includeTagReferences = true).single()

        assertEquals("proxy", completion.label)
        assertEquals(tokenStart, completion.replaceStart)
        assertEquals(tokenEnd, completion.replaceEnd)
    }

    @Test
    fun `decodes escaped prefix and JSON-escapes replacement for tag references`() {
        val text = """{"outbounds": [{"tag": "my \"proxy\""}], "route": {"final": "my \"p"}}"""
        val cursor = text.indexOf("\"my \\\"p\"") + "\"my \\\"p".length

        val completion = completer.complete(text, cursor, includeTagReferences = true).single()

        assertEquals("my \"proxy\"", completion.label)
        assertEquals("\"my \\\"proxy\\\"\"", completion.replacement)
    }

    @Test
    fun `deduplicates tags and places references before schema value completions`() {
        val text = """{"outbounds": [{"tag": "proxy"}, {"tag": "proxy"}, {"tag": "direct"}], "route": {"hybrid": ""}}"""
        val cursor = text.indexOf("\"hybrid\": \"\"") + "\"hybrid\": \"".length

        val completions = completer.complete(text, cursor, includeTagReferences = true)

        assertEquals(listOf("proxy", "direct", "block"), completions.map { it.label })
        assertEquals(listOf("outbound", "outbound", null), completions.map { it.description })
    }

    @Test
    fun `resolves escaped object keys during schema scan`() {
        val text = """{"\u006cog": {"l"""

        val completion = completer.complete(text, text.length).single()

        assertEquals("level", completion.label)
    }
}
