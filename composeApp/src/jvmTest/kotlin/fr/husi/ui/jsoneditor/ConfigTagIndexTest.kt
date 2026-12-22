package fr.husi.ui.jsoneditor

import kotlin.test.Test
import kotlin.test.assertEquals

class ConfigTagIndexTest {

    @Test
    fun `indexes tags from outbounds, endpoints, and dns servers`() {
        val text = """
            {
              "outbounds": [
                {"type": "direct", "tag": "direct"},
                {"type": "shadowsocks", "tag": "proxy"}
              ],
              "endpoints": [
                {"type": "wireguard", "tag": "wg"}
              ],
              "dns": {
                "servers": [
                  {"type": "udp", "tag": "local"},
                  {"type": "https", "tag": "remote"}
                ]
              }
            }
        """.trimIndent()

        val document = ConfigJsonDocument.parse(text)

        assertEquals(
            mapOf(
                text.indexOf("""{"type": "direct"""") to ConfigTag("outbound", "direct"),
                text.indexOf("""{"type": "shadowsocks"""") to ConfigTag("outbound", "proxy"),
                text.indexOf("""{"type": "wireguard"""") to ConfigTag("outbound", "wg"),
                text.indexOf("""{"type": "udp"""") to ConfigTag("dns_server", "local"),
                text.indexOf("""{"type": "https"""") to ConfigTag("dns_server", "remote"),
            ),
            document.tags,
        )
    }

    @Test
    fun `ignores tags outside outbound, endpoint, and dns server items`() {
        val text = """
            {
              "tag": "root-tag",
              "inbounds": [
                {"type": "mixed", "tag": "mixed-in"}
              ],
              "outbounds": [
                {
                  "type": "direct",
                  "nested": {"tag": "nested-tag"},
                  "tag": "direct"
                }
              ],
              "dns": {
                "tag": "dns-root-tag",
                "rules": [
                  {"tag": "dns-rule-tag"}
                ],
                "servers": [
                  {
                    "type": "udp",
                    "nested": {"tag": "nested-dns-tag"},
                    "tag": "local"
                  }
                ]
              }
            }
        """.trimIndent()

        val document = ConfigJsonDocument.parse(text)

        assertEquals(
            listOf(
                ConfigTag("outbound", "direct"),
                ConfigTag("dns_server", "local"),
            ),
            document.tags.values.toList(),
        )
    }

    @Test
    fun `last tag wins and empty or invalid tag clears earlier tag in same object`() {
        val text = """
            {
              "outbounds": [
                {"tag": "first", "tag": "second"},
                {"tag": "cleared-empty", "tag": ""},
                {"tag": "cleared-null", "tag": null},
                {"tag": "cleared-number", "tag": 42},
                {"tag": "cleared-unterminated", "tag": "unfinished
                }
              ]
            }
        """.trimIndent()

        val document = ConfigJsonDocument.parse(text)

        assertEquals(
            listOf(ConfigTag("outbound", "second")),
            document.tags.values.toList(),
        )
    }

    @Test
    fun `decodes escaped tag key and value`() {
        val text = """
            {
              "outbounds": [
                {"\u0074ag": "my \"proxy\" \\ 1"}
              ]
            }
        """.trimIndent()

        val document = ConfigJsonDocument.parse(text)

        assertEquals(
            listOf(ConfigTag("outbound", "my \"proxy\" \\ 1")),
            document.tags.values.toList(),
        )
    }

    @Test
    fun `ignores mismatched containers and non-object roots`() {
        val nonObjectRoot = ConfigJsonDocument.parse("""[{"outbounds": [{"tag": "x"}]}]""")
        assertEquals(emptyMap(), nonObjectRoot.tags)

        val mismatchedContainers = ConfigJsonDocument.parse(
            """
            {
              "outbounds": {"tag": "not-an-array"},
              "dns": [{"servers": [{"tag": "not-an-object"}]}]
            }
            """.trimIndent(),
        )
        assertEquals(emptyMap(), mismatchedContainers.tags)

        val strayClosingBracket = ConfigJsonDocument.parse(
            """
            {
              "outbounds": [
                {
                  "bad": ],
                  "tag": "still-indexed"
                }
              ]
            }
            """.trimIndent(),
        )
        assertEquals(
            listOf(ConfigTag("outbound", "still-indexed")),
            strayClosingBracket.tags.values.toList(),
        )
    }

    @Test
    fun `records outbound types and wireguard peer tags regardless of field order`() {
        val text = """
            {
              "endpoints": [
                {
                  "type": "wireguard",
                  "tag": "wg-before",
                  "peers": [
                    {"tag": "jp"},
                    {"tag": "us", "tag": "us-east"},
                    {"tag": "cleared", "tag": ""},
                    {"tag": "cleared-null", "tag": null},
                    {"tag": "jp"},
                    {"\u0074ag": "eu \"1\""}
                  ]
                },
                {
                  "peers": [
                    {"tag": "sg"},
                    {"nested": {"tag": "ignored-nested-peer-tag"}}
                  ],
                  "tag": "wg-after",
                  "type": "wireguard"
                },
                {
                  "type": "tailscale",
                  "tag": "ts"
                }
              ],
              "outbounds": [
                {
                  "type": "direct",
                  "tag": "direct",
                  "peers": [{"tag": "not-wireguard"}]
                }
              ]
            }
        """.trimIndent()

        val document = ConfigJsonDocument.parse(text)

        assertEquals(
            mapOf(
                "wg-before" to ConfigOutboundInfo(
                    type = "wireguard",
                    peerTags = listOf("jp", "us-east", "eu \"1\""),
                ),
                "wg-after" to ConfigOutboundInfo(
                    type = "wireguard",
                    peerTags = listOf("sg"),
                ),
                "ts" to ConfigOutboundInfo(type = "tailscale", peerTags = emptyList()),
                "direct" to ConfigOutboundInfo(type = "direct", peerTags = emptyList()),
            ),
            document.outboundsByTag,
        )
    }

    @Test
    fun `nested outbound reference objects never pollute tag index`() {
        val text = """
            {
              "endpoints": [
                {
                  "type": "wireguard",
                  "tag": "wg",
                  "peers": [{"tag": "jp"}]
                }
              ],
              "outbounds": [
                {
                  "type": "shadowsocks",
                  "tag": "proxy",
                  "detour": {"tag": "wg", "peer": "jp"}
                },
                {
                  "type": "selector",
                  "tag": "group",
                  "outbounds": [
                    {"tag": "wg", "peer": "jp"},
                    "proxy"
                  ]
                }
              ],
              "route": {
                "final": {"tag": "wg", "peer": "jp"},
                "rules": [
                  {
                    "action": "route",
                    "outbound": {"tag": "wg", "peer": "jp"}
                  }
                ]
              }
            }
        """.trimIndent()

        val document = ConfigJsonDocument.parse(text)

        assertEquals(
            listOf(
                ConfigTag("outbound", "wg"),
                ConfigTag("outbound", "proxy"),
                ConfigTag("outbound", "group"),
            ),
            document.tags.values.toList(),
        )
        assertEquals(setOf("wg", "proxy", "group"), document.outboundsByTag.keys)
    }

    @Test
    fun `non-array peers value clears earlier peer tags`() {
        val text = """
            {
              "endpoints": [
                {
                  "type": "wireguard",
                  "tag": "wg-null",
                  "peers": [{"tag": "old"}],
                  "peers": null
                },
                {
                  "type": "wireguard",
                  "tag": "wg-obj",
                  "peers": [{"tag": "old"}],
                  "peers": {"tag": "not-array"}
                }
              ]
            }
        """.trimIndent()

        val document = ConfigJsonDocument.parse(text)

        assertEquals(emptyList(), document.outboundsByTag["wg-null"]?.peerTags)
        assertEquals(emptyList(), document.outboundsByTag["wg-obj"]?.peerTags)
    }
}
