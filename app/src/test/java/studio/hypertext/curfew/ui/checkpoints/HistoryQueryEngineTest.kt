package studio.hypertext.curfew.ui.checkpoints

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import kotlin.time.Instant

/**
 * JVM tests for [HistoryQueryEngine]: month filtering, search, checkpoint filtering, summaries and trends over in-memory [HistoryRecord]s.
 * All records are built in UTC so day boundaries are deterministic; no Android framework or clock is involved.
 */
class HistoryQueryEngineTest {
    private val zone = TimeZone.UTC

    private fun record(
        id: String,
        checkpointId: String,
        checkpointName: String,
        firedAt: String,
        status: ResponseStatus,
        answers: Map<String, Answer> = emptyMap(),
        prompts: Map<String, String> = emptyMap(),
        optionLabels: Map<String, List<String>> = emptyMap(),
    ): HistoryRecord =
        HistoryRecord(
            response =
                CheckpointResponse(
                    id = id,
                    checkpointId = checkpointId,
                    firedAt = Instant.parse(firedAt),
                    status = status,
                    answers = answers,
                    checkpointName = checkpointName,
                ),
            prompts = prompts,
            optionLabels = optionLabels,
        )

    @Test
    fun monthDayActivityClassifiesAnsweredMixedAndAttentionDays() {
        val records =
            listOf(
                record("r1", "c1", "Morning", "2026-12-01T09:00:00Z", ResponseStatus.ANSWERED),
                record("r2", "c1", "Morning", "2026-12-02T09:00:00Z", ResponseStatus.ANSWERED),
                record("r3", "c1", "Evening", "2026-12-02T18:00:00Z", ResponseStatus.SKIPPED),
                record("r4", "c1", "Evening", "2026-12-03T18:00:00Z", ResponseStatus.MISSED),
                record("r5", "c1", "Other month", "2025-11-10T09:00:00Z", ResponseStatus.ANSWERED),
            )

        val map = HistoryQueryEngine.monthDayActivity(records, YearMonth(2026, 12), null, zone)
        assertEquals(DayActivity.ANSWERED, map[LocalDate(2026, 12, 1)])
        assertEquals(DayActivity.MIXED, map[LocalDate(2026, 12, 2)])
        assertEquals(DayActivity.ATTENTION, map[LocalDate(2026, 12, 3)])
        assertFalse(map.containsKey(LocalDate(2025, 11, 10)))
    }

    @Test
    fun searchAndFiltersMatchCheckpointPromptTextAndChoiceLabels() {
        val records =
            listOf(
                record(
                    id = "r1",
                    checkpointId = "c1",
                    checkpointName = "Afternoon review",
                    firedAt = "2024-03-14T15:00:00Z",
                    status = ResponseStatus.ANSWERED,
                    answers =
                        mapOf(
                            "q1" to Answer.Choice(0),
                            "q2" to Answer.Text("Finished quarterly roadmap"),
                        ),
                    prompts = mapOf("q1" to "Main focus", "q2" to "Note"),
                    optionLabels = mapOf("q1" to listOf("Deep architecture work", "Meetings")),
                ),
                record(
                    id = "r2",
                    checkpointId = "c2",
                    checkpointName = "Evening check",
                    firedAt = "2026-12-01T20:00:00Z",
                    status = ResponseStatus.SKIPPED,
                ),
            )

        assertTrue(HistoryQueryEngine.matchesQuery(records[0], "roadmap"))
        assertTrue(HistoryQueryEngine.matchesQuery(records[0], "architecture"))
        assertTrue(HistoryQueryEngine.matchesQuery(records[0], "afternoon"))
        assertFalse(HistoryQueryEngine.matchesQuery(records[0], "evening"))

        val filtered =
            HistoryQueryEngine.filterRecords(
                records = records,
                checkpointId = "c1",
                date = null,
                query = "architecture",
                zone = zone,
            )
        assertEquals(listOf("r1"), filtered.map { it.response.id })
    }
}
