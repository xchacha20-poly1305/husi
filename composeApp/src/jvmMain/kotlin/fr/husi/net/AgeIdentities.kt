package fr.husi.net

import io.github.xchacha20_poly1305.yan.Age
import io.github.xchacha20_poly1305.yan.Identity
import io.github.xchacha20_poly1305.yan.KeyFormatException
import io.github.xchacha20_poly1305.yan.Recipient
import io.github.xchacha20_poly1305.yan.X25519Identity
import io.github.xchacha20_poly1305.yan.X25519Recipient
import java.io.Closeable

internal sealed interface AgeKeyInspection {
    data object Blank : AgeKeyInspection
    data object Invalid : AgeKeyInspection
    data class Valid(val isLegacyX25519: Boolean) : AgeKeyInspection
}

internal sealed interface AgeRecipientInspection {
    data object Blank : AgeRecipientInspection
    data object Invalid : AgeRecipientInspection
    data class Valid(
        val recipient: Recipient,
        val isLegacyX25519: Boolean,
    ) : AgeRecipientInspection
}

internal fun isValidAgeIdentityInput(text: String): Boolean =
    inspectAgeIdentities(text) != AgeKeyInspection.Invalid

internal fun inspectAgeIdentities(
    text: String,
    singleOnly: Boolean = false,
): AgeKeyInspection {
    if (text.isBlank()) {
        return AgeKeyInspection.Blank
    }
    return try {
        withAgeIdentities(text) { identities ->
            if (singleOnly && identities.size != 1) {
                AgeKeyInspection.Invalid
            } else {
                AgeKeyInspection.Valid(
                    isLegacyX25519 = identities.any { it is X25519Identity },
                )
            }
        }
    } catch (_: KeyFormatException) {
        AgeKeyInspection.Invalid
    }
}

internal fun inspectAgeRecipient(text: String): AgeRecipientInspection {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) {
        return AgeRecipientInspection.Blank
    }
    return try {
        val recipient = Age.parseRecipient(trimmed)
        AgeRecipientInspection.Valid(
            recipient = recipient,
            isLegacyX25519 = recipient is X25519Recipient,
        )
    } catch (_: KeyFormatException) {
        AgeRecipientInspection.Invalid
    }
}

internal inline fun <T> withAgeIdentities(text: String, use: (List<Identity>) -> T): T {
    val identities = try {
        Age.parseIdentities(text)
    } catch (_: KeyFormatException) {
        throw KeyFormatException("Invalid age identities")
    }
    try {
        return use(identities)
    } finally {
        for (identity in identities) {
            (identity as? Closeable)?.close()
        }
    }
}
