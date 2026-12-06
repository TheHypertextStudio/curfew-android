package studio.hypertext.curfew.checkpoint

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Pins the validation limits on definitions, questions, and schedules.
 */
class CheckpointDefinitionTest {
    private val rating = CheckpointQuestion.Rating("day", "How is your day going?", scaleMax = 5)
    private val fixed = CheckpointSchedule.Fixed(LocalTime.of(15, 0))

    private fun definition(
        questions: List<CheckpointQuestion> = listOf(rating),
        schedule: CheckpointSchedule = fixed,
        weekdays: Set<DayOfWeek> = DayOfWeek.values().toSet(),
        name: String = "Afternoon checkpoint",
    ) = CheckpointDefinition("id", name, questions, schedule, weekdays)

    @Test
    fun rejectsNoQuestions() {
        assertThrows(IllegalArgumentException::class.java) { definition(questions = emptyList()) }
    }

    @Test
    fun rejectsMoreThanThreeQuestions() {
        val many = (1..4).map { CheckpointQuestion.Text("q$it", "Prompt $it") }
        assertThrows(IllegalArgumentException::class.java) { definition(questions = many) }
    }

    @Test
    fun rejectsDuplicateQuestionIds() {
        val twins = listOf(CheckpointQuestion.Text("same", "A"), CheckpointQuestion.Text("same", "B"))
        assertThrows(IllegalArgumentException::class.java) { definition(questions = twins) }
    }

    @Test
    fun rejectsNoWeekdays() {
        assertThrows(IllegalArgumentException::class.java) { definition(weekdays = emptySet()) }
    }

    @Test
    fun rejectsBlankName() {
        assertThrows(IllegalArgumentException::class.java) { definition(name = "  ") }
    }

    @Test
    fun rejectsAnEmptyReversedOrSubMinuteWindow() {
        assertThrows(IllegalArgumentException::class.java) {
            CheckpointSchedule.Window(LocalTime.of(16, 0), LocalTime.of(14, 0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CheckpointSchedule.Window(LocalTime.of(14, 0), LocalTime.of(14, 0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CheckpointSchedule.Window(LocalTime.of(14, 0, 0), LocalTime.of(14, 0, 30))
        }
    }

    @Test
    fun rejectsAnIntervalOutsideThirtyMinutesToTwelveHours() {
        assertThrows(IllegalArgumentException::class.java) {
            CheckpointSchedule.Interval(LocalTime.of(9, 0), LocalTime.of(18, 0), Duration.ofMinutes(29))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CheckpointSchedule.Interval(LocalTime.of(0, 0), LocalTime.of(23, 59), Duration.ofHours(13))
        }
        assertEquals(
            Duration.ofHours(12),
            CheckpointSchedule.Interval(LocalTime.of(8, 0), LocalTime.of(20, 0), Duration.ofHours(12)).every,
        )
    }

    @Test
    fun ratingScaleStaysBetweenThreeAndTen() {
        assertThrows(IllegalArgumentException::class.java) { CheckpointQuestion.Rating("r", "p", scaleMax = 2) }
        assertThrows(IllegalArgumentException::class.java) { CheckpointQuestion.Rating("r", "p", scaleMax = 11) }
        assertEquals(10, CheckpointQuestion.Rating("r", "p", scaleMax = 10).scaleMax)
    }

    @Test
    fun choiceNeedsBetweenTwoAndSixDistinctOptions() {
        assertThrows(IllegalArgumentException::class.java) { CheckpointQuestion.Choice("c", "p", listOf("a")) }
        assertThrows(IllegalArgumentException::class.java) {
            CheckpointQuestion.Choice("c", "p", listOf("a", "b", "c", "d", "e", "f", "g"))
        }
        assertThrows(IllegalArgumentException::class.java) { CheckpointQuestion.Choice("c", "p", listOf("a", "a")) }
    }

    @Test
    fun rejectsBlankQuestionPrompts() {
        assertThrows(IllegalArgumentException::class.java) { CheckpointQuestion.Text("t", " ") }
    }

    @Test
    fun defaultCheckpointAsksHowTheDayIsGoingAndUsesDistinctStarterIds() {
        val first = CheckpointDefinition.default(id = "first")
        val second = CheckpointDefinition.default(id = "second")
        assertEquals("How is your day going?", first.questions.single().prompt)
        assertEquals(CheckpointCue.CHIME, first.cue)
        assertNotEquals(first.questions.single().id, second.questions.single().id)
    }
}
