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
                "OutboundReference": {
                  "anyOf": [
                    {"type": "string", "x-tag-reference": "outbound"},
                    {
                      "type": "object",
                      "properties": {
                        "tag": {"type": "string", "x-tag-reference": "outbound"}
                      },
                      "required": ["tag"]
                    }
                  ]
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
                    "detour": {"$ref": "#/$defs/OutboundReference"}
                  }
                },
                "Route": {
                  "type": "object",
                  "properties": {
                    "final": {"$ref": "#/$defs/OutboundReference"},
                    "rules": {"type": "array", "items": {"$ref": "#/$defs/RouteRule"}},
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
                "RouteRule": {
                  "type": "object",
                  "properties": {
                    "action": {"type": "string"},
                    "outbound": {"$ref": "#/$defs/OutboundReference"}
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
                    "detour": {"$ref": "#/$defs/OutboundReference"},
                    "outbounds": {"type": "array", "items": {"$ref": "#/$defs/OutboundReference"}}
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
        assertEquals(listOf("proxy", "\"\"", "{}"), objectCompletions.map { it.label })
        assertEquals(objectCursor, objectCompletions.first().replaceStart)
        assertEquals(objectCursor, objectCompletions.first().replaceEnd)

        val ruleText = """{"outbounds": [{"tag": "proxy"}], "route": {"rules": [{"action": "route", "outbound": }]}}"""
        val ruleCursor = ruleText.indexOf("}]}")
        assertEquals(
            listOf("proxy", "\"\"", "{}"),
            completer.complete(ruleText, ruleCursor, includeTagReferences = true).map { it.label },
        )

        val detourText = """{"outbounds": [{"tag": "direct"}, {"tag": "proxy", "detour": }]}"""
        val detourCursor = detourText.indexOf("}]}")
        assertEquals(
            listOf("direct", "\"\"", "{}"),
            completer.complete(detourText, detourCursor, includeTagReferences = true).map { it.label },
        )

        val arrayStartText = """{"outbounds": [{"tag": "direct"}, {"tag": "group", "outbounds": []}]}"""
        val arrayStartCursor = arrayStartText.indexOf("[]") + 1
        assertEquals(
            listOf("direct", "\"\"", "{}"),
            completer.complete(arrayStartText, arrayStartCursor, includeTagReferences = true).map { it.label },
        )

        val arrayAfterCommaText = """{"outbounds": [{"tag": "direct"}, {"tag": "proxy"}, {"tag": "group", "outbounds": ["direct", ]}]}"""
        val arrayAfterCommaCursor = arrayAfterCommaText.indexOf(", ]") + 2
        assertEquals(
            listOf("direct", "proxy", "\"\"", "{}"),
            completer.complete(arrayAfterCommaText, arrayAfterCommaCursor, includeTagReferences = true).map { it.label },
        )

        val dnsText = """{"dns": {"servers": [{"tag": "local"}], "final": }}"""
        val dnsCursor = dnsText.indexOf("}}")
        assertEquals(
            listOf("local", "\"\""),
            completer.complete(dnsText, dnsCursor, includeTagReferences = true).map { it.label },
        )
    }

    @Test
    fun `completes object-form outbound reference tag and excludes self-reference`() {
        val text = """{"outbounds": [{"tag": "direct"}, {"tag": "proxy", "detour": {"tag": ""}}, {"tag": "group", "outbounds": [{"tag": ""}]}], "endpoints": [{"tag": "wg"}]}"""

        val detourCursor = text.indexOf("\"detour\": {\"tag\": \"\"}") + "\"detour\": {\"tag\": \"".length
        val detourCompletions = completer.complete(text, detourCursor, includeTagReferences = true)
        assertEquals(listOf("direct", "group", "wg"), detourCompletions.map { it.label })
        assertEquals(listOf("outbound", "outbound", "outbound"), detourCompletions.map { it.description })

        val arrayCursor = text.indexOf("\"outbounds\": [{\"tag\": \"\"}]") + "\"outbounds\": [{\"tag\": \"".length
        val arrayCompletions = completer.complete(text, arrayCursor, includeTagReferences = true)
        assertEquals(listOf("direct", "proxy", "wg"), arrayCompletions.map { it.label })

        val emptyTagValueText = """{"outbounds": [{"tag": "direct"}], "route": {"final": {"tag": }}}"""
        val emptyTagValueCursor = emptyTagValueText.indexOf("}}}")
        assertEquals(
            listOf("direct", "\"\""),
            completer.complete(emptyTagValueText, emptyTagValueCursor, includeTagReferences = true).map { it.label },
        )
    }

    @Test
    fun `suggests tag key when missing in outbound reference object`() {
        val text = """{"endpoints": [{"type": "wireguard", "tag": "wg"}], "route": {"final": {""}}}"""
        val cursor = text.indexOf("\"\"}") + 1

        val completion = completer.complete(text, cursor, includeTagReferences = true).single()

        assertEquals("tag", completion.label)
        assertEquals("\"tag\": \"\"", completion.replacement)
        assertEquals(completion.replacement.length - 1, completion.cursorOffset)
    }

    @Test
    fun `suggests wireguard peer key and omits duplicate keys in outbound reference object`() {
        val text = """{"endpoints": [{"type": "wireguard", "tag": "wg", "peers": [{"tag": "jp"}]}], "route": {"final": {"tag": "wg", ""}}}"""
        val cursor = text.indexOf("\"\"}") + 1

        val completion = completer.complete(text, cursor, includeTagReferences = true).single()

        assertEquals("peer", completion.label)
        assertEquals("\"peer\": \"\"", completion.replacement)
        assertEquals(completion.replacement.length - 1, completion.cursorOffset)

        val beforeTagText = """{"endpoints": [{"type": "wireguard", "tag": "wg"}], "route": {"final": {"", "tag": "wg"}}}"""
        val beforeTagCursor = beforeTagText.indexOf("\"\",") + 1
        assertEquals(
            listOf("peer"),
            completer.complete(beforeTagText, beforeTagCursor, includeTagReferences = true).map { it.label },
        )

        val existingPeerText = """{"endpoints": [{"type": "wireguard", "tag": "wg"}], "route": {"final": {"tag": "wg", "peer": "jp", ""}}}"""
        val existingPeerCursor = existingPeerText.indexOf("\"\"}") + 1
        assertEquals(
            emptyList(),
            completer.complete(existingPeerText, existingPeerCursor, includeTagReferences = true),
        )
    }

    @Test
    fun `suggests wireguard peer tag values in string, empty value, escaped, and late-type endpoints`() {
        val text = """
            {
              "endpoints": [
                {
                  "peers": [
                    {"tag": "jp-tokyo"},
                    {"tag": "us-west"},
                    {"tag": "peer \"1\""}
                  ],
                  "tag": "wg \"main\"",
                  "type": "wireguard"
                }
              ],
              "route": {
                "final": {"tag": "wg \"main\"", "peer": ""},
                "rules": [
                  {"action": "route", "outbound": {"tag": "wg \"main\"", "peer": "J"}},
                  {"action": "route", "outbound": {"tag": "wg \"main\"", "peer": }},
                  {"action": "route", "outbound": {"tag": "wg \"main\"", "peer": "peer \"1"}}
                ]
              }
            }
        """.trimIndent()

        val allCursor = text.indexOf("\"peer\": \"\"") + "\"peer\": \"".length
        val allCompletions = completer.complete(text, allCursor, includeTagReferences = true)
        assertEquals(listOf("jp-tokyo", "us-west", "peer \"1\""), allCompletions.map { it.label })
        assertEquals(listOf("peer", "peer", "peer"), allCompletions.map { it.description })

        val prefixCursor = text.indexOf("\"peer\": \"J\"") + "\"peer\": \"J".length
        assertEquals(
            listOf("jp-tokyo"),
            completer.complete(text, prefixCursor, includeTagReferences = true).map { it.label },
        )

        val emptyCursor = text.indexOf("\"peer\": }") + "\"peer\": ".length
        assertEquals(
            listOf("jp-tokyo", "us-west", "peer \"1\"", "\"\""),
            completer.complete(text, emptyCursor, includeTagReferences = true).map { it.label },
        )

        val escapedCursor = text.indexOf("\"peer \\\"1\"") + "\"peer \\\"1".length
        val escapedCompletion = completer.complete(text, escapedCursor, includeTagReferences = true).single()
        assertEquals("peer \"1\"", escapedCompletion.label)
        assertEquals("\"peer \\\"1\\\"\"", escapedCompletion.replacement)
    }

    @Test
    fun `suggests tailscale exit_node key and omits it once present`() {
        val text = """{"endpoints": [{"type": "tailscale", "tag": "ts"}], "route": {"final": {"tag": "ts", ""}}}"""
        val cursor = text.indexOf("\"\"}") + 1

        val completion = completer.complete(text, cursor, includeTagReferences = true).single()

        assertEquals("exit_node", completion.label)
        assertEquals("\"exit_node\": \"\"", completion.replacement)
        assertEquals(completion.replacement.length - 1, completion.cursorOffset)

        val existingText = """{"endpoints": [{"type": "tailscale", "tag": "ts"}], "route": {"final": {"tag": "ts", "exit_node": "home", ""}}}"""
        val existingCursor = existingText.indexOf("\"\"}") + 1
        assertEquals(
            emptyList(),
            completer.complete(existingText, existingCursor, includeTagReferences = true),
        )
    }

    @Test
    fun `does not suggest peer or exit_node for non-parameterized or unknown outbounds`() {
        val text = """
            {
              "outbounds": [
                {"type": "direct", "tag": "direct"},
                {"type": "shadowsocks", "tag": "ss"}
              ],
              "route": {
                "final": {"tag": "direct", ""},
                "rules": [
                  {"action": "route", "outbound": {"tag": "ss", ""}},
                  {"action": "route", "outbound": {"tag": "missing", ""}}
                ]
              }
            }
        """.trimIndent()

        val directCursor = text.indexOf("\"tag\": \"direct\", \"\"") + "\"tag\": \"direct\", \"".length
        assertEquals(emptyList(), completer.complete(text, directCursor, includeTagReferences = true))

        val ssCursor = text.indexOf("\"tag\": \"ss\", \"\"") + "\"tag\": \"ss\", \"".length
        assertEquals(emptyList(), completer.complete(text, ssCursor, includeTagReferences = true))

        val missingCursor = text.indexOf("\"tag\": \"missing\", \"\"") + "\"tag\": \"missing\", \"".length
        assertEquals(emptyList(), completer.complete(text, missingCursor, includeTagReferences = true))
    }

    @Test
    fun `omits dynamic outbound reference parameters when includeTagReferences is false`() {
        val keyText = """{"endpoints": [{"type": "wireguard", "tag": "wg", "peers": [{"tag": "jp"}]}], "route": {"final": {"tag": "wg", ""}}}"""
        val keyCursor = keyText.indexOf("\"\"}") + 1
        assertEquals(emptyList(), completer.complete(keyText, keyCursor, includeTagReferences = false))

        val valueText = """{"endpoints": [{"type": "wireguard", "tag": "wg", "peers": [{"tag": "jp"}]}], "route": {"final": {"tag": "wg", "peer": ""}}}"""
        val valueCursor = valueText.indexOf("\"peer\": \"\"") + "\"peer\": \"".length
        assertEquals(emptyList(), completer.complete(valueText, valueCursor, includeTagReferences = false))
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
