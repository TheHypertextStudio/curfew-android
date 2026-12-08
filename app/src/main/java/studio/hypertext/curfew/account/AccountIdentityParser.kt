package studio.hypertext.curfew.account

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64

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
 * Parses display identity claims (`email`, `preferred_username`, `name`, `sub`) from JWT payloads.
 * Runs purely on the JVM with a 16 KB payload ceiling so malformed tokens fall back safely.
 */
object AccountIdentityParser {
    private const val MAX_JWT_PAYLOAD_BYTES = 16 * 1024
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
        val claims = parseJwtPayload(idToken) ?: parseJwtPayload(accessToken)
        val subject = claims?.stringClaim("sub")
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

    internal fun parseJwtPayload(jwt: String?): JsonObject? {
        if (jwt.isNullOrBlank()) return null
        val parts = jwt.split('.')
        if (parts.size < 2) return null
        val encodedPayload = parts[1]
        if (encodedPayload.isBlank() || encodedPayload.length > MAX_JWT_PAYLOAD_BYTES * 2) return null
        return runCatching {
            val decoded = Base64.getUrlDecoder().decode(encodedPayload)
            if (decoded.size > MAX_JWT_PAYLOAD_BYTES) return null
            Json.parseToJsonElement(decoded.toString(Charsets.UTF_8)).jsonObject
        }.getOrNull()
    }

    private fun JsonObject.stringClaim(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
}
