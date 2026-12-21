package studio.hypertext.curfew.account

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.publicvalue.multiplatform.oidc.DefaultOpenIdConnectClient
import org.publicvalue.multiplatform.oidc.OpenIdConnectException
import org.publicvalue.multiplatform.oidc.flows.Pkce
import org.publicvalue.multiplatform.oidc.types.AuthCodeRequest
import org.publicvalue.multiplatform.oidc.types.CodeChallengeMethod
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.system.AndroidSystemAccountRegistry
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.di.suspendRunCatching
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.readBoundedBody

/** Typed subset of OIDC `/oauth2/userinfo` claims used to name the local Android account. */
@Serializable
private data class OAuthUserInfoResponse(
    val sub: String? = null,
    val email: String? = null,
    @SerialName("preferred_username") val preferredUsername: String? = null,
    val name: String? = null,
)

/**
 * Validates and exchanges a native OAuth return via `oidc-core`, enrolls the device, and resumes
 * key recovery. Consumes the PKCE verifier once so replayed callbacks cannot complete sign-in.
 */
class OAuthTokenExchange(
    private val context: Context,
    private val httpClient: HttpClient = CurfewHttpClient.shared,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    internal suspend fun exchange(callbackUrl: String): AccountRecoveryState =
        withContext(ioDispatcher) {
            val callback = OAuthCallbackValidator.parse(callbackUrl)
            val state = callback.state
            val code = callback.code
            val browserEnrollment = BrowserOAuthEnrollment(context)
            val verifier =
                browserEnrollment.consumeVerifier(state)
                    ?: error("OAuth callback state is missing or replayed")
            val oidcClient = CurfewOidcClient.create(clientId = CURFEW_ANDROID_CLIENT_ID, httpClient = httpClient)
            val pkce = Pkce(CodeChallengeMethod.S256, verifier)
            val tokens = requestTokens(oidcClient, pkce, state, code)
            val accessToken = tokens.accessToken
            val refreshToken = tokens.refreshToken
            val defaultLabel = context.getString(R.string.account_default_label)
            val parsedIdentity =
                AccountIdentityParser.resolve(
                    idToken = tokens.idToken,
                    accessToken = accessToken,
                    defaultLabel = defaultLabel,
                    subjectLabel = { preview -> context.getString(R.string.account_subject_label, preview) },
                )
            val identity = resolveWithUserInfoFallback(parsedIdentity, accessToken, defaultLabel)
            val preferences = CurfewPreferences(context)
            preferences.setAccountSignedIn(false)
            AndroidKeystoreSecretStore(context).apply {
                // Drop any legacy dynamically registered client ID so refresh and sign-out use CURFEW_ANDROID_CLIENT_ID.
                delete(ProductionServices.OAUTH_CLIENT_CACHE_KEY)
                put(ProductionServices.REFRESH_TOKEN_KEY, refreshToken.toByteArray())
                put(ProductionServices.ACCESS_TOKEN_KEY, accessToken.toByteArray())
            }
            val proofAuthenticator = NativeDeviceProofAuthenticator(context, httpClient)
            val deviceId = proofAuthenticator.deviceId()
            NativeDeviceEnrollmentClient(context, httpClient).enroll(accessToken, pkce.codeChallenge, state)
            val recoveryState =
                preferences.completeAccountSignIn {
                    AndroidAccountRecovery(context, httpClient).resumeAfterEnrollment()
                }
            val enrolled = recoveryState == AccountRecoveryState.Ready
            if (enrolled) preferences.setAccountEnrolled(true)
            suspendRunCatching {
                val registry = AndroidSystemAccountRegistry(context)
                val snapshot = registry.registerSignedInAccount(identity, deviceId, enrolled)
                preferences.setSystemAccountRegistered(true, snapshot.accountName)
            }
            recoveryState
        }

    private suspend fun requestTokens(
        oidcClient: DefaultOpenIdConnectClient,
        pkce: Pkce,
        state: String,
        code: String,
    ): IssuedTokens {
        val authEndpoint =
            oidcClient.config.endpoints?.authorizationEndpoint
                ?: error("OAuth authorization endpoint is missing")
        val authRequest =
            AuthCodeRequest(
                url = Url(authEndpoint),
                config = oidcClient.config,
                pkce = pkce,
                state = state,
                nonce = null,
            )
        val tokenResponse =
            try {
                oidcClient.exchangeToken(authRequest, code) {
                    val existing = (body as? FormDataContent)?.formData
                    setBody(
                        FormDataContent(
                            Parameters.build {
                                existing?.let(::appendAll)
                                append("resource", ProductionServices.SYNC_ORIGIN)
                            },
                        ),
                    )
                }
            } catch (unsuccessful: OpenIdConnectException.UnsuccessfulTokenRequest) {
                val status = unsuccessful.statusCode.value
                check(status !in 300..399) { "OAuth token redirects are rejected" }
                error("OAuth token exchange returned HTTP $status")
            }
        val tokenType = tokenResponse.token_type
        require(tokenType.equals("Bearer", ignoreCase = true))
        val accessToken =
            tokenResponse.access_token.takeIf(String::isNotBlank)
                ?: error("OAuth token response omitted access_token")
        val refreshToken =
            tokenResponse.refresh_token?.takeIf(String::isNotBlank)
                ?: error("OAuth token response omitted refresh_token")
        return IssuedTokens(accessToken, refreshToken, tokenResponse.id_token)
    }

    private suspend fun resolveWithUserInfoFallback(
        parsed: AccountIdentity,
        accessToken: String,
        defaultLabel: String,
    ): AccountIdentity {
        val alreadyReadable =
            parsed.displayName != defaultLabel && !parsed.displayName.startsWith("$defaultLabel (")
        if (alreadyReadable) return parsed
        return suspendRunCatching {
            val response =
                httpClient.get("${ProductionServices.ACCOUNT_ORIGIN}/api/auth/oauth2/userinfo") {
                    bearerAuth(accessToken)
                    accept(ContentType.Application.Json)
                }
            if (response.status.value !in 200..299) {
                parsed
            } else {
                val claims = CurfewHttpClient.json.decodeFromString<OAuthUserInfoResponse>(response.readBoundedBody())
                val label =
                    listOf(claims.email, claims.preferredUsername, claims.name)
                        .firstNotNullOfOrNull { value -> value?.trim()?.takeIf(String::isNotBlank) }
                if (label == null) {
                    parsed
                } else {
                    val subject = claims.sub?.trim()?.takeIf(String::isNotBlank) ?: parsed.subject
                    AccountIdentity(subject = subject, displayName = label)
                }
            }
        }.getOrDefault(parsed)
    }
}

private class IssuedTokens(
    val accessToken: String,
    val refreshToken: String,
    val idToken: String?,
)
