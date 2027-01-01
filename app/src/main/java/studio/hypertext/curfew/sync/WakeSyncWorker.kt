package studio.hypertext.curfew.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import studio.hypertext.curfew.persistence.CurfewPreferences
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

/**
 * WorkManager background worker delivering encrypted outbox wake records via the injected
 * [CurfewSyncCoordinator].
 */
@HiltWorker
class WakeSyncWorker
    @AssistedInject
    internal constructor(
        @Assisted appContext: Context,
        @Assisted workerParameters: WorkerParameters,
        private val syncCoordinator: CurfewSyncCoordinator,
    ) : CoroutineWorker(appContext, workerParameters) {
        constructor(
            appContext: Context,
            workerParameters: WorkerParameters,
        ) : this(
            appContext = appContext,
            workerParameters = workerParameters,
            syncCoordinator = CurfewSyncCoordinator.shared(appContext),
        )

        override suspend fun doWork(): Result =
            when (syncCoordinator.syncWake(manual = false)) {
                is SyncExecutionResult.Success,
                SyncExecutionResult.SkippedDisabled,
                SyncExecutionResult.SkippedNotEnrolled,
                -> Result.success()

                SyncExecutionResult.ParseError -> Result.failure()

                SyncExecutionResult.AuthError,
                SyncExecutionResult.IoError,
                -> Result.retry()
            }
    }

/**
 * Schedules and cancels WorkManager periodic and expedited wake-sync jobs in coordination with
 * [AndroidSyncPolicy].
 */
object WakeSyncScheduler {
    private const val PERIODIC_SYNC = "curfew-periodic-sync"
    private const val ACCELERATED_SYNC = "curfew-accelerated-sync"
    private val networkConstraint =
        Constraints
            .Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

    /** Installs the 15-minute periodic WorkManager fallback if not already scheduled. */
    fun install(context: Context) {
        val request =
            PeriodicWorkRequestBuilder<WakeSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(networkConstraint)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15.seconds.toJavaDuration())
                .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_SYNC,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /** Enqueues an immediate sync pass when an enrolled account allows auto-sync. */
    fun accelerate(context: Context) {
        val appContext = context.applicationContext
        if (!AndroidSyncPolicy(appContext).isAutoSyncAllowed()) return
        val request =
            OneTimeWorkRequestBuilder<WakeSyncWorker>()
                .setConstraints(networkConstraint)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15.seconds.toJavaDuration())
                .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            ACCELERATED_SYNC,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    /** Aligns WorkManager periodic wake sync with current account enrollment and Android sync switches. */
    suspend fun syncScheduleWithPreferences(context: Context) {
        val appContext = context.applicationContext
        val enrolled = CurfewPreferences(appContext).state.first().accountEnrolled
        if (enrolled && AndroidSyncPolicy(appContext).isAutoSyncAllowed()) {
            install(appContext)
        } else {
            cancelAll(appContext)
        }
    }

    /** Cancels all periodic and accelerated wake-sync jobs. */
    fun cancelAll(context: Context) {
        val manager = WorkManager.getInstance(context.applicationContext)
        manager.cancelUniqueWork(PERIODIC_SYNC)
        manager.cancelUniqueWork(ACCELERATED_SYNC)
    }
}
