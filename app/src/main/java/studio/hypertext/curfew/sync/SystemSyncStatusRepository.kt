package studio.hypertext.curfew.sync

import android.accounts.AccountManager
import android.accounts.OnAccountsUpdateListener
import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import studio.hypertext.curfew.account.system.AndroidSystemAccountRegistry
import studio.hypertext.curfew.account.system.SystemAccountConfig
import studio.hypertext.curfew.account.system.SystemSyncState
import studio.hypertext.curfew.persistence.CurfewPreferences

/**
 * Exposes live Android system sync state and user controls (`Switch` and `Sync now`) to ViewModels.
 */
interface SyncStatusRepository {
    /** Emits live system account label, auto-sync toggles, active/pending flags, and last sync time. */
    val state: Flow<SystemSyncState>

    /** Enables or pauses Android automatic sync for Curfew's **Alarms & check-in** authority. */
    fun setWakeSyncEnabled(enabled: Boolean)

    /** Requests an immediate manual expedited sync through [ContentResolver.requestSync]. */
    fun requestManualWakeSync(): Boolean
}

/**
 * Observes Android's [ContentResolver] sync status observer and [AccountManager] account updates
 * alongside persisted [CurfewPreferences] sync timestamps on the injected [applicationScope] and
 * [ioDispatcher].
 */
internal class AndroidSystemSyncStatusRepository(
    context: Context,
    private val preferences: CurfewPreferences,
    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SyncStatusRepository {
    private val appContext = context.applicationContext
    private val config = SystemAccountConfig.from(appContext)
    private val registry = AndroidSystemAccountRegistry(appContext)
    private val accountManager = AccountManager.get(appContext)

    private val systemSignals: Flow<SystemSyncState> =
        callbackFlow {
            fun emitSnapshot() {
                launch(ioDispatcher) {
                    val account = registry.activeAccount()
                    val master = ContentResolver.getMasterSyncAutomatically()
                    val wakeEnabled =
                        account != null && ContentResolver.getSyncAutomatically(account, config.wakeAuthority)
                    val active = account != null && ContentResolver.isSyncActive(account, config.wakeAuthority)
                    val pending = account != null && ContentResolver.isSyncPending(account, config.wakeAuthority)
                    trySend(
                        SystemSyncState(
                            accountName = account?.name,
                            masterAutoSyncEnabled = master,
                            wakeSyncEnabled = wakeEnabled,
                            syncActive = active,
                            syncPending = pending,
                        ),
                    )
                }
            }

            val syncMask =
                ContentResolver.SYNC_OBSERVER_TYPE_SETTINGS or
                    ContentResolver.SYNC_OBSERVER_TYPE_ACTIVE or
                    ContentResolver.SYNC_OBSERVER_TYPE_PENDING
            val syncHandle = ContentResolver.addStatusChangeListener(syncMask) { emitSnapshot() }
            val accountsListener = OnAccountsUpdateListener { emitSnapshot() }
            accountManager.addOnAccountsUpdatedListener(
                accountsListener,
                null,
                false,
                arrayOf(config.accountType),
            )
            emitSnapshot()
            awaitClose {
                ContentResolver.removeStatusChangeListener(syncHandle)
                runCatching { accountManager.removeOnAccountsUpdatedListener(accountsListener) }
            }
        }.flowOn(ioDispatcher).shareIn(applicationScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    override val state: Flow<SystemSyncState> =
        combine(systemSignals, preferences.state) { system, prefs ->
            system.copy(
                accountName = system.accountName ?: prefs.accountLabel,
                lastSyncedAtEpochMs = prefs.lastWakeSyncAtEpochMs,
            )
        }.distinctUntilChanged()

    override fun setWakeSyncEnabled(enabled: Boolean) {
        applicationScope.launch(ioDispatcher) {
            val account = registry.activeAccount() ?: return@launch
            ContentResolver.setIsSyncable(account, config.wakeAuthority, 1)
            ContentResolver.setSyncAutomatically(account, config.wakeAuthority, enabled)
            if (enabled) {
                WakeSyncScheduler.install(appContext)
            } else {
                WakeSyncScheduler.cancelAll(appContext)
            }
        }
    }

    override fun requestManualWakeSync(): Boolean {
        val account = registry.activeAccount() ?: return false
        applicationScope.launch(ioDispatcher) {
            val extras =
                Bundle().apply {
                    putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                    putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
                }
            ContentResolver.requestSync(account, config.wakeAuthority, extras)
        }
        return true
    }
}
