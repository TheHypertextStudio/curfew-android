package studio.hypertext.curfew.account

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.setBody
import io.ktor.http.Parameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.publicvalue.multiplatform.oidc.OpenIdConnectException
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.SecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient

/** Outcome of refreshing an expired OAuth access token via `/api/auth/oauth2/token`. */
internal sealed interface TokenRefreshResult {
    /** Fresh access token persisted in Keystore after rotating the refresh token first. */
    data class Refreshed(
        val accessToken: String,
    ) : TokenRefreshResult

    /** Account backend rejected the refresh token (`HTTP 400`, `401`, or `403`); user must re-authenticate. */
    data class Rejected(
        val statusCode: Int,
    ) : TokenRefreshResult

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
    private val httpClient: HttpClient = CurfewHttpClient.shared,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val refreshMutex = Mutex()

    /**
     * Exchanges the stored refresh token for fresh tokens via `oidc-core`, or returns the
     * already-rotated [accessTokenKey] when another caller refreshed past [failedAccessToken].
     */
    suspend fun refresh(failedAccessToken: String? = null): TokenRefreshResult =
        refreshMutex.withLock {
            withContext(ioDispatcher) {
                val currentAccess = readSecret(accessTokenKey)
                if (failedAccessToken != null && currentAccess != null && currentAccess != failedAccessToken) {
                    setReauthRequired(false)
                    return@withContext TokenRefreshResult.Refreshed(currentAccess)
                }
                val clientId =
                    readSecret(clientIdKey)
                        ?: return@withContext TokenRefreshResult.MissingCredentials
                val refreshToken =
                    readSecret(refreshTokenKey)
                        ?: return@withContext TokenRefreshResult.MissingCredentials
                val oidcClient =
                    CurfewOidcClient.create(
                        clientId = clientId,
                        accountOrigin = accountOrigin,
                        httpClient = httpClient,
                    )
                val tokenResponse =
                    try {
                        oidcClient.refreshToken(refreshToken) {
                            val existing = (body as? FormDataContent)?.formData
                            setBody(
                                FormDataContent(
                                    Parameters.build {
                                        existing?.let(::appendAll)
                                        append("resource", syncOrigin)
                                    },
                                ),
                            )
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (unsuccessful: OpenIdConnectException.UnsuccessfulTokenRequest) {
                        val status = unsuccessful.statusCode.value
                        if (status in REJECTED_STATUSES) {
                            setReauthRequired(true)
                            return@withContext TokenRefreshResult.Rejected(status)
                        }
                        return@withContext TokenRefreshResult.TransientFailure
                    } catch (_: Exception) {
                        return@withContext TokenRefreshResult.TransientFailure
                    }
                val tokenType = tokenResponse.token_type
                if (tokenType != null && !tokenType.equals("Bearer", ignoreCase = true)) {
                    return@withContext TokenRefreshResult.TransientFailure
                }
                val newAccess =
                    tokenResponse.access_token.takeIf(String::isNotBlank)
                        ?: return@withContext TokenRefreshResult.TransientFailure
                val newRefresh =
                    tokenResponse.refresh_token?.takeIf(String::isNotBlank)
                        ?: return@withContext TokenRefreshResult.TransientFailure
                // Persist the rotated refresh token before exposing its paired access token so a
                // process crash cannot strand the account on a spent credential.
                secrets.put(refreshTokenKey, newRefresh.toByteArray(Charsets.UTF_8))
                secrets.put(accessTokenKey, newAccess.toByteArray(Charsets.UTF_8))
                setReauthRequired(false)
                TokenRefreshResult.Refreshed(newAccess)
            }
        }

    private fun readSecret(key: String): String? =
        secrets.get(key)?.toString(Charsets.UTF_8)?.takeIf(String::isNotBlank)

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
