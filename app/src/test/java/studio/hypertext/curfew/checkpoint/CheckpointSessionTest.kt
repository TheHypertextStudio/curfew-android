package studio.hypertext.curfew.checkpoint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Pins prompt-session progression, answer validation, the skip delay, and the expiry timeout.
 */
class CheckpointSessionTest {
    private val rating = CheckpointQuestion.Rating("day", "How is your day going?", scaleMax = 5)
    private val energy = CheckpointQuestion.Text("energy", "What is taking most of your energy?")
    private val session = CheckpointSession(listOf(rating, energy))

    @Test
    fun startsOnTheFirstQuestionWithNothingToAdvanceOn() {
        assertEquals(rating, session.current)
        assertEquals(0, session.index)
        assertFalse(session.canAdvance)
        assertFalse(session.isComplete)
    }

    @Test
    fun answeringEnablesAdvance() {
        val answered = session.answer(Answer.Rating(4))
        assertTrue(answered.canAdvance)
        assertEquals(0, answered.index)
    }

    @Test
    fun advancingMovesToTheNextQuestionAndKeepsTheAnswer() {
        val next = session.answer(Answer.Rating(4)).advance()
        assertEquals(energy, next.current)
        assertEquals(Answer.Rating(4), next.answers["day"])
        assertFalse(next.canAdvance)
    }

    @Test
    fun advancingWithoutAnAnswerIsRefused() {
        assertThrows(IllegalStateException::class.java) { session.advance() }
    }

    @Test
    fun answerForIgnoresTapsOnOutgoingQuestions() {
        val next = session.answerFor("day", Answer.Rating(4)).advanceIfReady()
        val afterStaleTap = next.answerFor("day", Answer.Rating(2))
        assertEquals(next, afterStaleTap)
        assertEquals(Answer.Rating(4), afterStaleTap.answers["day"])
    }

    @Test
    fun advanceIfReadyIgnoresDoubleTapsAndUnansweredQuestions() {
        assertEquals(session, session.advanceIfReady())
        val done =
            session
                .answerFor("day", Answer.Rating(4))
                .advanceIfReady()
                .answerFor("energy", Answer.Text("Meetings"))
                .advanceIfReady()
        assertTrue(done.isComplete)
        assertEquals(done, done.advanceIfReady())
    }

    @Test
    fun completingTheLastQuestionFinishesTheSession() {
        val done =
            session
                .answer(Answer.Rating(4))
                .advance()
                .answer(Answer.Text("Meetings"))
                .advance()
        assertTrue(done.isComplete)
        assertNull(done.currentOrNull)
        assertEquals(2, done.answers.size)
    }

    @Test
    fun ratingOutsideTheScaleIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { session.answer(Answer.Rating(6)) }
        assertThrows(IllegalArgumentException::class.java) { session.answer(Answer.Rating(0)) }
    }

    @Test
    fun answerOfTheWrongKindIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { session.answer(Answer.Text("hi")) }
    }

    @Test
    fun blankTextDoesNotCountAsAnAnswer() {
        val onText = session.answer(Answer.Rating(3)).advance()
        assertFalse(onText.answer(Answer.Text("   ")).canAdvance)
        assertTrue(onText.answer(Answer.Text(" ok ")).canAdvance)
    }

    @Test
    fun textAnswersAreTrimmed() {
        val done =
            session
                .answer(Answer.Rating(3))
                .advance()
                .answer(Answer.Text("  Meetings  "))
                .advance()
        assertEquals(Answer.Text("Meetings"), done.answers["energy"])
    }

    @Test
    fun changingAnAnswerReplacesIt() {
        val changed = session.answer(Answer.Rating(2)).answer(Answer.Rating(5))
        assertEquals(Answer.Rating(5), changed.answers["day"])
    }

    @Test
    fun yesNoAndChoiceAreValidated() {
        val yesNo = CheckpointQuestion.YesNo("walk", "Did you get outside?")
        val choice = CheckpointQuestion.Choice("mood", "Mood?", listOf("Calm", "Tense", "Tired"))
        val both = CheckpointSession(listOf(yesNo, choice))
        val second = both.answer(Answer.YesNo(true)).advance()
        assertEquals(Answer.Choice(2), second.answer(Answer.Choice(2)).answers["mood"])
        assertThrows(IllegalArgumentException::class.java) { second.answer(Answer.Choice(3)) }
    }

    @Test
    fun skipIsHiddenUntilThirtySecondsHavePassed() {
        assertFalse(session.skipAvailable(29.seconds))
        assertTrue(session.skipAvailable(30.seconds))
    }

    @Test
    fun secondsUntilSkipCountsDownAndStopsAtZero() {
        assertEquals(30, session.secondsUntilSkip(Duration.ZERO))
        assertEquals(1, session.secondsUntilSkip(29_001.milliseconds))
        assertEquals(0, session.secondsUntilSkip(5.minutes))
    }

    @Test
    fun aPromptExpiresThirtyMinutesAfterItFires() {
        assertFalse(CheckpointExpiry.isExpired(29.minutes))
        assertTrue(CheckpointExpiry.isExpired(30.minutes))
    }
}
