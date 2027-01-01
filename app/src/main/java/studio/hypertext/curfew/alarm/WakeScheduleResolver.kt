package studio.hypertext.curfew.alarm

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalDateTimeOffsetInfo
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.time.Instant

/**
 * Resolves a local date and wall-clock time in [TimeZone] to an [Instant]. Spring-forward gaps
 * land on the transition instant (first valid moment after the gap), and fall-back overlaps pick
 * the earlier occurrence.
 */
class WakeScheduleResolver {
    fun resolve(
        date: LocalDate,
        time: LocalTime,
        zoneId: TimeZone,
    ): Instant {
        val local = LocalDateTime(date, time)
        return when (val info = zoneId.offsetInfoFor(local)) {
            is LocalDateTimeOffsetInfo.Regular -> local.toInstant(info.offset)
            is LocalDateTimeOffsetInfo.Overlap -> local.toInstant(info.offsetBefore)
            is LocalDateTimeOffsetInfo.Gap -> info.transitionInstant
        }
    }
}
