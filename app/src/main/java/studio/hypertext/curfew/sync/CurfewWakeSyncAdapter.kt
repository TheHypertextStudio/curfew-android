package studio.hypertext.curfew.sync

import android.accounts.Account
import android.content.AbstractThreadedSyncAdapter
import android.content.ContentProviderClient
import android.content.ContentResolver
import android.content.Context
import android.content.SyncResult
import android.os.Bundle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking

/** Provides the singleton [CurfewSyncCoordinator] to framework-constructed sync adapters. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface CurfewWakeSyncEntryPoint {
    fun syncCoordinator(): CurfewSyncCoordinator
}

/**
 * Bridges Android's `SyncManager` (Settings toggles, **Sync now**, and periodic fallback) into
 * [CurfewSyncCoordinator] and reports truthful error counters back onto [SyncResult.stats].
 */
class CurfewWakeSyncAdapter(
    context: Context,
    autoInitialize: Boolean,
) : AbstractThreadedSyncAdapter(context, autoInitialize, false) {
    override fun onPerformSync(
        account: Account,
        extras: Bundle,
        authority: String,
        provider: ContentProviderClient,
        syncResult: SyncResult,
    ) {
        val manual = extras.getBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, false)
        val syncCoordinator =
            runCatching {
                EntryPointAccessors
                    .fromApplication(context.applicationContext, CurfewWakeSyncEntryPoint::class.java)
                    .syncCoordinator()
            }.getOrElse {
                CurfewSyncCoordinator.shared(context)
            }
        val outcome = syncUnlessCanceled { syncCoordinator.syncWake(manual = manual) } ?: return
        applySyncOutcome(outcome, syncResult)
    }

    internal companion object {
        /**
         * Runs one sync, or returns null when Android cancels it. `SyncManager` cancels a sync by
         * interrupting its thread, for example when the account is removed mid-sync, and an
         * uncaught InterruptedException from runBlocking would crash the whole app.
         */
        fun syncUnlessCanceled(sync: suspend () -> SyncExecutionResult): SyncExecutionResult? =
            try {
                runBlocking { sync() }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                null
            }

        /** Maps a [SyncExecutionResult] onto Android [SyncResult] statistics counters. */
        fun applySyncOutcome(
            outcome: SyncExecutionResult,
            syncResult: SyncResult,
        ) {
            when (outcome) {
                is SyncExecutionResult.Success,
                SyncExecutionResult.SkippedDisabled,
                SyncExecutionResult.SkippedNotEnrolled,
                -> Unit

                SyncExecutionResult.AuthError -> syncResult.stats.numAuthExceptions++

                SyncExecutionResult.IoError -> syncResult.stats.numIoExceptions++

                SyncExecutionResult.ParseError -> syncResult.stats.numParseExceptions++
            }
        }
    }
}
