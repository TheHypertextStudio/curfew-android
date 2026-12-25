package studio.hypertext.curfew.sync

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.alarm.AlarmReleasePublisher
import studio.hypertext.curfew.protocols.Result
import studio.hypertext.curfew.protocols.WakeOutcome
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Tells the account's other devices that the owner stopped this phone's alarm, so they open too.
 * Devices without account key material stop their own alarm and have no wake outcome to send.
 * A sync error cannot undo the local alarm release.
 */
internal class AccountAlarmReleasePublisher(
    context: Context,
) : AlarmReleasePublisher {
    private val context = context.applicationContext

    override suspend fun publish(
        campaignId: String,
        releasedAt: Instant,
        result: Result,
    ) {
        try {
            val device = NativeDeviceProofAuthenticator(context).deviceId()
            val queued =
                WakeOutboxPublisher(context).publish(
                    WakeOutcome(
                        campaignId = campaignId,
                        // Readers on other platforms parse at most milliseconds.
                        releasedAt = releasedAt.truncatedTo(ChronoUnit.MILLIS).toString(),
                        result = result,
                        satisfyingDeviceId = device,
                    ),
                    writerDeviceId = device,
                    version = INITIAL_WAKE_VERSION,
                )
            if (queued && AndroidSyncPolicy(context).isAutoSyncAllowed()) {
                WakeSyncScheduler.accelerate(context)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Log.w(LOG_TAG, SYNC_DELAY_MESSAGE)
        }
    }

    private companion object {
        const val LOG_TAG = "AlarmRelease"
        const val SYNC_DELAY_MESSAGE = "Alarm stopped here; account sync needs attention"
        const val INITIAL_WAKE_VERSION = 1L
    }
}
