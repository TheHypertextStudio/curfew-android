package studio.hypertext.curfew

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import studio.hypertext.curfew.account.system.SystemAccountReconciler
import studio.hypertext.curfew.di.ApplicationScope
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.di.suspendRunCatching
import studio.hypertext.curfew.platform.UserUnlock
import studio.hypertext.curfew.sync.WakeSyncScheduler
import javax.inject.Inject

/**
 * Starts process-wide Curfew services after Android creates the application and supplies Hilt's
 * [HiltWorkerFactory] to WorkManager. Reconciles system `AccountManager` state against persisted
 * preferences and configures background wake sync when an enrolled account allows auto-sync.
 */
@HiltAndroidApp
class CurfewApplication :
    Application(),
    Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    // Lazy because Hilt injects this field in onCreate, and building the reconciler opens the
    // keystore secret store in credential-encrypted storage, which crashes a direct-boot start.
    @Inject internal lateinit var accountReconciler: Lazy<SystemAccountReconciler>

    override val workManagerConfiguration: Configuration
        get() =
            Configuration
                .Builder()
                .setWorkerFactory(workerFactory)
                .build()

    override fun onCreate() {
        super.onCreate()
        // The enforcement boot receiver starts this process before the owner unlocks the phone,
        // and both of these read credential-encrypted storage.
        UserUnlock.runWhenUnlocked(this) {
            applicationScope.launch(ioDispatcher) {
                suspendRunCatching { accountReconciler.get().reconcile() }
                WakeSyncScheduler.syncScheduleWithPreferences(this@CurfewApplication)
            }
        }
    }
}
