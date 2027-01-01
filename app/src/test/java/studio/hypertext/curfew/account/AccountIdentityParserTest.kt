package studio.hypertext.curfew.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.io.encoding.Base64

/**
 * Verifies JVM display identity resolution across `id_token`, `access_token`, `sub` fallback,
 * and malformed or oversized payloads.
 */
class AccountIdentityParserTest {
    @Test
    fun prefersEmailFromIdTokenOverAccessToken() {
        val idToken = jwtWithPayload("""{"sub":"user-123456789","email":"owner@thecurfew.app","name":"Willie"}""")
        val accessToken = jwtWithPayload("""{"sub":"user-123456789","email":"other@example.com"}""")

        val identity =
            AccountIdentityParser.resolve(
                idToken = idToken,
                accessToken = accessToken,
                defaultLabel = "Curfew Account",
                subjectLabel = { "Curfew Account ($it)" },
            )

        assertEquals("user-123456789", identity.subject)
        assertEquals("owner@thecurfew.app", identity.displayName)
    }

    @Test
    fun fallsBackFromPreferredUsernameToNameThenShortSubjectThenDefault() {
        val usernameOnly = jwtWithPayload("""{"sub":"sub-abcdef1234","preferred_username":"curfew-user"}""")
        assertEquals(
            "curfew-user",
            AccountIdentityParser.resolve(null, usernameOnly, "Curfew Account") { "Curfew Account ($it)" }.displayName,
        )

        val subjectOnly = jwtWithPayload("""{"sub":"sub-abcdef1234"}""")
        assertEquals(
            "Curfew Account (sub-abcd)",
            AccountIdentityParser.resolve(null, subjectOnly, "Curfew Account") { "Curfew Account ($it)" }.displayName,
        )

        val none = AccountIdentityParser.resolve(null, "opaque-token", "Curfew Account") { "Curfew Account ($it)" }
        assertNull(none.subject)
        assertEquals("Curfew Account", none.displayName)
    }

    @Test
    fun rejectsMalformedOrOversizedPayloadsWithoutThrowing() {
        val hugePayload =
            Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(ByteArray(20_000) { 'a'.code.toByte() })
        val oversizedJwt = "eyJhbGciOiJFUzI1NiJ9.$hugePayload.sig"

        val parsed =
            AccountIdentityParser.resolve(
                idToken = "not.a!valid*jwt",
                accessToken = oversizedJwt,
                defaultLabel = "Curfew Account",
                subjectLabel = { "Curfew Account ($it)" },
            )

        assertNull(parsed.subject)
        assertEquals("Curfew Account", parsed.displayName)
    }

    private fun jwtWithPayload(json: String): String {
        val header = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode("""{"alg":"ES256"}""".toByteArray())
        val payload = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(json.toByteArray())
        return "$header.$payload.signature"
    }
}
