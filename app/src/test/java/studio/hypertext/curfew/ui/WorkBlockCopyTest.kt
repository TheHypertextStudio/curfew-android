package studio.hypertext.curfew.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The block screen's words and arc, which the owner reads at a glance. */
class WorkBlockCopyTest {
    private val minute = 60_000L

    @Test
    fun timeLeftReadsMinutesThenEndTime() {
        assertEquals("47 minutes left · until 1:02 PM", WorkBlockCopy.timeLeftText(47 * minute, "1:02 PM"))
    }

    @Test
    fun durationRoundsUpSoTheLastMinuteStillShows() {
        assertEquals("Less than a minute left", WorkBlockCopy.durationLeft(30_000))
        assertEquals("1 minute left", WorkBlockCopy.durationLeft(minute))
        assertEquals("2 minutes left", WorkBlockCopy.durationLeft(minute + 1))
        assertEquals("1 hour left", WorkBlockCopy.durationLeft(60 * minute))
        assertEquals("1 hour 5 minutes left", WorkBlockCopy.durationLeft(65 * minute))
        assertEquals("2 hours 1 minute left", WorkBlockCopy.durationLeft(121 * minute))
    }

    @Test
    fun arcFractionIsClampedAndSafeForEmptyBlocks() {
        assertEquals(1f, WorkBlockCopy.fractionLeft(0, 100, -5))
        assertEquals(.25f, WorkBlockCopy.fractionLeft(0, 100, 75))
        assertEquals(0f, WorkBlockCopy.fractionLeft(0, 100, 150))
        assertEquals(0f, WorkBlockCopy.fractionLeft(100, 100, 100))
    }

    @Test
    fun blockedLineNamesTheAppAndWhenItReturns() {
        assertEquals("YouTube can wait until 1:02.", WorkBlockCopy.blockedLine("YouTube", "1:02", "Draft"))
        assertEquals(
            "YouTube can wait until you finish this task.",
            WorkBlockCopy.blockedLine("YouTube", null, "Draft"),
        )
        assertEquals("That app can wait until this block ends.", WorkBlockCopy.blockedLine(null, null, null))
    }
}
