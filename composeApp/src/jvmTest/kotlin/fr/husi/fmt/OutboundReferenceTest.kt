package fr.husi.fmt

import fr.husi.database.ProxyEntity
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.fmt.singbox.OutboundReference
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.fmt.tailscale.TailscaleBean
import fr.husi.fmt.wireguard.WireGuardBean
import fr.husi.fmt.wireguard.WireGuardPeer
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.ktx.kxs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class OutboundReferenceTest {

    private val compactJson = Json { explicitNulls = false }

    @Test
    fun `OutboundReference encodes plain string when parameters are null or empty`() {
        assertEquals(
            "\"proxy\"",
            compactJson.encodeToString(OutboundReference.serializer(), OutboundReference("proxy")),
        )
        assertEquals(
            "\"proxy\"",
            compactJson.encodeToString(
                OutboundReference.serializer(),
                OutboundReference("proxy", JsonObject(emptyMap())),
            ),
        )
        assertFalse(OutboundReference("proxy").isParameterized)
        assertFalse(OutboundReference("proxy", JsonObject(emptyMap())).isParameterized)
    }

    @Test
    fun `OutboundReference encodes canonical object with tag protected from parameters`() {
        val ref = OutboundReference(
            tag = "wg",
            parameters = buildJsonObject {
                put("z_key", "last")
                put("tag", "ignored")
                put("a_key", "first")
            },
        )
        assertTrue(ref.isParameterized)
        assertEquals(
            """{"tag":"wg","a_key":"first","z_key":"last"}""",
            compactJson.encodeToString(OutboundReference.serializer(), ref),
        )

        val tagOnly = OutboundReference(
            tag = "wg",
            parameters = buildJsonObject { put("tag", "other") },
        )
        assertFalse(tagOnly.isParameterized)
        assertEquals(
            "\"wg\"",
            compactJson.encodeToString(OutboundReference.serializer(), tagOnly),
        )
    }

    @Test
    fun `OutboundReference decodes plain string and object forms`() {
        val plain = compactJson.decodeFromString(OutboundReference.serializer(), "\"direct\"")
        assertEquals(OutboundReference("direct"), plain)

        val objectOnlyTag = compactJson.decodeFromString(
            OutboundReference.serializer(),
            """{"tag":"direct"}""",
        )
        assertEquals(OutboundReference("direct", null), objectOnlyTag)

        val parameterized = compactJson.decodeFromString(
            OutboundReference.serializer(),
            """{"peer":"jp","tag":"wg"}""",
        )
        assertEquals("wg", parameterized.tag)
        assertEquals(
            buildJsonObject { put("peer", "jp") },
            parameterized.parameters,
        )
    }

    @Test
    fun `OutboundReference rejects object without tag or invalid json types`() {
        assertFailsWith<SerializationException> {
            compactJson.decodeFromString(OutboundReference.serializer(), """{"peer":"jp"}""")
        }
        assertFailsWith<SerializationException> {
            compactJson.decodeFromString(OutboundReference.serializer(), """{"tag":""}""")
        }
        assertFailsWith<SerializationException> {
            compactJson.decodeFromString(OutboundReference.serializer(), "123")
        }
        assertFailsWith<SerializationException> {
            compactJson.decodeFromString(OutboundReference.serializer(), "[]")
        }
    }

    @Test
    fun `OutboundReference integrates with SingBoxOptions serialization`() {
        val rule = SingBoxOptions.Rule_Default().apply {
            action = SingBoxConstants.ACTION_ROUTE
            outbound = OutboundReference.of("wg", OutboundRefParameters(peer = "jp"))
        }
        val encoded = kxs.parseToJsonElement(kxs.encodeToString(rule)).jsonObject
        val outboundObj = encoded["outbound"]!!.jsonObject
        assertEquals("wg", outboundObj["tag"]?.jsonPrimitive?.content)
        assertEquals("jp", outboundObj["peer"]?.jsonPrimitive?.content)

        val plainRule = SingBoxOptions.Rule_Default().apply {
            action = SingBoxConstants.ACTION_ROUTE
            outbound = OutboundReference("direct")
        }
        val plainEncoded = kxs.parseToJsonElement(kxs.encodeToString(plainRule)).jsonObject
        assertEquals("direct", plainEncoded["outbound"]?.jsonPrimitive?.content)
    }

    @Test
    fun `OutboundRefParameters trims whitespace and compares canonically`() {
        val a = OutboundRefParameters(peer = "  jp  ", exitNode = "  us-exit  ")
        val b = OutboundRefParameters(peer = "jp", exitNode = "us-exit")

        assertEquals("jp", a.peer)
        assertEquals("us-exit", a.exitNode)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertEquals("""{"exit_node":"us-exit","peer":"jp"}""", a.toJsonString())
        assertEquals(a, OutboundRefParameters.parse("""{"peer": "jp", "exit_node": "us-exit"}"""))
    }

    @Test
    fun `OutboundRefParameters handles empty and malformed inputs`() {
        assertTrue(OutboundRefParameters.EMPTY.isEmpty())
        assertNull(OutboundRefParameters.EMPTY.toJsonObject())
        assertEquals("", OutboundRefParameters.EMPTY.toJsonString())
        assertEquals(OutboundRefParameters.EMPTY, OutboundRefParameters.parse(""))
        assertEquals(OutboundRefParameters.EMPTY, OutboundRefParameters.parse("   "))
        assertEquals(OutboundRefParameters.EMPTY, OutboundRefParameters.parse("not-json"))
        assertEquals(OutboundRefParameters.EMPTY, OutboundRefParameters.parse("""["array"]"""))
    }

    @Test
    fun `OutboundRefParameters binary serialize and deserialize round trips`() {
        val original = OutboundRefParameters(peer = "tokyo", exitNode = "exit-1")
        val output = BinaryOutput()
        original.serialize(output)
        val restored = OutboundRefParameters.deserialize(BinaryInput(output.toByteArray()))
        assertEquals(original, restored)
    }

    @Test
    fun `OutboundRefParameters effectiveFor, canonicalForDedup, and derivedTag follow sing-box semantics`() {
        val wgEntity = ProxyEntity(id = 1L).putBean(
            WireGuardBean().apply {
                peers = mutableListOf(
                    WireGuardPeer(address = "1.1.1.1", port = 51820, tag = "peer-0"),
                    WireGuardPeer(address = "2.2.2.2", port = 51820, tag = "peer-1"),
                )
            },
        )
        val tsEntity = ProxyEntity(id = 2L).putBean(TailscaleBean())
        val socksEntity = ProxyEntity(id = 3L).putBean(SOCKSBean())

        val both = OutboundRefParameters(peer = "peer-0", exitNode = "exit-a")
        assertEquals(OutboundRefParameters(peer = "peer-0"), both.effectiveFor(wgEntity))
        assertEquals(OutboundRefParameters(exitNode = "exit-a"), both.effectiveFor(tsEntity))
        assertEquals(OutboundRefParameters.EMPTY, both.effectiveFor(socksEntity))

        // Peer index 0 resolves to base endpoint tag in sing-box.
        assertEquals(OutboundRefParameters.EMPTY, both.canonicalForDedup(wgEntity))
        assertEquals("wg", both.derivedTag("wg", wgEntity))

        // Peer index > 0 resolves to base[peer=tag].
        val peer1 = OutboundRefParameters(peer = "peer-1")
        assertEquals(peer1, peer1.canonicalForDedup(wgEntity))
        assertEquals("wg[peer=peer-1]", peer1.derivedTag("wg", wgEntity))

        // Tailscale exit_node resolves to base[exit_node=node].
        val exitRef = OutboundRefParameters(exitNode = "us-node")
        assertEquals(exitRef, exitRef.canonicalForDedup(tsEntity))
        assertEquals("ts[exit_node=us-node]", exitRef.derivedTag("ts", tsEntity))

        // toAnyKxs returns String for plain and Map for parameterized.
        assertEquals("direct", OutboundReference("direct").toAnyKxs())
        assertEquals(
            mapOf("tag" to "wg", "peer" to "peer-1"),
            OutboundReference.of("wg", peer1).toAnyKxs(),
        )
    }
}
