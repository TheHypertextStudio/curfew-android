package studio.hypertext.curfew.enforcement

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import studio.hypertext.curfew.docket.DocketActiveWork
import studio.hypertext.curfew.docket.DocketTrackingState
import kotlin.time.Instant

/**
 * Turns the weekly work schedule into claims. It is pure: the caller passes the zone, so tests
 * and DST changes never depend on the device default.
 */
object ScheduleWorkSource {
    /** Returns one claim per schedule window that covers [nowEpochMs] in [zone]. */
    fun claimsAt(
        settings: WorkBlockSettings,
        nowEpochMs: Long,
        zone: TimeZone,
    ): List<WorkBlockClaim> {
        val now = Instant.fromEpochMilliseconds(nowEpochMs).toLocalDateTime(zone)
        val date = now.date
        val minute = now.hour * MINUTES_PER_HOUR + now.minute
        return settings.schedule
            .filter {
                it.isValid && date.dayOfWeek.isoDayNumber in it.days && minute in it.startMinute until it.endMinute
            }.map { window ->
                WorkBlockClaim(
                    key = "schedule:${window.id}:$date",
                    source = WorkBlockSource.SCHEDULE,
                    label = window.profileName?.takeIf(String::isNotBlank) ?: DEFAULT_LABEL,
                    startEpochMs = epochAt(date, window.startMinute, zone),
                    endEpochMs = epochAt(date, window.endMinute, zone),
                    allowedPackages = settings.allowListFor(window.profileName),
                )
            }
    }

    /**
     * The next schedule start or end strictly after [nowEpochMs], searched over the coming week,
     * or null without a valid window. The service wakes at this instant so a boundary does not
     * wait for the idle poll.
     */
    fun nextBoundaryAfter(
        settings: WorkBlockSettings,
        nowEpochMs: Long,
        zone: TimeZone,
    ): Long? {
        val today = Instant.fromEpochMilliseconds(nowEpochMs).toLocalDateTime(zone).date
        return (0..DAYS_TO_SEARCH)
            .asSequence()
            .map { today.plus(it, DateTimeUnit.DAY) }
            .flatMap { date ->
                settings.schedule
                    .asSequence()
                    .filter { it.isValid && date.dayOfWeek.isoDayNumber in it.days }
                    .flatMap { sequenceOf(epochAt(date, it.startMinute, zone), epochAt(date, it.endMinute, zone)) }
            }.filter { it > nowEpochMs }
            .minOrNull()
    }

    private fun epochAt(
        date: LocalDate,
        minuteOfDay: Int,
        zone: TimeZone,
    ): Long {
        val start =
            if (minuteOfDay >= MINUTES_PER_DAY) {
                date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
            } else {
                date
                    .atTime(LocalTime(minuteOfDay / MINUTES_PER_HOUR, minuteOfDay % MINUTES_PER_HOUR))
                    .toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
            }
        return start.toEpochMilliseconds()
    }

    /** Label used when a schedule window has no profile name. */
    const val DEFAULT_LABEL = "Work block"
    private const val MINUTES_PER_HOUR = 60
    private const val MINUTES_PER_DAY = 1440
    private const val DAYS_TO_SEARCH = 7

    /** Monday through Friday as ISO days, the default for a new schedule window. */
    val WEEKDAYS: Set<Int> = (DayOfWeek.MONDAY.isoDayNumber..DayOfWeek.FRIDAY.isoDayNumber).toSet()
}

/**
 * One instance of an event on the owner's chosen calendar, read from CalendarContract
 * instances. Only the fields the work-block rule needs are kept. [details] holds the event's
 * notes, which the work-block judge reads.
 */
data class CalendarEventInstance(
    val eventId: Long,
    val title: String,
    val beginEpochMs: Long,
    val endEpochMs: Long,
    val allDay: Boolean,
    val details: String = "",
)

/**
 * Turns calendar instances into claims. Every non-all-day event that covers now is a block; its
 * title picks a saved profile by name, otherwise the default profile applies.
 */
object CalendarWorkSource {
    /** Returns one claim per qualifying event instance covering [nowEpochMs]. */
    fun claimsAt(
        settings: WorkBlockSettings,
        events: List<CalendarEventInstance>,
        nowEpochMs: Long,
    ): List<WorkBlockClaim> =
        events
            .filter { !it.allDay && it.beginEpochMs <= nowEpochMs && nowEpochMs < it.endEpochMs }
            .map { event ->
                WorkBlockClaim(
                    key = "calendar:${event.eventId}:${event.beginEpochMs}",
                    source = WorkBlockSource.CALENDAR,
                    label = event.title.trim().ifEmpty { ScheduleWorkSource.DEFAULT_LABEL },
                    startEpochMs = event.beginEpochMs,
                    endEpochMs = event.endEpochMs,
                    allowedPackages = settings.allowListFor(event.title),
                    details = event.details.trim().take(WorkBlockClaim.DETAILS_LIMIT),
                )
            }
}

/**
 * Turns Docket's active work into an open-ended claim. A running, unfinished task holds a block
 * until Docket stops reporting it; a paused, idle, or completed task contributes nothing.
 */
object DocketWorkSource {
    /** Returns the claim for [work], or an empty list when no task is running. */
    fun claimsFor(
        settings: WorkBlockSettings,
        work: DocketActiveWork?,
        nowEpochMs: Long,
    ): List<WorkBlockClaim> {
        val task = work?.task ?: return emptyList()
        if (work.tracking != DocketTrackingState.RUNNING || task.isTerminal) return emptyList()
        return listOf(
            WorkBlockClaim(
                key = "docket:${task.id}:${work.recordId.orEmpty()}",
                source = WorkBlockSource.DOCKET,
                label = task.title,
                startEpochMs = nowEpochMs,
                endEpochMs = null,
                allowedPackages = settings.allowListFor(null),
            ),
        )
    }
}
