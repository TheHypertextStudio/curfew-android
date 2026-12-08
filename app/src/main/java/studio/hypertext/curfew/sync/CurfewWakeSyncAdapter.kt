package studio.hypertext.curfew.sync

import android.accounts.Account
import android.content.AbstractThreadedSyncAdapter
import android.content.ContentProviderClient
import android.content.ContentResolver
import android.content.Context
import android.content.SyncResult
import android.os.Bundle
import kotlinx.coroutines.runBlocking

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
        val outcome = runBlocking { CurfewSyncCoordinator.shared(context).syncWake(manual = manual) }
        applySyncOutcome(outcome, syncResult)
    }

    internal companion object {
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
