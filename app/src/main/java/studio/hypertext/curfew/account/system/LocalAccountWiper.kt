package studio.hypertext.curfew.account.system

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.setBody
import io.ktor.http.Parameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import studio.hypertext.curfew.account.CURFEW_ANDROID_CLIENT_ID
import studio.hypertext.curfew.account.CurfewOidcClient
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.nearby.NearbyUnlockWorker
import studio.hypertext.curfew.nearby.SavedAccountDevices
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.SecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.WakeStatusPollScheduler
import studio.hypertext.curfew.sync.WakeSyncScheduler

/**
 * Abstraction for erasing all local account credentials, outbox state, and sync schedules when a
 * user signs out in-app or removes the Curfew account from Android Settings.
 */
fun interface AccountWiper {
    /** Removes all local tokens, encryption keys, outbox rows, background sync jobs, and session flags. */
    suspend fun wipe()
}

/**
 * Production [AccountWiper] that best-effort revokes the stored refresh token via RFC 7009 and
 * clears hardware-backed Keystore secrets, Room `sync_outbox`, scheduled WorkManager sync/poll
 * work, the saved device list, and [CurfewPreferences] account flags. Local alarms and check-in
 * callbacks remain intact.
 */
internal class LocalAccountWiper(
    private val secretStore: SecretStore,
    private val preferences: CurfewPreferences,
    private val clearOutbox: suspend () -> Unit,
    private val cancelBackgroundWork: () -> Unit,
    private val revokeRemoteSession: suspend () -> Unit = {},
) : AccountWiper {
    constructor(
        context: Context,
        httpClient: HttpClient = CurfewHttpClient.shared,
    ) : this(
        secretStore = AndroidKeystoreSecretStore(context.applicationContext),
        preferences = CurfewPreferences(context.applicationContext),
        clearOutbox = { CurfewDatabase.open(context.applicationContext).syncOutboxDao().clearAll() },
        cancelBackgroundWork = {
            val appContext = context.applicationContext
            WakeSyncScheduler.cancelAll(appContext)
            WakeStatusPollScheduler.cancelAll(appContext)
            NearbyUnlockWorker.cancel(appContext)
            SavedAccountDevices(appContext).clear()
        },
        revokeRemoteSession = {
            revokeStoredRefreshToken(
                secretStore = AndroidKeystoreSecretStore(context.applicationContext),
                httpClient = httpClient,
            )
        },
    )

    override suspend fun wipe() {
        revokeRemoteSession()
        SECRET_IDENTIFIERS.forEach(secretStore::delete)
        clearOutbox()
        cancelBackgroundWork()
        preferences.clearAccountSession()
    }

    internal companion object {
        const val REVOCATION_TIMEOUT_MS = 2_000L

        val SECRET_IDENTIFIERS =
            listOf(
                ProductionServices.ACCESS_TOKEN_KEY,
                ProductionServices.REFRESH_TOKEN_KEY,
                ProductionServices.ROOT_KEY,
                ProductionServices.PENDING_RECOVERY_KEY,
                SystemAccountConfig.KEY_DEVICE_PRIVATE,
            )

        suspend fun revokeStoredRefreshToken(
            secretStore: SecretStore,
            httpClient: HttpClient,
        ) {
            val clientId =
                secretStore
                    .get(ProductionServices.OAUTH_CLIENT_CACHE_KEY)
                    ?.toString(Charsets.UTF_8)
                    ?.takeIf(String::isNotBlank)
                    ?: CURFEW_ANDROID_CLIENT_ID
            val refreshToken =
                secretStore
                    .get(ProductionServices.REFRESH_TOKEN_KEY)
                    ?.toString(Charsets.UTF_8)
                    ?.takeIf(String::isNotBlank)
                    ?: return
            withTimeoutOrNull(REVOCATION_TIMEOUT_MS) {
                try {
                    val oidcClient = CurfewOidcClient.create(clientId = clientId, httpClient = httpClient)
                    oidcClient.revokeToken(refreshToken) {
                        val existing = (body as? FormDataContent)?.formData
                        setBody(
                            FormDataContent(
                                Parameters.build {
                                    existing?.let(::appendAll)
                                    append("token_type_hint", "refresh_token")
                                },
                            ),
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Sign-out always completes locally even when offline or the server rejects revocation.
                }
            }
        }
    }
}
