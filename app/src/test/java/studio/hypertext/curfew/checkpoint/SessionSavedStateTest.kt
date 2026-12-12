package studio.hypertext.curfew.checkpoint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pins that a session survives save and restore and that corrupt state restores as null.
 */
class SessionSavedStateTest {
    private val questions =
        listOf(
            CheckpointQuestion.Rating("day", "Day?", 5),
            CheckpointQuestion.YesNo("walk", "Walk?"),
            CheckpointQuestion.Choice("mood", "Mood?", listOf("Calm", "Tense")),
            CheckpointQuestion.Text("energy", "Energy?"),
        )

    @Test
    fun aSessionSurvivesEncodeAndDecode() {
        val session =
            CheckpointSession(questions)
                .answer(Answer.Rating(4))
                .advance()
                .answer(Answer.YesNo(false))
                .advance()
                .answer(Answer.Choice(1))
                .advance()
                .answer(Answer.Text("Meetings | all day, \"really\"\nand more"))
        assertEquals(session, CheckpointSession.fromSavedState(questions, session.toSavedState()))
    }

    @Test
    fun anEmptySessionRoundTrips() {
        val session = CheckpointSession(questions)
        assertEquals(session, CheckpointSession.fromSavedState(questions, session.toSavedState()))
    }

    @Test
    fun corruptStateRestoresAsNothingInsteadOfCrashing() {
        assertNull(CheckpointSession.fromSavedState(questions, listOf("not-a-number")))
        assertNull(CheckpointSession.fromSavedState(questions, listOf("0", "day\u001Frating\u001Fnope")))
        assertNull(CheckpointSession.fromSavedState(questions, listOf("9")))
    }

    @Test
    fun answersToQuestionsThatNoLongerExistAreDropped() {
        val encoded = CheckpointSession(questions).answer(Answer.Rating(2)).toSavedState()
        val restored = CheckpointSession.fromSavedState(listOf(CheckpointQuestion.Text("other", "Other?")), encoded)
        assertEquals(emptyMap<String, Answer>(), restored?.answers)
    }
}
