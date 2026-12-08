package studio.hypertext.curfew.account

import org.publicvalue.multiplatform.oidc.types.IdToken
import org.publicvalue.multiplatform.oidc.types.Jwt

/**
 * Display metadata extracted opportunistically from OIDC `id_token` or JWT `access_token` claims
 * for registering the system account label in Android's Passwords, passkeys & accounts settings.
 * Never use unverified claims extracted here for authorization decisions.
 */
data class AccountIdentity(
    val subject: String?,
    val displayName: String,
)

/**
 * Parses display identity claims (`email`, `preferred_username`, `name`, `sub`) from JWT payloads
 * via `oidc-core` [Jwt.parse]. Enforces a 16 KB decoded payload ceiling so malformed or oversized
 * tokens fall back safely.
 */
object AccountIdentityParser {
    private const val MAX_JWT_PAYLOAD_BYTES = 16 * 1024
    private const val MAX_ENCODED_PAYLOAD_CHARS = MAX_JWT_PAYLOAD_BYTES * 4 / 3
    private const val SUBJECT_PREVIEW_LENGTH = 8

    /**
     * Resolves an [AccountIdentity] preferring claims from [idToken] before [accessToken]. Falls back
     * to [subjectLabel] when only `sub` exists, or [defaultLabel] when neither token carries claims.
     */
    fun resolve(
        idToken: String?,
        accessToken: String?,
        defaultLabel: String,
        subjectLabel: (String) -> String,
    ): AccountIdentity {
        val claims = parsePayload(idToken) ?: parsePayload(accessToken)
        val subject = claims?.sub?.trim()?.takeIf(String::isNotEmpty)
        val preferredName =
            claims?.stringClaim("email")
                ?: claims?.stringClaim("preferred_username")
                ?: claims?.stringClaim("name")
        val displayName =
            when {
                preferredName != null -> preferredName
                subject != null -> subjectLabel(subject.take(SUBJECT_PREVIEW_LENGTH))
                else -> defaultLabel
            }
        return AccountIdentity(subject = subject, displayName = displayName)
    }

    private fun parsePayload(jwt: String?): IdToken? {
        if (jwt.isNullOrBlank()) return null
        val parts = jwt.split('.')
        if (parts.size < 2) return null
        val encodedPayload = parts[1]
        if (encodedPayload.isBlank() || encodedPayload.length > MAX_ENCODED_PAYLOAD_CHARS) return null
        return runCatching { Jwt.parse(jwt).payload }.getOrNull()
    }

    private fun IdToken.stringClaim(key: String): String? =
        (additionalClaims[key] as? String)?.trim()?.takeIf(String::isNotEmpty)
}
