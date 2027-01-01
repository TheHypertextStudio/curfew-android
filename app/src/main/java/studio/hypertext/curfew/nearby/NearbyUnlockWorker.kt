package studio.hypertext.curfew.nearby

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.time.toJavaDuration

/**
 * Keeps sending nearby packets after the alarm goes quiet. The first run ends at a clock mark, so
 * the end of the packets doesn't show when the owner stopped the alarm. Short runs then repeat an
 * unlock for about two hours to reach a computer that is opened later.
 */
internal class NearbyUnlockWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val record = inputData.getString(KEY_RECORD)
        val runEnds = Instant.fromEpochMilliseconds(inputData.getLong(KEY_RUN_ENDS, 0))
        val offerEnds = Instant.fromEpochMilliseconds(inputData.getLong(KEY_OFFER_ENDS, 0))
        val remaining = (runEnds - Clock.System.now())
        val length = maxOf(remaining, NearbyUnlockTimes.REPEAT_LENGTH)
        withTimeoutOrNull(length.inWholeMilliseconds) {
            NearbyAlarmUnlock(applicationContext).run(inputData.getString(KEY_CAMPAIGN_ID), record)
        }
        if (record != null && Clock.System.now().plus(NearbyUnlockTimes.REPEAT_EVERY) < offerEnds) {
            enqueue(
                applicationContext,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                Data
                    .Builder()
                    .putAll(inputData)
                    .putLong(KEY_RUN_ENDS, 0)
                    .build(),
                NearbyUnlockTimes.REPEAT_EVERY,
            )
        }
        return Result.success()
    }

    internal companion object {
        private const val WORK_NAME = "curfew-nearby-unlock"
        private const val KEY_CAMPAIGN_ID = "campaign_id"
        private const val KEY_RECORD = "record"
        private const val KEY_RUN_ENDS = "run_ends"
        private const val KEY_OFFER_ENDS = "offer_ends"

        /** Offers the unlock in [record], sealed when the owner stopped the alarm at [releasedAt]. */
        fun offer(
            context: Context,
            record: String,
            releasedAt: Instant,
        ) {
            val input =
                Data
                    .Builder()
                    .putString(KEY_RECORD, record)
                    .putLong(KEY_RUN_ENDS, NearbyUnlockTimes.firstRunEnds(Clock.System.now()).toEpochMilliseconds())
                    .putLong(KEY_OFFER_ENDS, NearbyUnlockTimes.offerEnds(releasedAt).toEpochMilliseconds())
                    .build()
            enqueue(context, ExistingWorkPolicy.REPLACE, input)
        }

        /** Takes over from the playback service between rings and after an alarm, unless an unlock is on offer. */
        fun continueQuietly(
            context: Context,
            campaignId: String,
        ) {
            val input =
                Data
                    .Builder()
                    .putString(KEY_CAMPAIGN_ID, campaignId)
                    .putLong(KEY_RUN_ENDS, NearbyUnlockTimes.firstRunEnds(Clock.System.now()).toEpochMilliseconds())
                    .build()
            enqueue(context, ExistingWorkPolicy.KEEP, input)
        }

        /** Stops sending, because an alarm rings and its service sends now, or because of a sign-out. */
        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        }

        private fun enqueue(
            context: Context,
            policy: ExistingWorkPolicy,
            input: Data,
            delay: Duration = Duration.ZERO,
        ) {
            val request =
                OneTimeWorkRequestBuilder<NearbyUnlockWorker>()
                    .setInputData(input)
                    .setInitialDelay(delay.toJavaDuration())
                    .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(WORK_NAME, policy, request)
        }
    }
}
