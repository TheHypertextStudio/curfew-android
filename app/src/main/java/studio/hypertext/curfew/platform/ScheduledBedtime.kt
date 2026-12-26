package studio.hypertext.curfew.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import studio.hypertext.curfew.alarm.BedtimeWindow
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.alarm.bedtimeWindow
import studio.hypertext.curfew.enforcement.EnforcementPreferences
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import studio.hypertext.curfew.enforcement.UsageAccessEnforcementService
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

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
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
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
            Duration
                .between(now, window.endsAt)
                .plusSeconds(SECONDS_PER_MINUTE - 1)
                .toMinutes()
                .toInt()
        val started =
            EnforcementPreferences(context).startScheduledBedtime(
                window.morning,
                EnforcementSession(
                    sessionId = UUID.randomUUID().toString(),
                    purpose = EnforcementPurpose.BEDTIME,
                    startEpochMs = now.toEpochMilli(),
                    elapsedRealtimeStartMs = SystemClock.elapsedRealtime(),
                    durationMinutes = minutes,
                    wallClockExpiryEpochMs = window.endsAt.toEpochMilli(),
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
        zone: ZoneId,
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
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.startsAt.toEpochMilli(), intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.startsAt.toEpochMilli(), intent)
        }
    }

    private companion object {
        const val REQUEST_CODE = 0x42454454
        const val CONSENT_REVISION = 1
        const val SECONDS_PER_MINUTE = 60L
    }
}
