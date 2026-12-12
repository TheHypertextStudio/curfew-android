package studio.hypertext.curfew.checkpoint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * Pins that editor drafts survive encoding and that malformed input decodes to null.
 */
class DraftCodecTest {
    @Test
    fun draftRoundTripsWithAllScheduleAndQuestionKinds() {
        val draft =
            CheckpointDraft(
                id = "chk-1",
                name = "Afternoon\ncheck",
                kind = ScheduleKind.INTERVAL,
                fixedTime = LocalTime.of(15, 30),
                windowStart = LocalTime.of(14, 0),
                windowEnd = LocalTime.of(16, 45),
                intervalFrom = LocalTime.of(9, 15),
                intervalUntil = LocalTime.of(18, 0),
                everyMinutes = 90,
                weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY, DayOfWeek.SUNDAY),
                cue = CheckpointCue.VIBRATE,
                enabled = false,
                questions =
                    listOf(
                        QuestionDraft("How are you?", QuestionKind.RATING, 10, "Low", "High", "", "q1"),
                        QuestionDraft("Moved?", QuestionKind.YES_NO, 5, "", "", "", "q2"),
                        QuestionDraft(
                            "Pick one",
                            QuestionKind.CHOICE,
                            5,
                            "",
                            "",
                            "Line one\nLine two\nLine three",
                            "q3",
                        ),
                    ),
            )
        assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
    }

    @Test
    fun malformedInputReturnsNull() {
        assertNull(DraftCodec.decode(emptyList()))
        assertNull(DraftCodec.decode(listOf("bad-version")))
        assertNull(DraftCodec.decode(listOf("1", "id", "name")))
    }
}
