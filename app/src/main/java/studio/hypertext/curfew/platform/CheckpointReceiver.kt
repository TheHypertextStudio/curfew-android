package studio.hypertext.curfew.platform

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.datetime.TimeZoneContext
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.checkpoint.CheckpointDeferralPolicy
import studio.hypertext.curfew.checkpoint.CheckpointPlanner
import studio.hypertext.curfew.checkpoint.CheckpointScheduler
import studio.hypertext.curfew.checkpoint.DeferralContext
import studio.hypertext.curfew.checkpoint.DeferralDecision
import studio.hypertext.curfew.di.ApplicationScope
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.di.goAsyncBounded
import studio.hypertext.curfew.persistence.CheckpointRepository
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Instant

/** Rebuilds every checkpoint alarm from storage. Alarms do not survive a reboot or an app update. */
object CheckpointScheduling {
    suspend fun rescheduleAll(
        context: Context,
        knownIds: Set<String> = emptySet(),
    ) {
        val planner = CheckpointPlanner(CheckpointScheduler(), AndroidCheckpointAlarmGateway(context))
        planner
            .rescheduleAll(
                CheckpointRepository(context).definitions(),
                TimeZoneContext.System.currentTimeZone(),
                knownIds,
            )
    }
}

/**
 * Manifest-registered receiver for the checkpoint alarm. It reads the checkpoint id, scheduled
 * time, and deferral flag from the intent and finishes the work on an IO coroutine under bounded
 * `goAsync`, which Android limits to roughly ten seconds. Do not rename it, because the manifest
 * and scheduled PendingIntents reference it.
 */
@AndroidEntryPoint
class CheckpointReceiver : BroadcastReceiver() {
    @Inject @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    @Inject lateinit var checkpointRepository: CheckpointRepository

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != AndroidCheckpointAlarmGateway.ACTION_FIRE) return
        val checkpointId = intent.getStringExtra(AndroidCheckpointAlarmGateway.EXTRA_CHECKPOINT_ID) ?: return
        val scheduledAt =
            intent
                .getLongExtra(AndroidCheckpointAlarmGateway.EXTRA_SCHEDULED_AT, -1L)
                .takeIf { it > 0L }
                ?.let(Instant::fromEpochMilliseconds)
        val deferred = intent.getBooleanExtra(AndroidCheckpointAlarmGateway.EXTRA_DEFERRED, false)
        goAsyncBounded(applicationScope, ioDispatcher) {
            fire(context.applicationContext, checkpointId, scheduledAt, deferred)
        }
    }

    private suspend fun fire(
        context: Context,
        checkpointId: String,
        scheduledAt: Instant?,
        deferred: Boolean,
    ) {
        val gateway = AndroidCheckpointAlarmGateway(context)
        val definition = checkpointRepository.definition(checkpointId)
        if (definition == null) {
            gateway.cancel(checkpointId)
            return
        }
        // Reschedule recurring alarms first so a failure while posting cannot silence later days.
        if (!deferred) {
            CheckpointPlanner(CheckpointScheduler(), gateway)
                .rescheduleAfterFire(definition, scheduledAt, TimeZoneContext.System.currentTimeZone())
        }
        if (!definition.enabled) return

        val wakeAlarmActive =
            AlarmRuntimeRepository(context).pending().any {
                it is AlarmCampaignState.Ringing || it is AlarmCampaignState.Quiet
            }
        val audioMode = context.getSystemService(AudioManager::class.java)?.mode ?: AudioManager.MODE_NORMAL
        val inPhoneCall =
            audioMode == AudioManager.MODE_IN_CALL ||
                audioMode == AudioManager.MODE_IN_COMMUNICATION ||
                audioMode == AudioManager.MODE_RINGTONE
        val filter =
            context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
                ?: NotificationManager.INTERRUPTION_FILTER_ALL
        val dndActive =
            filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN

        val now = Clock.System.now()
        when (
            val decision =
                CheckpointDeferralPolicy.decide(DeferralContext(wakeAlarmActive, inPhoneCall, dndActive, deferred))
        ) {
            is DeferralDecision.Defer -> {
                gateway.scheduleDeferred(checkpointId, now.plus(decision.delay))
            }

            DeferralDecision.DropAsMissed -> {
                checkpointRepository.recordMissed(checkpointId, definition.name, now)
            }

            DeferralDecision.Deliver -> {
                val responseId = checkpointRepository.open(checkpointId, definition.name, now)
                CheckpointNotifier.show(context, definition, responseId)
            }
        }
    }
}
