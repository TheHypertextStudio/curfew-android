package studio.hypertext.curfew.account.system

import android.content.Context
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.SecretStore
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
 * Production [AccountWiper] that clears hardware-backed Keystore secrets, Room `sync_outbox`,
 * scheduled WorkManager sync/poll work, and [CurfewPreferences] account flags. Local alarms and
 * check-in callbacks remain intact.
 */
internal class LocalAccountWiper(
    private val secretStore: SecretStore,
    private val preferences: CurfewPreferences,
    private val clearOutbox: suspend () -> Unit,
    private val cancelBackgroundWork: () -> Unit,
) : AccountWiper {
    constructor(context: Context) : this(
        secretStore = AndroidKeystoreSecretStore(context.applicationContext),
        preferences = CurfewPreferences(context.applicationContext),
        clearOutbox = { CurfewDatabase.open(context.applicationContext).syncOutboxDao().clearAll() },
        cancelBackgroundWork = {
            val appContext = context.applicationContext
            WakeSyncScheduler.cancelAll(appContext)
            WakeStatusPollScheduler.cancelAll(appContext)
        },
    )

    override suspend fun wipe() {
        SECRET_IDENTIFIERS.forEach(secretStore::delete)
        clearOutbox()
        cancelBackgroundWork()
        preferences.clearAccountSession()
    }

    private companion object {
        val SECRET_IDENTIFIERS =
            listOf(
                ProductionServices.ACCESS_TOKEN_KEY,
                ProductionServices.REFRESH_TOKEN_KEY,
                ProductionServices.ROOT_KEY,
                ProductionServices.PENDING_RECOVERY_KEY,
                SystemAccountConfig.KEY_DEVICE_PRIVATE,
            )
    }
}
