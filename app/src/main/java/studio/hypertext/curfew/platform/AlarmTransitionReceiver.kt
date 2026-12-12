package studio.hypertext.curfew.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.LocalAlarmTransition
import studio.hypertext.curfew.callback.CallbackConfigurationRepository
import studio.hypertext.curfew.callback.CallbackPollScheduler
import studio.hypertext.curfew.sync.WakeStatusPublisher
import studio.hypertext.curfew.sync.WakeSyncScheduler
import java.time.Instant
import javax.inject.Inject

/**
 * Handles scheduled Android alarm transitions. It applies local campaign state and playback
 * changes before attempting optional wake-status publication.
 */
@AndroidEntryPoint
class AlarmTransitionReceiver : BroadcastReceiver() {
    @Inject internal lateinit var callbackPolling: CallbackPollScheduler

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != AndroidAlarmClockGateway.ACTION_ALARM_TRANSITION) return
        val campaignId = intent.getStringExtra(AndroidAlarmClockGateway.EXTRA_CAMPAIGN_ID) ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            var applied: AlarmCampaignState? = null
            LocalAlarmTransition(
                applyLocal = { applied = transition(context.applicationContext, campaignId) },
                finishLocal = { pendingResult.finish() },
                publish = {
                    applied?.let { WakeStatusPublisher(context.applicationContext).publish(it, transitionInstant(it)) }
                },
                onPublicationFailure = { android.util.Log.w("SunriseStatus", "Wake status could not be published") },
            ).deliver()
        }
    }

    private suspend fun transition(
        context: Context,
        campaignId: String,
    ): AlarmCampaignState? {
        val repository = AlarmRuntimeRepository(context)
        val current = repository.recover(campaignId) ?: return null
        val gateway = AndroidAlarmClockGateway(context)
        when (current) {
            is AlarmCampaignState.Scheduled -> {
                repository.nextTransitionAt(campaignId)?.let { gateway.setAlarmClock(campaignId, it) }
            }

            is AlarmCampaignState.Ringing -> {
                val definition =
                    repository.callbackId(campaignId)?.let {
                        CallbackConfigurationRepository(context).find(it)
                    }
                ContextCompat.startForegroundService(
                    context,
                    PerpetualAlarmService.startIntent(
                        context,
                        current.campaignId,
                        current.attempt,
                        definition?.displayLabel,
                        definition?.actionUrl,
                    ),
                )
                if (definition != null) callbackPolling.schedule(campaignId)
                repository.nextTransitionAt(campaignId)?.let { gateway.setAlarmClock(campaignId, it) }
            }

            is AlarmCampaignState.Quiet -> {
                repository.nextTransitionAt(campaignId)?.let { gateway.setAlarmClock(campaignId, it) }
            }

            is AlarmCampaignState.Overridden,
            is AlarmCampaignState.Satisfied,
            -> {
                runCatching { SunriseScheduler(context).completeOccurrence(campaignId) }
                    .onFailure { android.util.Log.w("SunriseCompletion", "Next alarm needs attention") }
            }
        }
        return current
    }

    private fun transitionInstant(state: AlarmCampaignState): Instant =
        when (state) {
            is AlarmCampaignState.Scheduled -> Instant.now()
            is AlarmCampaignState.Ringing -> state.ringStartedAt
            is AlarmCampaignState.Quiet -> state.nextAttemptAt.minus(state.policy.quietDuration)
            is AlarmCampaignState.Satisfied -> state.satisfiedAt
            is AlarmCampaignState.Overridden -> state.overriddenAt
        }
}
