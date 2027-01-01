package studio.hypertext.curfew.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import studio.hypertext.curfew.checkpoint.CheckpointAlarmGateway
import kotlin.time.Instant

/**
 * Checkpoints use plain exact alarms rather than `setAlarmClock`. An alarm-clock entry
 * shows an alarm icon in the status bar and in the system clock, and a mood prompt is not an alarm.
 */
class AndroidCheckpointAlarmGateway(
    context: Context,
) : CheckpointAlarmGateway {
    private val applicationContext = context.applicationContext
    private val alarmManager = applicationContext.getSystemService(AlarmManager::class.java)

    override fun schedule(
        checkpointId: String,
        at: Instant,
    ) {
        arm(at, fireIntent(checkpointId, scheduledAt = at, deferred = false))
    }

    override fun scheduleDeferred(
        checkpointId: String,
        at: Instant,
    ) {
        arm(at, fireIntent(checkpointId, scheduledAt = at, deferred = true))
    }

    override fun cancel(checkpointId: String) {
        alarmManager.cancel(fireIntent(checkpointId, scheduledAt = Instant.fromEpochSeconds(0), deferred = false))
        alarmManager.cancel(fireIntent(checkpointId, scheduledAt = Instant.fromEpochSeconds(0), deferred = true))
    }

    private fun arm(
        at: Instant,
        intent: PendingIntent,
    ) {
        // Without exact-alarm access the prompt still fires, only a few minutes late.
        if (alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilliseconds(), intent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilliseconds(), intent)
        }
    }

    private fun fireIntent(
        checkpointId: String,
        scheduledAt: Instant,
        deferred: Boolean,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            applicationContext,
            if (deferred) checkpointId.hashCode() xor DEFER_REQUEST_MASK else checkpointId.hashCode(),
            Intent(applicationContext, CheckpointReceiver::class.java)
                .setAction(ACTION_FIRE)
                .putExtra(EXTRA_CHECKPOINT_ID, checkpointId)
                .putExtra(EXTRA_SCHEDULED_AT, scheduledAt.toEpochMilliseconds())
                .putExtra(EXTRA_DEFERRED, deferred),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        const val ACTION_FIRE = "studio.hypertext.curfew.action.CHECKPOINT_FIRE"
        const val EXTRA_CHECKPOINT_ID = "checkpoint_id"
        const val EXTRA_SCHEDULED_AT = "scheduled_at"
        const val EXTRA_DEFERRED = "deferred"
        private const val DEFER_REQUEST_MASK = 0x5A5A5A5A
    }
}
