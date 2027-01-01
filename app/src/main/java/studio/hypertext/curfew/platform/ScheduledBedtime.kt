package studio.hypertext.curfew.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import studio.hypertext.curfew.alarm.BedtimeWindow
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.alarm.bedtimeWindow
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
 * and arms one alarm for the next bedtime. Call [apply] whenever the schedule is saved or
 * restored, and when that alarm fires.
 */
internal class ScheduledBedtime(
    context: Context,
) {
    private val context = context.applicationContext
    private val alarms = this.context.getSystemService(AlarmManager::class.java)

    suspend fun apply(
        schedule: SunriseSchedule?,
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZoneContext.System.currentTimeZone(),
    ) {
        val window = schedule?.bedtimeWindow(now, zone)
        if (window != null && now in window) start(window, now)
        arm(schedule, window, now, zone)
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
            EnforcementPreferences(context).startScheduledBedtime(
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

    private fun arm(
        schedule: SunriseSchedule?,
        window: BedtimeWindow?,
        now: Instant,
        zone: TimeZone,
    ) {
        val intent =
            PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                Intent(context, BedtimeReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        // During a night, the next bedtime is the one after this night ends.
        val next =
            window?.let {
                if (it.startsAt > now) it else schedule?.bedtimeWindow(it.endsAt, zone)
            }
        if (next == null) {
            alarms.cancel(intent)
        } else if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.startsAt.toEpochMilliseconds(), intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.startsAt.toEpochMilliseconds(), intent)
        }
    }

    private companion object {
        const val REQUEST_CODE = 0x42454454
        const val CONSENT_REVISION = 1
        const val SECONDS_PER_MINUTE = 60L
    }
}
