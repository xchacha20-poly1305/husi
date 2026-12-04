package fr.husi.net

import io.github.xchacha20_poly1305.yan.HybridIdentity
import io.github.xchacha20_poly1305.yan.X25519Identity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AgeIdentitiesTest {

    @Test
    fun `inspectAgeIdentities returns Blank, Invalid, or Valid with X25519 flag`() {
        assertEquals(AgeKeyInspection.Blank, inspectAgeIdentities(""))
        assertEquals(AgeKeyInspection.Blank, inspectAgeIdentities("   \n  "))
        assertEquals(AgeKeyInspection.Invalid, inspectAgeIdentities("not-an-age-key"))
        assertTrue(isValidAgeIdentityInput(""))
        assertFalse(isValidAgeIdentityInput("not-an-age-key"))

        val hybridEncoded = HybridIdentity.generate().use { it.encode() }
        val x25519Encoded = X25519Identity.generate().use { it.encode() }

        assertEquals(AgeKeyInspection.Valid(isLegacyX25519 = false), inspectAgeIdentities(hybridEncoded))
        assertEquals(AgeKeyInspection.Valid(isLegacyX25519 = true), inspectAgeIdentities(x25519Encoded))
        assertEquals(
            AgeKeyInspection.Valid(isLegacyX25519 = true),
            inspectAgeIdentities(
                """
                # comment
                $hybridEncoded
                $x25519Encoded
                """.trimIndent(),
            ),
        )
        assertEquals(
            AgeKeyInspection.Invalid,
            inspectAgeIdentities(
                """
                $x25519Encoded
                invalid-line
                """.trimIndent(),
            ),
        )
        assertTrue(isValidAgeIdentityInput(x25519Encoded))
    }

    @Test
    fun `inspectAgeIdentities with singleOnly requires exactly one identity`() {
        assertEquals(AgeKeyInspection.Blank, inspectAgeIdentities("", singleOnly = true))
        assertEquals(AgeKeyInspection.Blank, inspectAgeIdentities("   ", singleOnly = true))
        assertEquals(AgeKeyInspection.Invalid, inspectAgeIdentities("not-an-age-key", singleOnly = true))

        val hybridEncoded = HybridIdentity.generate().use { it.encode() }
        val x25519First = X25519Identity.generate().use { it.encode() }
        val x25519Second = X25519Identity.generate().use { it.encode() }

        assertEquals(
            AgeKeyInspection.Valid(isLegacyX25519 = false),
            inspectAgeIdentities(hybridEncoded, singleOnly = true),
        )
        assertEquals(
            AgeKeyInspection.Valid(isLegacyX25519 = true),
            inspectAgeIdentities(x25519First, singleOnly = true),
        )
        assertEquals(
            AgeKeyInspection.Invalid,
            inspectAgeIdentities("$x25519First\n$x25519Second", singleOnly = true),
        )
        assertEquals(
            AgeKeyInspection.Invalid,
            inspectAgeIdentities("$hybridEncoded\n$x25519First", singleOnly = true),
        )
    }

    @Test
    fun `inspectAgeRecipient parses recipient once and flags legacy X25519`() {
        assertEquals(AgeRecipientInspection.Blank, inspectAgeRecipient(""))
        assertEquals(AgeRecipientInspection.Blank, inspectAgeRecipient("   "))
        assertEquals(AgeRecipientInspection.Invalid, inspectAgeRecipient("not-a-recipient"))

        val hybridExpected = HybridIdentity.generate().use { it.recipient }
        val x25519Expected = X25519Identity.generate().use { it.recipient }

        val hybridResult = assertIs<AgeRecipientInspection.Valid>(inspectAgeRecipient(hybridExpected.encode()))
        assertFalse(hybridResult.isLegacyX25519)
        assertEquals(hybridExpected, hybridResult.recipient)

        val x25519Result = assertIs<AgeRecipientInspection.Valid>(
            inspectAgeRecipient("  ${x25519Expected.encode()}\n"),
        )
        assertTrue(x25519Result.isLegacyX25519)
        assertEquals(x25519Expected, x25519Result.recipient)
    }
}
