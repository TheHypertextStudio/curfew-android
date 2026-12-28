package studio.hypertext.curfew.ui.checkpoints

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.R
import studio.hypertext.curfew.enforcement.WorkBlockExitRecord
import studio.hypertext.curfew.protocols.UnlockRecordV1
import studio.hypertext.curfew.protocols.UnlockSubject
import studio.hypertext.curfew.unlock.EarlyUnlocks

class HistoryEarlyEndsTest {
    private val zone = TimeZoneContext.System.get("America/Los_Angeles")

    private fun record(
        day: LocalDate,
        hour: Int,
        reason: String = "A call came in",
        label: String = "Deep work",
    ): UnlockRecordV1 {
        val ended = day.atTime(hour, 5).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE).toEpochMilliseconds()
        return EarlyUnlocks.fromWorkBlockExit(
            WorkBlockExitRecord(
                sessionId = "s-$day-$hour",
                label = label,
                reason = reason,
                requestedEpochMs = ended - 600_000,
                endedEpochMs = ended,
            ),
        )
    }

    private fun filter(
        records: List<UnlockRecordV1>,
        month: YearMonth = YearMonth(2026, 12),
        checkpointId: String? = null,
        date: LocalDate? = null,
        query: String = "",
    ) = HistoryEarlyEnds.filter(records, month, checkpointId, date, query, zone)

    @Test
    fun `the month view shows that month's early ends, newest first`() {
        val older = record(LocalDate(2026, 12, 3), hour = 9)
        val newer = record(LocalDate(2026, 12, 18), hour = 15)
        val lastMonth = record(LocalDate(2026, 11, 30), hour = 10)
        assertEquals(listOf(newer, older), filter(listOf(older, lastMonth, newer)))
    }

    @Test
    fun `a selected day shows only that day`() {
        val day = LocalDate(2026, 12, 18)
        val match = record(day, hour = 15)
        assertEquals(listOf(match), filter(listOf(match, record(day.minus(1, DateTimeUnit.DAY), 15)), date = day))
    }

    @Test
    fun `a late evening end belongs to its local day`() {
        val day = LocalDate(2026, 12, 31)
        val lateEvening = record(day, hour = 23)
        assertEquals(listOf(lateEvening), filter(listOf(lateEvening), date = day))
    }

    @Test
    fun `filtering to one checkpoint hides early ends`() {
        assertTrue(filter(listOf(record(LocalDate(2026, 12, 18), 15)), checkpointId = "evening").isEmpty())
    }

    @Test
    fun `search matches the reason or the block name across months`() {
        val call = record(LocalDate(2026, 10, 2), hour = 11, reason = "Dentist CALLED")
        val other = record(LocalDate(2026, 12, 2), hour = 11, reason = "Done early", label = "Writing")
        assertEquals(listOf(call), filter(listOf(call, other), query = "dentist"))
        assertEquals(listOf(other), filter(listOf(call, other), query = "writing"))
    }

    @Test
    fun `an early end reads as the block, its end time, and the typed reason`() {
        val strings =
            mapOf(
                R.string.history_work_block_title to "Work block",
                R.string.history_alarm_title to "Alarm",
                R.string.history_bedtime_title to "Bedtime",
                R.string.history_ended_early to "Ended early",
            )
        val day = LocalDate(2026, 12, 18)
        val clock: (LocalTime) -> String = { it.toString() }
        val named = HistoryEarlyEnds.toEntry(record(day, 15), zone, clock) { strings.getValue(it) }
        assertEquals("Deep work", named.title)
        assertEquals(day, named.date)
        assertEquals("15:05", named.timeLabel)
        assertEquals("Ended early", named.badge)
        assertEquals(HistoryBadgeTone.MUTED, named.tone)
        assertEquals(listOf(HistoryAnswerPreview(prompt = null, value = "A call came in")), named.answers)

        val unnamed =
            HistoryEarlyEnds.toEntry(record(day, 15, label = ""), zone, clock) { strings.getValue(it) }
        assertEquals("Work block", unnamed.title)

        val titles =
            listOf(UnlockSubject.Alarm, UnlockSubject.Lock).map { kind ->
                HistoryEarlyEnds
                    .toEntry(record(day, 15, label = "").copy(kind = kind), zone, clock) { strings.getValue(it) }
                    .title
            }
        assertEquals(listOf("Alarm", "Bedtime"), titles)
    }
}
