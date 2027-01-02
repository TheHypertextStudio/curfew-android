package studio.hypertext.curfew.platform

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseOccurrenceCompletion
import studio.hypertext.curfew.alarm.SunriseOccurrencePhase
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.alarm.SunriseScheduleController
import studio.hypertext.curfew.alarm.SunriseScheduleLock
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.alarm.sharedWeek
import studio.hypertext.curfew.alarm.withWeek
import studio.hypertext.curfew.callback.CallbackPollScheduler
import studio.hypertext.curfew.callback.callbackPollScheduler
import studio.hypertext.curfew.checkin.CheckInCatalog
import studio.hypertext.curfew.checkin.PlaceAlarmCompletion
import studio.hypertext.curfew.checkin.PlaceCheckInAlarmLifecycle
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.SunriseAlarmPreferences
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Single DataStore delegate for the Sunrise schedule journal. Reusing it keeps Activity,
 * service, and worker readers on the same saved schedule.
 */
private val Context.sunriseAlarmDataStore by preferencesDataStore(name = "sunrise_alarm")

/**
 * Owns Android scheduling for Sunrise. It adapts the schedule controller to alarm-clock
 * delivery and the alarm journal, and uses the injected polling scheduler to retry an
 * interrupted completion.
 */
internal class SunriseScheduler(
    context: Context,
    injectedCallbackPolling: CallbackPollScheduler? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PlaceCheckInAlarmLifecycle {
    private val context = context.applicationContext
    private val callbackPolling by lazy { injectedCallbackPolling ?: this.context.callbackPollScheduler() }
    private val preferences = SunriseAlarmPreferences(this.context.sunriseAlarmDataStore)
    private val repository = AlarmRuntimeRepository(this.context)
    val state = preferences.state
    private val bedtime by lazy { ScheduledBedtime(this.context) }

    private val runtime by lazy {
        val campaigns =
            object : SunriseCampaignStore {
                override suspend fun load(campaignId: String) = repository.load(campaignId)

                override suspend fun callbackId(campaignId: String) = repository.callbackId(campaignId)

                override suspend fun putScheduled(
                    state: AlarmCampaignState.Scheduled,
                    callbackId: String?,
                ) {
                    repository.save(state, callbackId = callbackId, clearCallbackId = callbackId == null)
                }

                override suspend fun removeScheduled(campaignId: String) {
                    val dao = CurfewDatabase.open(this@SunriseScheduler.context).alarmCampaignDao()
                    dao.deleteScheduled(campaignId)
                    callbackPolling.cancel(campaignId)
                }
            }
        SunriseCampaignRuntime(
            campaigns,
            AndroidAlarmClockGateway(this.context),
            NativeDeviceProofAuthenticator(this.context).deviceId(),
        ) { callbackId ->
            val prefs = CurfewPreferences(this.context).state.first()
            val readinessOk = AndroidAlarmReadiness(this.context).evaluate(prefs).canArm
            if (callbackId == null) {
                readinessOk
            } else {
                val catalog = CheckInCatalog(this.context)
                val method = catalog.find(callbackId)
                readinessOk &&
                    prefs.isCallbackReady(callbackId) && method?.available == true &&
                    (!method.placeCode || catalog.placeCameraReady())
            }
        }
    }

    private val controller by lazy { SunriseScheduleController(preferences, runtime, this.context::deviceClock, SunriseScheduleLock.mutex) }

    suspend fun save(
        schedule: SunriseSchedule,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZoneContext.System.currentTimeZone(),
    ): SavedSunriseAlarm =
        withContext(ioDispatcher) {
            controller.save(schedule, now, zone).also { bedtime.apply(it, now, zone) }
        }

    /** Turns the saved alarm on or off. Its bedtimes go on for 24 hours after it is turned off. */
    suspend fun setEnabled(
        enabled: Boolean,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZoneContext.System.currentTimeZone(),
    ): SavedSunriseAlarm? =
        withContext(ioDispatcher) {
            controller.setEnabled(enabled, now, zone)?.also { bedtime.apply(it, now, zone) }
        }

    /** Takes the week another of the account's devices set. */
    suspend fun adopt(
        week: WeekPlan,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZoneContext.System.currentTimeZone(),
    ): SavedSunriseAlarm? =
        withContext(ioDispatcher) {
            controller.adopt(week, now, zone)?.also { bedtime.apply(it, now, zone) }
        }

    override suspend fun revokeCondition(
        id: String,
        revoke: suspend () -> Unit,
    ) = withContext(ioDispatcher) {
        controller.revokeCondition(id, Clock.System.now(), TimeZoneContext.System.currentTimeZone(), revoke)
        bedtime.apply(preferences.read())
    }

    suspend fun restore(
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZoneContext.System.currentTimeZone(),
    ): SavedSunriseAlarm? =
        withContext(ioDispatcher) {
            // Bedtime does not depend on whether the morning alarm can still be armed.
            bedtime.apply(controller.settle(now), now, zone)
            controller.restore(now, zone)
        }

    /** The saved alarm, or null before the first one is set. */
    suspend fun saved(): SavedSunriseAlarm? = withContext(ioDispatcher) { preferences.read() }

    /** Resolves the next end of a night strictly after [after], or null when the alarm is off. */
    suspend fun nextScheduledUnlock(
        after: Instant,
        zone: TimeZone = TimeZoneContext.System.currentTimeZone(),
    ): Instant? =
        withContext(ioDispatcher) {
            preferences
                .read()
                ?.let { saved -> saved.sharedWeek?.let(saved.schedule::withWeek) ?: saved.schedule }
                ?.nextOccurrence(after, zone)
                ?.startsAt
        }

    suspend fun consume(campaignId: String): SavedSunriseAlarm? = withContext(ioDispatcher) { controller.consume(campaignId) }

    suspend fun completeOccurrence(campaignId: String) =
        withContext(ioDispatcher) {
            SunriseOccurrenceCompletion(
                consume = { consume(it) },
                scheduleNext = { restore() },
                cancelTransition = { AndroidAlarmClockGateway(context).cancel(it) },
                cancelPolling = callbackPolling::cancel,
            ).complete(campaignId)
        }

    /** Finish an alarm already released by a place code and enqueue follow-up if needed. */
    override suspend fun finishOccurrence(campaignId: String): PlaceAlarmCompletion =
        try {
            completeOccurrence(campaignId)
            PlaceAlarmCompletion.COMPLETE
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            try {
                callbackPolling.schedule(campaignId)
            } catch (_: Exception) {
                Log.w(LOG_TAG, RETRY_UNAVAILABLE_MESSAGE)
            }
            PlaceAlarmCompletion.NEXT_ALARM_UNAVAILABLE
        }

    suspend fun currentPhase(): SunriseOccurrencePhase? =
        withContext(ioDispatcher) {
            preferences.read()?.occurrence?.let { runtime.phase(it.campaignId) }
        }

    companion object {
        private const val LOG_TAG = "SunriseScheduler"
        private const val RETRY_UNAVAILABLE_MESSAGE = "Could not request alarm completion retry"

        suspend fun <T> serialized(action: suspend () -> T): T = SunriseScheduleLock.serialized(action)
    }
}
