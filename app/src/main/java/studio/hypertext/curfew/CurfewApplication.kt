package studio.hypertext.curfew

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import studio.hypertext.curfew.account.system.SystemAccountReconciler
import studio.hypertext.curfew.sync.WakeSyncScheduler

/**
 * Starts process-wide Curfew services after Android creates the application. Reconciles system
 * `AccountManager` state against persisted preferences and configures background wake sync when an
 * enrolled account allows auto-sync.
 */
@HiltAndroidApp
class CurfewApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            try {
                SystemAccountReconciler(this@CurfewApplication).reconcile()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Account reconciliation retries on the next cold start or AccountScreen resume.
            }
            WakeSyncScheduler.syncScheduleWithPreferences(this@CurfewApplication)
        }
    }
}
