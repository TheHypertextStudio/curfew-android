package studio.hypertext.curfew.screenshots

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import studio.hypertext.curfew.readiness.AlarmSoundCheckState
import studio.hypertext.curfew.readiness.ReadinessAction
import kotlin.time.Instant

/**
 * Fixed Sunday instant used by catalog screenshot fixtures so weekly alarm previews always
 * resolve Monday as the next occurrence regardless of host date or timezone.
 */
internal val fixedCatalogInstant: Instant =
    LocalDate(2030, 10, 20)
        .atTime(12, 0)
        .toInstant(TimeZoneContext.System.currentTimeZone(), TransitionHandler.USE_OFFSET_BEFORE)

internal val fixedDate = LocalDate(2030, 10, 23)
internal val fixedTime = LocalTime(7, 0)
internal val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)

internal fun draft(weekly: Boolean) =
    AlarmSetupDraft("example-alarm", fixedTime, if (weekly) null else fixedDate, if (weekly) weekdays else emptySet())

internal fun alarm(
    weekly: Boolean = false,
    enabled: Boolean = true,
    complete: Boolean = false,
) = SavedSunriseAlarm(
    SunriseSchedule(
        "example-alarm",
        fixedTime,
        if (weekly) null else fixedDate,
        if (weekly) weekdays else emptySet(),
        enabled,
        "example-checkin",
    ),
    null,
    if (complete) fixedDate else null,
)

/** Two catalog apps chosen for the bedtime fixtures; both are entries in the reviewed list. */
internal val chosenEntertainmentApps = setOf("com.zhiliaoapp.musically", "com.google.android.youtube")

/** A reason long enough to end bedtime. */
internal const val BEDTIME_STOP_REASON = "My sister’s flight was cancelled and I’m helping her find a room."

/** An active eight-hour bedtime session; the catalog never evaluates its expiry. */
internal val bedtimeSession =
    EnforcementSession(
        sessionId = "example-session",
        purpose = EnforcementPurpose.BEDTIME,
        startEpochMs = 0,
        elapsedRealtimeStartMs = 0,
        durationMinutes = 480,
        wallClockExpiryEpochMs = 480L * 60 * 1000,
        chosenAppPackages = chosenEntertainmentApps,
        consentRevision = 1,
        state = EnforcementSessionState.ACTIVE,
    )

internal fun readinessAction(id: String): ReadinessAction? =
    when (id) {
        "readiness_exact" -> ReadinessAction.GRANT_EXACT_ALARM_ACCESS

        "readiness_notifications" -> ReadinessAction.GRANT_NOTIFICATIONS

        "readiness_fullscreen" -> ReadinessAction.GRANT_FULL_SCREEN_ACCESS

        "readiness_channel" -> ReadinessAction.REPAIR_ALARM_CHANNEL

        "readiness_volume" -> ReadinessAction.RAISE_ALARM_VOLUME

        "readiness_sound", "readiness_sound_playing", "readiness_sound_heard",
        "readiness_sound_failed", "readiness_sound_saving", "readiness_sound_save_failed",
        -> ReadinessAction.PLAY_TEST_SOUND

        "readiness_limits" -> ReadinessAction.ACKNOWLEDGE_LIMITATIONS

        else -> null
    }

internal fun readinessSoundState(id: String): AlarmSoundCheckState =
    when (id) {
        "readiness_sound_playing" -> AlarmSoundCheckState.PLAYING
        "readiness_sound_heard" -> AlarmSoundCheckState.AWAITING_CONFIRMATION
        "readiness_sound_failed" -> AlarmSoundCheckState.FAILED
        "readiness_sound_saving" -> AlarmSoundCheckState.SAVING
        "readiness_sound_save_failed" -> AlarmSoundCheckState.SAVE_FAILED
        else -> AlarmSoundCheckState.CLOSED
    }
