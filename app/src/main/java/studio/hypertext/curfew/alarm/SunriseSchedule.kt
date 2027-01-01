package studio.hypertext.curfew.alarm

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.util.UUID
import kotlin.time.Instant

data class SunriseOccurrence(
    val campaignId: String,
    val localDate: LocalDate,
    val startsAt: Instant,
)

data class SunriseSchedule(
    val id: String,
    val wakeTime: LocalTime,
    val onceDate: LocalDate?,
    val weekdays: Set<DayOfWeek>,
    val enabled: Boolean,
    val callbackId: String? = null,
    val times: WeeklyTimes = WeeklyTimes.NONE,
) {
    init {
        require(id.isNotBlank()) { "a schedule needs an identity" }
        require(callbackId == null || callbackId.isNotBlank()) { "check-in id cannot be blank" }
        require(
            (onceDate != null && weekdays.isEmpty()) ||
                (onceDate == null && weekdays.isNotEmpty()),
        ) {
            "choose one night or at least one repeating weekday"
        }
        require(times.coversOnly(weekdays)) { "a day that is off cannot have its own times" }
    }

    /** The alarm time on mornings that fall on [day]. */
    fun wakeTimeOn(day: DayOfWeek): LocalTime = times.wakeTimes[day] ?: wakeTime

    /**
     * The alarm time on the next repeating morning after [now], whether or not the alarm is on. A
     * one-night alarm that has passed keeps its usual time.
     */
    fun upcomingWakeTime(
        now: Instant,
        zone: TimeZone,
    ): LocalTime {
        val next = copy(enabled = true).nextOccurrence(now, zone) ?: return wakeTime
        return wakeTimeOn(next.localDate.dayOfWeek)
    }

    fun nextOccurrence(
        after: Instant,
        zone: TimeZone,
    ): SunriseOccurrence? {
        if (!enabled) return null
        val firstDate = onceDate ?: after.toLocalDateTime(zone).date
        val dates =
            if (onceDate != null) listOf(firstDate) else (0L..7L).map { firstDate.plus(it, DateTimeUnit.DAY) }
        val resolver = WakeScheduleResolver()
        return dates
            .asSequence()
            .filter { onceDate != null || it.dayOfWeek in weekdays }
            .map { date ->
                SunriseOccurrence(
                    // Local identity survives timezone reconciliation without creating a second morning.
                    campaignId = UUID.nameUUIDFromBytes("$id:$date".toByteArray(Charsets.UTF_8)).toString(),
                    localDate = date,
                    startsAt = resolver.resolve(date, wakeTimeOn(date.dayOfWeek), zone),
                )
            }.firstOrNull { it.startsAt > after }
    }
}
