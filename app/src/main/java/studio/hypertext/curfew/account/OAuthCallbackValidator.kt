package studio.hypertext.curfew.account

import io.ktor.http.Parameters
import io.ktor.http.parseQueryString
import studio.hypertext.curfew.config.ProductionServices
import java.net.URI

/** Validated OAuth 2.1 authorization callback parameters extracted from a deep-link redirect. */
internal data class OAuthCallbackPayload(
    val code: String,
    val state: String,
    val issuer: String?,
)

/** Raised when the OAuth authorization endpoint redirects back with an explicit `error` parameter. */
internal class OAuthAuthorizationException(
    val error: String,
    val errorDescription: String? = null,
) : IllegalStateException(
        if (errorDescription.isNullOrBlank()) {
            "OAuth authorization failed: $error"
        } else {
            "OAuth authorization failed: $error ($errorDescription)"
        },
    )

/**
 * Validates incoming OAuth 2.1 authorization callback URIs against RFC 6749, OAuth 2.1 Section
 * 4.1.2, and RFC 9207 (`iss` mix-up protection). Rejects duplicate query parameters, authorization
 * error responses, mismatched issuers, and missing `state`/`code` values.
 */
internal object OAuthCallbackValidator {
    /**
     * Parses [callbackUrl], verifying it targets [AccountOAuthRedirect] and satisfies [expectedIssuer]
     * whenever the optional RFC 9207 `iss` query parameter is present.
     */
    fun parse(
        callbackUrl: String,
        expectedIssuer: String = ProductionServices.ACCOUNT_ORIGIN,
    ): OAuthCallbackPayload {
        val uri = URI(callbackUrl)
        require(AccountOAuthRedirect.matches(uri)) { "OAuth callback URI does not match redirect" }
        val params = parseQueryString(uri.rawQuery.orEmpty())
        val error = singleOptionalParam(params, "error")?.takeIf(String::isNotBlank)
        val errorDescription = singleOptionalParam(params, "error_description")?.takeIf(String::isNotBlank)
        if (error != null) {
            throw OAuthAuthorizationException(error, errorDescription)
        }
        val issuer = singleOptionalParam(params, "iss")
        if (issuer != null) {
            require(issuer.isNotBlank()) { "OAuth callback issuer must not be blank" }
            require(issuer.trimEnd('/') == expectedIssuer.trimEnd('/')) {
                "OAuth callback issuer mismatch: $issuer"
            }
        }
        val state =
            singleOptionalParam(params, "state")?.takeIf(String::isNotBlank)
                ?: error("OAuth callback omitted state")
        val code =
            singleOptionalParam(params, "code")?.takeIf(String::isNotBlank)
                ?: error("OAuth callback omitted authorization code")
        return OAuthCallbackPayload(
            code = code,
            state = state,
            issuer = issuer,
        )
    }

    private fun singleOptionalParam(
        params: Parameters,
        name: String,
    ): String? {
        val values = params.getAll(name) ?: return null
        require(values.size <= 1) { "OAuth callback contained duplicate '$name' parameter" }
        return values.single()
    }
}
