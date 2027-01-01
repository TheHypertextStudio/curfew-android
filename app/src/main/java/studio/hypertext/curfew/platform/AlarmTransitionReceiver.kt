package studio.hypertext.curfew.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.LocalAlarmTransition
import studio.hypertext.curfew.callback.CallbackConfigurationRepository
import studio.hypertext.curfew.callback.CallbackPollScheduler
import studio.hypertext.curfew.di.ApplicationScope
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.di.suspendRunCatching
import studio.hypertext.curfew.sync.WakeStatusPublisher
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Handles scheduled Android alarm transitions. It applies local campaign state and playback
 * changes within Android's broadcast window before attempting optional wake-status publication on
 * the application scope.
 */
@AndroidEntryPoint
class AlarmTransitionReceiver : BroadcastReceiver() {
    @Inject internal lateinit var callbackPolling: CallbackPollScheduler

    @Inject @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    @Inject lateinit var statusPublisher: WakeStatusPublisher

    @Inject lateinit var runtimeRepository: AlarmRuntimeRepository

    @Inject lateinit var callbackConfigurationRepository: CallbackConfigurationRepository

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != AndroidAlarmClockGateway.ACTION_ALARM_TRANSITION) return
        val campaignId = intent.getStringExtra(AndroidAlarmClockGateway.EXTRA_CAMPAIGN_ID) ?: return
        val pendingResult = goAsync()
        applicationScope.launch(ioDispatcher) {
            var applied: AlarmCampaignState? = null
            LocalAlarmTransition(
                applyLocal = {
                    withTimeout(8_500L) {
                        applied = transition(context.applicationContext, campaignId)
                    }
                },
                finishLocal = { pendingResult.finish() },
                publish = {
                    applied?.let { statusPublisher.publish(it, transitionInstant(it)) }
                },
                onPublicationFailure = { android.util.Log.w("SunriseStatus", "Wake status could not be published") },
            ).deliver()
        }
    }

    private suspend fun transition(
        context: Context,
        campaignId: String,
    ): AlarmCampaignState? {
        val current = runtimeRepository.recover(campaignId) ?: return null
        val gateway = AndroidAlarmClockGateway(context)
        when (current) {
            is AlarmCampaignState.Scheduled -> {
                runtimeRepository.nextTransitionAt(campaignId)?.let { gateway.setAlarmClock(campaignId, it) }
            }

            is AlarmCampaignState.Ringing -> {
                val definition =
                    runtimeRepository.callbackId(campaignId)?.let {
                        callbackConfigurationRepository.find(it)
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
                runtimeRepository.nextTransitionAt(campaignId)?.let { gateway.setAlarmClock(campaignId, it) }
            }

            is AlarmCampaignState.Quiet -> {
                runtimeRepository.nextTransitionAt(campaignId)?.let { gateway.setAlarmClock(campaignId, it) }
            }

            is AlarmCampaignState.Overridden,
            is AlarmCampaignState.Satisfied,
            -> {
                suspendRunCatching { SunriseScheduler(context).completeOccurrence(campaignId) }
                    .onFailure { android.util.Log.w("SunriseCompletion", "Next alarm needs attention") }
            }
        }
        return current
    }

    private fun transitionInstant(state: AlarmCampaignState): Instant =
        when (state) {
            is AlarmCampaignState.Scheduled -> Clock.System.now()
            is AlarmCampaignState.Ringing -> state.ringStartedAt
            is AlarmCampaignState.Quiet -> state.nextAttemptAt.minus(state.policy.quietDuration)
            is AlarmCampaignState.Satisfied -> state.satisfiedAt
            is AlarmCampaignState.Overridden -> state.overriddenAt
        }
}
