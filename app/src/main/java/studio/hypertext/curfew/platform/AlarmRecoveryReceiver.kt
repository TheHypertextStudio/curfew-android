package studio.hypertext.curfew.platform

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.di.ApplicationScope
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.di.goAsyncBounded
import studio.hypertext.curfew.di.suspendRunCatching
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * Reconciles saved alarms after foreground recovery and relevant Android broadcasts under bounded
 * async execution. It restores scheduling before rebuilding missing platform alarm-clock
 * transitions.
 */
@AndroidEntryPoint
class AlarmRecoveryReceiver : BroadcastReceiver() {
    @Inject @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val supported = intent.action in SUPPORTED_ACTIONS
        if (!supported) return
        val appContext = context.applicationContext
        val isBootCompleted = intent.action == Intent.ACTION_BOOT_COMPLETED
        goAsyncBounded(applicationScope, ioDispatcher) {
            if (isBootCompleted) {
                // Bedtime disarms after a reboot; an in-progress work block resumes.
                suspendRunCatching {
                    studio.hypertext.curfew.enforcement
                        .EnforcementPreferences(appContext)
                        .recoverAfterReboot(System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime())
                }
            }
            // A checkpoint failure must not stop the wake alarm from being restored, so it runs first and alone.
            suspendRunCatching { CheckpointScheduling.rescheduleAll(appContext) }
            restorePending(appContext)
        }
    }

    private suspend fun restorePending(context: Context) {
        // Readiness failure for tomorrow must not prevent recovery of today's active alarm.
        suspendRunCatching { SunriseScheduler(context).restore() }
            .onFailure { android.util.Log.w("SunriseRecovery", "Saved schedule needs attention") }
        // Hold the schedule lock through registration so a later disable cancels it.
        SunriseScheduler.serialized {
            val gateway = AndroidAlarmClockGateway(context)
            if (!gateway.canScheduleExactAlarms()) return@serialized
            val repository = AlarmRuntimeRepository(context)
            repository.pendingSnapshots().forEach { snapshot ->
                val state = repository.recover(snapshot.state.campaignId) ?: return@forEach
                val next =
                    when (state) {
                        is AlarmCampaignState.Scheduled -> state.startsAt

                        // BOOT_COMPLETED cannot directly launch a media-playback FGS on Android 15+.
                        // A user-visible alarm-clock transition immediately re-enters the normal path.
                        is AlarmCampaignState.Ringing -> Clock.System.now().plus(5.seconds)

                        is AlarmCampaignState.Quiet -> repository.nextTransitionAt(state.campaignId)

                        is AlarmCampaignState.Overridden,
                        is AlarmCampaignState.Satisfied,
                        -> null
                    }
                if (next != null) gateway.setAlarmClock(state.campaignId, next)
            }
        }
    }

    companion object {
        private const val ACTION_RETRY_PLAYBACK = "studio.hypertext.curfew.action.RETRY_PLAYBACK"

        internal fun requestPlaybackRetry(context: Context) {
            context.applicationContext.sendBroadcast(
                Intent(context, AlarmRecoveryReceiver::class.java)
                    .setAction(ACTION_RETRY_PLAYBACK)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
            )
        }

        private val SUPPORTED_ACTIONS =
            setOf(
                ACTION_RETRY_PLAYBACK,
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            )
    }
}
