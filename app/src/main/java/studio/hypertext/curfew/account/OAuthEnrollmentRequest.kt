package studio.hypertext.curfew.account

import io.ktor.http.URLBuilder
import io.ktor.http.encodeURLParameter
import org.publicvalue.multiplatform.oidc.flows.Pkce
import org.publicvalue.multiplatform.oidc.types.CodeChallengeMethod
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.protocols.CurfewFirstPartyOAuthScope
import java.net.URI
import java.security.SecureRandom
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Stable non-secret OAuth client ID registered by `curfew-sync` for first-party Android builds.
 */
internal const val CURFEW_ANDROID_CLIENT_ID: String = "curfew-android-client"

/**
 * Scopes requested for native enrollment. Standard identity and refresh scopes are combined
 * with the Curfew protocol's first-party scopes.
 */
internal val CURFEW_ANDROID_SCOPES: String =
    (listOf("openid", "offline_access") + CurfewFirstPartyOAuthScope.entries.map { it.value })
        .joinToString(" ")

/**
 * A PKCE enrollment request containing browser and token endpoints plus the one-time verifier
 * and state. Treat the verifier and state as sensitive; send only the authorization URL to the
 * browser.
 */
data class OAuthEnrollmentRequest(
    val authorizationUri: URI,
    val tokenUri: URI,
    val codeVerifier: String,
    val codeChallenge: String,
    val state: String,
    val requiresGooglePlayServices: Boolean = false,
) {
    companion object {
        fun create(
            issuer: URI,
            clientId: String,
            redirectUri: URI,
            state: String = randomUrlSafe(32),
            codeVerifier: String = randomUrlSafe(64),
        ): OAuthEnrollmentRequest {
            require(ProductionServices.isAccountIssuer(issuer)) { "Unexpected Curfew account issuer" }
            require(clientId.isNotBlank())
            require(state.isNotBlank())
            require(codeVerifier.length in 43..128) { "PKCE verifier must be 43-128 characters" }
            require(redirectUri.toASCIIString() == AccountOAuthRedirect.URL) {
                "OAuth redirect must be Curfew's registered native callback"
            }

            val pkce = Pkce(CodeChallengeMethod.S256, codeVerifier)
            val base = issuer.toASCIIString().trimEnd('/')
            val authorizationUrl =
                URLBuilder("$base/api/auth/oauth2/authorize")
                    .apply {
                        listOf(
                            "client_id" to clientId,
                            "redirect_uri" to redirectUri.toASCIIString(),
                            "response_type" to "code",
                            "scope" to CURFEW_ANDROID_SCOPES,
                            "resource" to ProductionServices.SYNC_ORIGIN,
                            "state" to state,
                            "code_challenge" to pkce.codeChallenge,
                            "code_challenge_method" to (CodeChallengeMethod.S256.queryString ?: "S256"),
                        ).forEach { (key, value) ->
                            encodedParameters.append(
                                key.encodeURLParameter(spaceToPlus = false),
                                value.encodeURLParameter(spaceToPlus = false),
                            )
                        }
                    }.buildString()
            return OAuthEnrollmentRequest(
                authorizationUri = URI(authorizationUrl),
                tokenUri = URI("$base/api/auth/oauth2/token"),
                codeVerifier = pkce.codeVerifier,
                codeChallenge = pkce.codeChallenge,
                state = state,
            )
        }

        @OptIn(ExperimentalEncodingApi::class)
        private fun randomUrlSafe(byteCount: Int): String =
            ByteArray(byteCount).also(SecureRandom()::nextBytes).let {
                Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(it)
            }
    }
}
