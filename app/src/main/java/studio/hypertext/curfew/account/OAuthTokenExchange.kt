package studio.hypertext.curfew.account

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.system.AndroidSystemAccountRegistry
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64

/**
 * Validates and exchanges a native OAuth return, enrolls the device, and resumes key recovery.
 * It consumes the PKCE verifier once; a missing or replayed state cannot complete sign-in.
 */
class OAuthTokenExchange(
    private val context: Context,
) {
    internal suspend fun exchange(callbackUrl: String): AccountRecoveryState =
        withContext(Dispatchers.IO) {
            require(AccountOAuthRedirect.matches(URI(callbackUrl)))
            val callback = Uri.parse(callbackUrl)
            val state =
                callback.getQueryParameter("state")?.takeIf(String::isNotBlank)
                    ?: error("OAuth callback omitted state")
            val code =
                callback.getQueryParameter("code")?.takeIf(String::isNotBlank)
                    ?: error("OAuth callback omitted authorization code")
            val browserEnrollment = BrowserOAuthEnrollment(context)
            val verifier =
                browserEnrollment.consumeVerifier(state)
                    ?: error("OAuth callback state is missing or replayed")
            val clientId = OAuthDynamicClientRegistrar(context).registeredClientId()
            val endpoint = URI("${ProductionServices.ACCOUNT_ORIGIN}/api/auth/oauth2/token")
            val form =
                linkedMapOf(
                    "grant_type" to "authorization_code",
                    "client_id" to clientId,
                    "code" to code,
                    "code_verifier" to verifier,
                    "redirect_uri" to AccountOAuthRedirect.URL,
                ).entries.joinToString("&") { (key, value) ->
                    "${encode(key)}=${encode(value)}"
                }
            val tokenResponse = CurfewHttpClient.postForm(endpoint, form)
            val status = tokenResponse.statusCode
            check(status !in 300..399) { "OAuth token redirects are rejected" }
            check(status in 200..299) { "OAuth token exchange returned HTTP $status" }
            val objectValue = Json.parseToJsonElement(tokenResponse.body).jsonObject
            val tokenType = objectValue["token_type"]?.jsonPrimitive?.contentOrNull
            require(tokenType.equals("Bearer", ignoreCase = true))
            val accessToken =
                objectValue["access_token"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.takeIf(String::isNotBlank)
                    ?: error("OAuth token response omitted access_token")
            val refreshToken =
                objectValue["refresh_token"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.takeIf(String::isNotBlank)
                    ?: error("OAuth token response omitted refresh_token")
            val idToken = objectValue["id_token"]?.jsonPrimitive?.contentOrNull
            val defaultLabel = context.getString(R.string.account_default_label)
            val parsedIdentity =
                AccountIdentityParser.resolve(
                    idToken = idToken,
                    accessToken = accessToken,
                    defaultLabel = defaultLabel,
                    subjectLabel = { preview -> context.getString(R.string.account_subject_label, preview) },
                )
            val identity = resolveWithUserInfoFallback(parsedIdentity, accessToken, defaultLabel)
            val preferences = CurfewPreferences(context)
            preferences.setAccountSignedIn(false)
            AndroidKeystoreSecretStore(context).apply {
                put(ProductionServices.REFRESH_TOKEN_KEY, refreshToken.toByteArray())
                put(ProductionServices.ACCESS_TOKEN_KEY, accessToken.toByteArray())
            }
            val proofAuthenticator = NativeDeviceProofAuthenticator(context)
            val deviceId = proofAuthenticator.deviceId()
            val pkceChallenge =
                Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest
                        .getInstance("SHA-256")
                        .digest(verifier.toByteArray(StandardCharsets.US_ASCII)),
                )
            NativeDeviceEnrollmentClient(context).enroll(accessToken, pkceChallenge, state)
            val recoveryState =
                preferences.completeAccountSignIn {
                    AndroidAccountRecovery(context).resumeAfterEnrollment()
                }
            val enrolled = recoveryState == AccountRecoveryState.Ready
            if (enrolled) preferences.setAccountEnrolled(true)
            runCatching {
                val registry = AndroidSystemAccountRegistry(context)
                val snapshot = registry.registerSignedInAccount(identity, deviceId, enrolled)
                preferences.setSystemAccountRegistered(true, snapshot.accountName)
            }
            recoveryState
        }

    private fun resolveWithUserInfoFallback(
        parsed: AccountIdentity,
        accessToken: String,
        defaultLabel: String,
    ): AccountIdentity {
        val alreadyReadable =
            parsed.displayName != defaultLabel && !parsed.displayName.startsWith("$defaultLabel (")
        if (alreadyReadable) return parsed
        return runCatching {
            val userInfoUri = URI("${ProductionServices.ACCOUNT_ORIGIN}/api/auth/oauth2/userinfo")
            val request =
                Request
                    .Builder()
                    .url(userInfoUri.toASCIIString())
                    .get()
                    .header("Authorization", "Bearer $accessToken")
                    .header("Accept", "application/json")
                    .build()
            val response = CurfewHttpClient.execute(request)
            if (response.statusCode !in 200..299) return parsed
            val claims = Json.parseToJsonElement(response.body).jsonObject
            val label =
                listOf("email", "preferred_username", "name")
                    .firstNotNullOfOrNull { key ->
                        claims[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
                    } ?: return parsed
            val subject =
                claims["sub"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
                    ?: parsed.subject
            AccountIdentity(subject = subject, displayName = label)
        }.getOrDefault(parsed)
    }

    private fun encode(value: String): String =
        URLEncoder
            .encode(
                value,
                StandardCharsets.UTF_8,
            ).replace("+", "%20")
}
