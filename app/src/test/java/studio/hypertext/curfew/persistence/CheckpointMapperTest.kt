package studio.hypertext.curfew.persistence

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.ResponseStatus
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Pins the mapping between domain objects and Room entities: schedules, question order, weekday bits, and answer snapshots.
 */
class CheckpointMapperTest {
    private val questions =
        listOf(
            CheckpointQuestion.Rating("day", "How is your day going?", 7, "Rough", "Great"),
            CheckpointQuestion.YesNo("walk", "Did you get outside?"),
            CheckpointQuestion.Choice("mood", "Mood?", listOf("Calm", "Tense, a bit", "Tired")),
        )

    private fun definition(schedule: CheckpointSchedule) =
        CheckpointDefinition(
            id = "c1",
            name = "Afternoon checkpoint",
            questions = questions,
            schedule = schedule,
            weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.SUNDAY),
            cue = CheckpointCue.VIBRATE,
            enabled = false,
        )

    private fun roundTrip(definition: CheckpointDefinition): CheckpointDefinition {
        val (entity, rows) = CheckpointMapper.toEntities(definition, createdAt = 5L, updatedAt = 9L, syncVersion = 3L)
        assertNull(entity.deletedAt)
        assertEquals(9L, entity.updatedAt)
        assertEquals(3L, entity.syncVersion)
        return CheckpointMapper.toDefinition(entity, rows.shuffled())
    }

    @Test
    fun fixedScheduleSurvivesARoundTrip() {
        val original = definition(CheckpointSchedule.Fixed(LocalTime(15, 5)))
        assertEquals(original, roundTrip(original))
    }

    @Test
    fun windowScheduleSurvivesARoundTrip() {
        val original = definition(CheckpointSchedule.Window(LocalTime(14, 0), LocalTime(16, 30)))
        assertEquals(original, roundTrip(original))
    }

    @Test
    fun intervalScheduleSurvivesARoundTrip() {
        val original =
            definition(
                CheckpointSchedule.Interval(LocalTime(9, 0), LocalTime(18, 0), 90.minutes),
            )
        assertEquals(original, roundTrip(original))
    }

    @Test
    fun questionOrderComesFromThePositionColumn() {
        val ids = roundTrip(definition(CheckpointSchedule.Fixed(LocalTime(12, 0)))).questions.map { it.id }
        assertEquals(listOf("day", "walk", "mood"), ids)
    }

    @Test
    fun weekdayMaskUsesOneBitPerDay() {
        val (entity, _) =
            CheckpointMapper.toEntities(
                definition(CheckpointSchedule.Fixed(LocalTime(12, 0))),
                createdAt = 0L,
                updatedAt = 0L,
                syncVersion = 1L,
            )
        assertEquals(0b1000101, entity.weekdayMask)
    }

    @Test
    fun responseKeepsAnswersPromptNameAndScaleSnapshotsInOrder() {
        val response =
            CheckpointResponse(
                id = "r1",
                checkpointId = "c1",
                firedAt = Instant.parse("2026-11-30T23:00:00Z"),
                status = ResponseStatus.ANSWERED,
                answers = mapOf("day" to Answer.Rating(6), "walk" to Answer.YesNo(true), "mood" to Answer.Choice(1)),
                resolvedAt = Instant.parse("2026-11-30T23:01:00Z"),
                checkpointName = "Afternoon checkpoint",
            )
        val rows = CheckpointMapper.toAnswerEntities(response.id, questions, response.answers)
        val stored = CheckpointMapper.toResponseEntity(response, updatedAt = 100L, syncVersion = 2L)
        assertEquals(100L, stored.updatedAt)
        assertEquals(2L, stored.syncVersion)
        val restored = CheckpointMapper.toRecord(stored, rows.reversed())
        assertEquals(response, restored.response)
        assertEquals("How is your day going?", restored.prompts["day"])
        assertEquals(7, restored.scaleMax["day"])
        assertEquals(listOf("Calm", "Tense, a bit", "Tired"), restored.optionLabels["mood"])
    }

    @Test
    fun answersToUnansweredQuestionsAreNotStored() {
        val rows = CheckpointMapper.toAnswerEntities("r1", questions, mapOf("day" to Answer.Rating(3)))
        assertEquals(listOf("day"), rows.map { it.questionId })
    }

    @Test
    fun textAnswersRoundTrip() {
        val text = listOf(CheckpointQuestion.Text("energy", "Energy?"))
        val rows = CheckpointMapper.toAnswerEntities("r2", text, mapOf("energy" to Answer.Text("Meetings")))
        val response =
            CheckpointResponse(
                "r2",
                "c1",
                Instant.fromEpochSeconds(0),
                ResponseStatus.ANSWERED,
                mapOf("energy" to Answer.Text("Meetings")),
            )
        assertEquals(
            response,
            CheckpointMapper
                .toRecord(CheckpointMapper.toResponseEntity(response, updatedAt = 0L, syncVersion = 1L), rows)
                .response,
        )
    }
}
