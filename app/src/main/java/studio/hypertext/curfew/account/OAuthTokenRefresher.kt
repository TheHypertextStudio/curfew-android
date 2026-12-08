package studio.hypertext.curfew.account

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.SecretStore
import studio.hypertext.curfew.sync.BoundedHttpResponse
import studio.hypertext.curfew.sync.CurfewHttpClient
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** Outcome of refreshing an expired OAuth access token via `/api/auth/oauth2/token`. */
internal sealed interface TokenRefreshResult {
    /** Fresh access token persisted in Keystore after rotating the refresh token first. */
    data class Refreshed(val accessToken: String) : TokenRefreshResult

    /** Account backend rejected the refresh token (`HTTP 400`, `401`, or `403`); user must re-authenticate. */
    data class Rejected(val statusCode: Int) : TokenRefreshResult

    /** Required client ID or refresh token is absent from local Keystore storage. */
    data object MissingCredentials : TokenRefreshResult

    /** Network error, timeout, redirect, or `5xx` server response; caller can retry later. */
    data object TransientFailure : TokenRefreshResult
}

/**
 * Single-flight OAuth 2.1 refresh-token rotation client for Curfew Android.
 *
 * All background workers, sockets, and SyncAdapter calls share one mutex-serialized refresher so
 * concurrent HTTP 401 failures do not spend the same rotating refresh token twice. Writes the new
 * `REFRESH_TOKEN_KEY` before updating `ACCESS_TOKEN_KEY` so crashes never strand a spent token.
 */
internal class OAuthTokenRefresher(
    private val secrets: SecretStore,
    private val setReauthRequired: suspend (Boolean) -> Unit,
    private val accountOrigin: String = ProductionServices.ACCOUNT_ORIGIN,
    private val syncOrigin: String = ProductionServices.SYNC_ORIGIN,
    private val clientIdKey: String = ProductionServices.OAUTH_CLIENT_CACHE_KEY,
    private val accessTokenKey: String = ProductionServices.ACCESS_TOKEN_KEY,
    private val refreshTokenKey: String = ProductionServices.REFRESH_TOKEN_KEY,
    private val postForm: suspend (URI, String) -> BoundedHttpResponse = { endpoint, body ->
        CurfewHttpClient.postForm(endpoint, body)
    },
) {
    private val refreshMutex = Mutex()

    /**
     * Exchanges the stored refresh token for fresh tokens, or returns the already-rotated
     * [accessTokenKey] when another caller refreshed past [failedAccessToken].
     */
    suspend fun refresh(failedAccessToken: String? = null): TokenRefreshResult =
        refreshMutex.withLock {
            withContext(Dispatchers.IO) {
                val currentAccess = readSecret(accessTokenKey)
                if (failedAccessToken != null && currentAccess != null && currentAccess != failedAccessToken) {
                    setReauthRequired(false)
                    return@withContext TokenRefreshResult.Refreshed(currentAccess)
                }
                val clientId = readSecret(clientIdKey)
                    ?: return@withContext TokenRefreshResult.MissingCredentials
                val refreshToken = readSecret(refreshTokenKey)
                    ?: return@withContext TokenRefreshResult.MissingCredentials
                val endpoint = URI("$accountOrigin/api/auth/oauth2/token")
                val form =
                    linkedMapOf(
                        "grant_type" to "refresh_token",
                        "refresh_token" to refreshToken,
                        "client_id" to clientId,
                        "resource" to syncOrigin,
                    ).entries.joinToString("&") { (key, value) ->
                        "${encode(key)}=${encode(value)}"
                    }
                val response =
                    try {
                        postForm(endpoint, form)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        return@withContext TokenRefreshResult.TransientFailure
                    }
                val status = response.statusCode
                if (status in REJECTED_STATUSES) {
                    setReauthRequired(true)
                    return@withContext TokenRefreshResult.Rejected(status)
                }
                if (status !in 200..299) {
                    return@withContext TokenRefreshResult.TransientFailure
                }
                val parsed =
                    runCatching { parseTokenPayload(response.body) }.getOrNull()
                        ?: return@withContext TokenRefreshResult.TransientFailure
                // Persist the rotated refresh token before exposing its paired access token so a
                // process crash cannot strand the account on a spent credential.
                secrets.put(refreshTokenKey, parsed.refreshToken.toByteArray(Charsets.UTF_8))
                secrets.put(accessTokenKey, parsed.accessToken.toByteArray(Charsets.UTF_8))
                setReauthRequired(false)
                TokenRefreshResult.Refreshed(parsed.accessToken)
            }
        }

    private fun readSecret(key: String): String? =
        secrets.get(key)?.toString(Charsets.UTF_8)?.takeIf(String::isNotBlank)

    private fun parseTokenPayload(body: String): RefreshedTokens {
        val json = Json.parseToJsonElement(body).jsonObject
        val tokenType = json["token_type"]?.jsonPrimitive?.contentOrNull
        require(tokenType.equals("Bearer", ignoreCase = true))
        val access = json["access_token"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
            ?: error("OAuth refresh response omitted access_token")
        val refresh = json["refresh_token"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
            ?: error("OAuth refresh response omitted refresh_token")
        return RefreshedTokens(accessToken = access, refreshToken = refresh)
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")

    private data class RefreshedTokens(
        val accessToken: String,
        val refreshToken: String,
    )

    companion object {
        private val REJECTED_STATUSES = setOf(400, 401, 403)

        @Volatile
        private var sharedInstance: OAuthTokenRefresher? = null

        /** Returns the process-wide [OAuthTokenRefresher] backed by Keystore and [CurfewPreferences]. */
        fun shared(context: Context): OAuthTokenRefresher {
            val appContext = context.applicationContext
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: OAuthTokenRefresher(
                    secrets = AndroidKeystoreSecretStore(appContext),
                    setReauthRequired = CurfewPreferences(appContext)::setReauthRequired,
                ).also { sharedInstance = it }
            }
        }
    }
}
