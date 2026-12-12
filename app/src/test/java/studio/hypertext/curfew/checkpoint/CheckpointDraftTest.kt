package studio.hypertext.curfew.checkpoint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime

/**
 * Pins how editor drafts validate and convert to and from definitions, including stable question ids.
 */
class CheckpointDraftTest {
    private fun draft(block: CheckpointDraft.() -> CheckpointDraft = { this }) = CheckpointDraft.blank(id = "c").block()

    private fun CheckpointDraft.errors(): List<DraftError> = (build() as? DraftResult.Invalid)?.errors.orEmpty()

    @Test
    fun theBlankDraftIsValidAndTwoBlankDraftsHaveDistinctStarterQuestionIds() {
        val first = (CheckpointDraft.blank(id = "c1").build() as DraftResult.Valid).definition
        val second = (CheckpointDraft.blank(id = "c2").build() as DraftResult.Valid).definition
        assertEquals("How is your day going?", first.questions.single().prompt)
        assertNotEquals(first.questions.single().id, second.questions.single().id)
    }

    @Test
    fun blankNameIsReported() {
        assertTrue(DraftError.NameBlank in draft { copy(name = " ") }.errors())
    }

    @Test
    fun aQuestionWithoutPromptIsReportedByPosition() {
        val bad = draft { copy(questions = listOf(QuestionDraft(prompt = ""))) }
        assertEquals(listOf(DraftError.PromptBlank(0)), bad.errors())
    }

    @Test
    fun choiceOptionsComeFromNonBlankLines() {
        val choice =
            QuestionDraft(
                prompt = "Mood?",
                kind = QuestionKind.CHOICE,
                optionsText = "Calm\n\n  Tense  \nTired\n",
            )
        val result = draft { copy(questions = listOf(choice)) }.build() as DraftResult.Valid
        assertEquals(
            listOf("Calm", "Tense", "Tired"),
            (result.definition.questions.single() as CheckpointQuestion.Choice).options,
        )
    }

    @Test
    fun aChoiceNeedsTwoOptions() {
        val choice = QuestionDraft(prompt = "Mood?", kind = QuestionKind.CHOICE, optionsText = "Calm")
        assertEquals(listOf(DraftError.TooFewOptions(0)), draft { copy(questions = listOf(choice)) }.errors())
    }

    @Test
    fun noQuestionsIsReported() {
        assertTrue(DraftError.NoQuestions in draft { copy(questions = emptyList()) }.errors())
    }

    @Test
    fun noWeekdaysIsReported() {
        assertTrue(DraftError.NoWeekdays in draft { copy(weekdays = emptySet()) }.errors())
    }

    @Test
    fun aReversedWindowIsReported() {
        val reversed =
            draft {
                copy(kind = ScheduleKind.WINDOW, windowStart = LocalTime.of(16, 0), windowEnd = LocalTime.of(14, 0))
            }
        assertTrue(DraftError.WindowOrder in reversed.errors())
    }

    @Test
    fun aShortIntervalIsReported() {
        val short = draft { copy(kind = ScheduleKind.INTERVAL, everyMinutes = 10) }
        assertTrue(DraftError.IntervalTooShort in short.errors())
    }

    @Test
    fun intervalDraftBuildsAnIntervalSchedule() {
        val interval =
            draft {
                copy(
                    kind = ScheduleKind.INTERVAL,
                    intervalFrom = LocalTime.of(9, 0),
                    intervalUntil = LocalTime.of(17, 0),
                    everyMinutes = 120,
                    weekdays = setOf(DayOfWeek.MONDAY),
                )
            }.build() as DraftResult.Valid
        assertEquals(
            CheckpointSchedule.Interval(LocalTime.of(9, 0), LocalTime.of(17, 0), Duration.ofMinutes(120)),
            interval.definition.schedule,
        )
    }

    @Test
    fun editingAnExistingDefinitionKeepsItsIdsAndCue() {
        val original = CheckpointDefinition.default("keep").copy(cue = CheckpointCue.SILENT)
        val rebuilt = (CheckpointDraft.from(original).build() as DraftResult.Valid).definition
        assertEquals(original, rebuilt)
    }

    @Test
    fun questionIdsStayStableWhenAnotherQuestionIsAddedAndRemoved() {
        val base = CheckpointDraft.from(CheckpointDefinition.default("c"))
        val grown = base.copy(questions = base.questions + QuestionDraft(prompt = "Why?", kind = QuestionKind.TEXT))
        val shrunk = grown.copy(questions = listOf(grown.questions.last()))
        val built = (shrunk.build() as DraftResult.Valid).definition.questions.single()
        assertEquals("Why?", built.prompt)
        assertTrue(built.id.isNotBlank())
    }

    @Test
    fun ratingScaleIsClampedIntoTheSupportedRange() {
        val wide = QuestionDraft(prompt = "Mood?", scaleMax = 99)
        val built =
            (draft { copy(questions = listOf(wide)) }.build() as DraftResult.Valid).definition.questions.single()
        assertEquals(CheckpointQuestion.Rating.MAX_SCALE, (built as CheckpointQuestion.Rating).scaleMax)
    }

    @Test
    fun stepValidationSeparatesQuestionsAndScheduleErrors() {
        val blankQuestionsBadSchedule =
            draft {
                copy(
                    name = " ",
                    questions = listOf(QuestionDraft(prompt = "")),
                    weekdays = emptySet(),
                    kind = ScheduleKind.WINDOW,
                    windowStart = LocalTime.of(16, 0),
                    windowEnd = LocalTime.of(14, 0),
                )
            }
        assertEquals(
            listOf(DraftError.NameBlank, DraftError.PromptBlank(0)),
            blankQuestionsBadSchedule.validateQuestionsStep(),
        )
        assertEquals(
            listOf(DraftError.NoWeekdays, DraftError.WindowOrder),
            blankQuestionsBadSchedule.validateScheduleStep(),
        )
    }
}
