package fr.husi.fmt

import fr.husi.fmt.anytls.AnyTLSBean
import fr.husi.fmt.http.HttpBean
import fr.husi.fmt.masque.MASQUEBean
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.isTlsSpoofWrongTTLEffective
import fr.husi.fmt.sstp.SSTPBean
import fr.husi.fmt.trusttunnel.TrustTunnelBean
import fr.husi.fmt.v2ray.VMessBean
import fr.husi.ktx.toJsonMapKxs
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class TlsSpoofWrongTTLTest {
    @Test
    fun `only Android defaults to wrong-ttl`() {
        assertTrue(isTlsSpoofWrongTTLEffective("", isAndroid = true))
        assertFalse(isTlsSpoofWrongTTLEffective("", isAndroid = false))
        for (android in listOf(true, false)) {
            assertTrue(isTlsSpoofWrongTTLEffective("wrong-ttl", isAndroid = android))
            assertFalse(isTlsSpoofWrongTTLEffective("wrong-sequence", isAndroid = android))
        }
    }

    @Test
    fun `TLS profiles preserve TTL and only emit valid active values`() = runBlocking {
        checkProfile(VMessBean().apply { security = "tls" })
        checkProfile(HttpBean().apply { security = "tls" })
        checkProfile(AnyTLSBean())
        checkProfile(MASQUEBean())
        checkProfile(SSTPBean())
        checkProfile(TrustTunnelBean())
    }

    private suspend fun <T> checkProfile(bean: T) where T : AbstractBean, T : TlsSpoofBean {
        bean.tlsSpoof = "spoof.example"
        bean.tlsSpoofMethod = SingBoxConstants.TLS_SPOOF_WRONG_TTL
        for (ttl in listOf(0, 1, 255, 256, -1)) {
            bean.tlsSpoofTTL = ttl
            val json = buildSingBoxOutbound(bean).toJsonMapKxs()
            val tls = assertIs<Map<*, *>>(json["tls"])
            val expected = ttl.takeIf { it in 1..255 }
            assertEquals(expected?.toString(), tls["spoof_ttl"]?.toString())
            val parsed = assertIs<TlsSpoofBean>(parseOutbound(json))
            assertEquals("wrong-ttl", parsed.tlsSpoofMethod)
            assertEquals(expected ?: 0, parsed.tlsSpoofTTL)
        }
        bean.tlsSpoofTTL = 37
        val cloned = assertIs<TlsSpoofBean>(bean.clone())
        assertEquals(37, cloned.tlsSpoofTTL)
        bean.tlsSpoofMethod = SingBoxConstants.TLS_SPOOF_WRONG_SEQUENCE
        val wrongSequenceTls = assertIs<Map<*, *>>(
            buildSingBoxOutbound(bean).toJsonMapKxs()["tls"],
        )
        assertFalse("spoof_ttl" in wrongSequenceTls)
        bean.tlsSpoofMethod = SingBoxConstants.TLS_SPOOF_WRONG_TTL
        bean.tlsSpoof = ""
        val tls = assertIs<Map<*, *>>(buildSingBoxOutbound(bean).toJsonMapKxs()["tls"])
        assertFalse("spoof_method" in tls)
        assertFalse("spoof_ttl" in tls)
    }

    @Test
    fun `profiles saved before spoof TTL keep their trailing fields`() {
        checkLegacy(
            VMessBean(),
            "DwAAADEyNy4wLjAusWYnAACBgQAAAACBdGzzgYGBAIGBgQCBgTUwMG3zAIGBgYGBgYEAAAAAAAQAAABsZWdhY/mB" +
                "gQAAAAAAAAgAAAAAAAAAAA==",
        )
        checkLegacy(
            HttpBean(),
            "BAAAAA8AAAAxMjcuMC4wLrFQAAAAgYGBdGzzgYGBAIGBgQCBgTUwMG3zAIGBgYGBgYEAAAAAgYGBgYEBAAAAAIEE" +
                "AAAAbGVnYWP5gYEAAAAAAAAIAAAAAAAAAAA=",
        )
        checkLegacy(
            AnyTLSBean(),
            "CwAAADEyNy4wLjAusbsBAACBgYGBgQCBMzDzMzDzAAAAAACBNTAwbfMAgYGBgYGBAIGBBAAAAGxlZ2Fj+YGBAAAA" +
                "AAAACAAAAAAAAAAA",
        )
        checkLegacy(
            MASQUEBean(),
            "BAAAADEyNy4wLjAusbsBAACBgYGBAwAAAAABgYGBgYEAAIE1MDBt8wCBgYGBgYEABQAAgQCBgQQAAABsZWdhY/mB" +
                "gQAAAAAAAAgAAAAAAAAAAA==",
        )
        checkLegacy(
            SSTPBean(),
            "AQAAADEyNy4wLjAusbsBAACBAAAAAIGBgYEAgQCBgYGBgYGBgYEAAIE1MDBt84GBAIGBgYGBBAAAAGxlZ2Fj+YGB" +
                "AAAAAAAACAAAAAAAAAAA",
        )
        checkLegacy(
            TrustTunnelBean(),
            "AwAAADEyNy4wLjAusbsBAACBgQAAYmLygYGBgYEAgYEAgYGBgYGBgQQAAABsZWdhY/mBgQAAAAAAAAgAAAAAAAAA" +
                "AA==",
        )
    }

    private fun <T> checkLegacy(bean: T, encoded: String) where T : AbstractBean, T : TlsSpoofBean {
        val restored = BeanConverters.deserialize(bean, Base64.getDecoder().decode(encoded))
        assertEquals("legacy", restored.name)
        assertEquals(0, restored.tlsSpoofTTL)
    }
}
