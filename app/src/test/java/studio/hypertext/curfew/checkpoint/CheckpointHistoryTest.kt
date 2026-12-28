package studio.hypertext.curfew.checkpoint

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Instant

/**
 * Pins trend math (averages, gaps, windows) and the CSV export from stored snapshots.
 */
class CheckpointHistoryTest {
    private val zone = TimeZoneContext.System.get("America/Los_Angeles")
    private val today = LocalDate.parse("2026-11-30")

    private fun fired(
        date: String,
        hour: Int = 15,
    ): Instant = LocalDate.parse(date).atTime(LocalTime(hour, 0)).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)

    private fun answered(
        date: String,
        rating: Int,
        checkpointId: String = "c",
    ) = CheckpointResponse(
        id = "r-$date-$checkpointId",
        checkpointId = checkpointId,
        checkpointName = "Afternoon checkpoint",
        firedAt = fired(date),
        status = ResponseStatus.ANSWERED,
        answers = mapOf("day" to Answer.Rating(rating)),
    )

    private fun skipped(
        date: String,
        checkpointId: String = "c",
    ) = CheckpointResponse(
        id = "s-$date-$checkpointId",
        checkpointId = checkpointId,
        checkpointName = "Afternoon checkpoint",
        firedAt = fired(date),
        status = ResponseStatus.SKIPPED,
        answers = emptyMap(),
    )

    @Test
    fun producesOneEntryPerDayEndingToday() {
        val trend = CheckpointHistory.trend(emptyList(), "day", days = 7, today = today, zone = zone)
        assertEquals(7, trend.days.size)
        assertEquals(LocalDate.parse("2026-11-24"), trend.days.first().date)
        assertEquals(today, trend.days.last().date)
    }

    @Test
    fun averagesMultipleRatingsOnTheSameDay() {
        val trend =
            CheckpointHistory.trend(
                listOf(answered("2026-11-30", 2), answered("2026-11-30", 4).copy(id = "second")),
                "day",
                7,
                today,
                zone,
            )
        assertEquals(3.0, trend.days.last().average!!, 0.0001)
    }

    @Test
    fun daysWithoutAnswersHaveNoAverage() {
        val trend = CheckpointHistory.trend(listOf(answered("2026-11-30", 4)), "day", 7, today, zone)
        assertNull(trend.days.first().average)
    }

    @Test
    fun skippedDaysAreMarkedAsGapsRatherThanZero() {
        val trend = CheckpointHistory.trend(listOf(skipped("2026-11-29")), "day", 7, today, zone)
        val day = trend.days.first { it.date == LocalDate.parse("2026-11-29") }
        assertNull(day.average)
        assertEquals(1, day.skippedOrMissed)
    }

    @Test
    fun skipsFromOtherCheckpointsDoNotPolluteThisTrend() {
        val trend =
            CheckpointHistory.trend(
                responses =
                    listOf(
                        answered("2026-11-30", 4, checkpointId = "c1"),
                        skipped("2026-11-29", checkpointId = "c2"),
                    ),
                questionId = "day",
                days = 7,
                today = today,
                zone = zone,
                checkpointId = "c1",
            )
        val yesterday = trend.days.first { it.date == LocalDate.parse("2026-11-29") }
        assertEquals(0, yesterday.skippedOrMissed)
    }

    @Test
    fun overallAverageIgnoresGaps() {
        val trend =
            CheckpointHistory.trend(
                listOf(answered("2026-11-30", 5), answered("2026-11-28", 3), skipped("2026-11-29")),
                "day",
                7,
                today,
                zone,
            )
        assertEquals(4.0, trend.overallAverage!!, 0.0001)
    }

    @Test
    fun highestDayIsReported() {
        val trend =
            CheckpointHistory.trend(
                listOf(answered("2026-11-30", 2), answered("2026-11-28", 5)),
                "day",
                7,
                today,
                zone,
            )
        assertEquals(LocalDate.parse("2026-11-28"), trend.highestDay)
    }

    @Test
    fun responsesOutsideTheWindowAreIgnored() {
        val trend = CheckpointHistory.trend(listOf(answered("2026-11-01", 5)), "day", 7, today, zone)
        assertNull(trend.overallAverage)
    }

    @Test
    fun csvExportUsesEachRecordsOwnPromptSnapshotAndEscapesText() {
        val first =
            HistoryRecord(
                response =
                    CheckpointResponse(
                        id = "r1",
                        checkpointId = "c1",
                        checkpointName = "Afternoon, 1",
                        firedAt = Instant.parse("2026-11-30T23:00:00Z"),
                        status = ResponseStatus.ANSWERED,
                        answers = mapOf("q1" to Answer.Rating(4), "energy" to Answer.Text("Meetings, \"lots\"")),
                    ),
                prompts = mapOf("q1" to "How is your day going?", "energy" to "Energy?"),
            )
        val second =
            HistoryRecord(
                response =
                    CheckpointResponse(
                        id = "r2",
                        checkpointId = "c2",
                        checkpointName = "Evening",
                        firedAt = Instant.parse("2026-11-30T23:30:00Z"),
                        status = ResponseStatus.ANSWERED,
                        answers = mapOf("q1" to Answer.Rating(8)),
                    ),
                prompts = mapOf("q1" to "Focus today?"),
            )
        val csv = CheckpointHistory.csv(listOf(first, second))
        val lines = csv.trim().lines()
        assertEquals("fired_at,checkpoint,status,question,answer", lines.first())
        assertEquals(4, lines.size)
        assertEquals("2026-11-30T23:00:00Z,\"Afternoon, 1\",answered,How is your day going?,4", lines[1])
        assertEquals("2026-11-30T23:00:00Z,\"Afternoon, 1\",answered,Energy?,\"Meetings, \"\"lots\"\"\"", lines[2])
        assertEquals("2026-11-30T23:30:00Z,Evening,answered,Focus today?,8", lines[3])
    }

    @Test
    fun csvExportKeepsSkippedPromptsWithCheckpointName() {
        val csv =
            CheckpointHistory.csv(
                listOf(
                    HistoryRecord(
                        CheckpointResponse(
                            id = "s",
                            checkpointId = "c",
                            checkpointName = "Morning",
                            firedAt = Instant.parse("2026-11-30T23:00:00Z"),
                            status = ResponseStatus.SKIPPED,
                            answers = emptyMap(),
                        ),
                        prompts = emptyMap(),
                    ),
                ),
            )
        assertEquals("2026-11-30T23:00:00Z,Morning,skipped,,", csv.trim().lines()[1])
    }
}
