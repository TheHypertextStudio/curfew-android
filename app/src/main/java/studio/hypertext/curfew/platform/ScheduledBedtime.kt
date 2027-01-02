package studio.hypertext.curfew.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import studio.hypertext.curfew.alarm.BedtimeWindow
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.alarm.bedtimeWindow
import studio.hypertext.curfew.alarm.lockSchedule
import studio.hypertext.curfew.enforcement.EnforcementPreferences
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import studio.hypertext.curfew.enforcement.UsageAccessEnforcementService
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Turns the saved week's bedtimes into protection sessions. It starts the night that is running
 * and arms one alarm for the next bedtime and one for the start of a waiting week. Call [apply]
 * whenever the schedule is saved or restored, and when either alarm fires.
 */
internal class ScheduledBedtime(
    context: Context,
) {
    private val context = context.applicationContext
    private val preferences = EnforcementPreferences(context)
    private val alarms = this.context.getSystemService(AlarmManager::class.java)

    suspend fun apply(
        alarm: SavedSunriseAlarm?,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZoneContext.System.currentTimeZone(),
    ) {
        // The nights that block can outlast the alarm they were saved with.
        val schedule = alarm?.lockSchedule
        val window = schedule?.bedtimeWindow(now, zone)
        preferences.settleClock(now.toEpochMilliseconds(), SystemClock.elapsedRealtime())
        if (window != null && now in window) start(window, now)
        // A session that was already running can end before the night does.
        val retry = window?.takeIf { now in it }?.let { preferences.bedtimeRetryAt(it.morning, now) }
        arm(NEXT_BEDTIME, retry ?: nextBedtime(schedule, window, now, zone))
        arm(WEEK_START, alarm?.pending?.end?.at)
    }

    private suspend fun start(
        window: BedtimeWindow,
        now: Instant,
    ) {
        // Rounded up, so elapsed time cannot end the session before the alarm time does.
        val minutes =
            ((window.endsAt - now) + (SECONDS_PER_MINUTE - 1).seconds)
                .inWholeMinutes
                .toInt()
        val started =
            preferences.startScheduledBedtime(
                window.morning,
                EnforcementSession(
                    sessionId = Uuid.random().toString(),
                    purpose = EnforcementPurpose.BEDTIME,
                    startEpochMs = now.toEpochMilliseconds(),
                    elapsedRealtimeStartMs = SystemClock.elapsedRealtime(),
                    durationMinutes = minutes,
                    wallClockExpiryEpochMs = window.endsAt.toEpochMilliseconds(),
                    chosenAppPackages = emptySet(),
                    consentRevision = CONSENT_REVISION,
                    state = EnforcementSessionState.ACTIVE,
                ),
            )
        if (started) UsageAccessEnforcementService.sync(context)
    }

    private fun nextBedtime(
        schedule: SunriseSchedule?,
        window: BedtimeWindow?,
        now: Instant,
        zone: TimeZone,
    ): Instant? {
        if (window == null || window.startsAt > now) return window?.startsAt
        // During a night, the next bedtime is the one after this night ends.
        return schedule?.bedtimeWindow(window.endsAt, zone)?.startsAt
    }

    /** Sets the alarm named [requestCode] to restore the schedule [at] that time, or clears it. */
    private fun arm(
        requestCode: Int,
        at: Instant?,
    ) {
        val intent =
            PendingIntent.getBroadcast(
                context,
                requestCode,
                Intent(context, BedtimeReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        if (at == null) {
            alarms.cancel(intent)
        } else if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilliseconds(), intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilliseconds(), intent)
        }
    }

    private companion object {
        const val NEXT_BEDTIME = 0x42454454
        const val WEEK_START = 0x5745454B
        const val CONSENT_REVISION = 1
        const val SECONDS_PER_MINUTE = 60L
    }
}
