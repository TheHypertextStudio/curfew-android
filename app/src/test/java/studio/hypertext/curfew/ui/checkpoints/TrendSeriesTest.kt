package studio.hypertext.curfew.ui.checkpoints

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import studio.hypertext.curfew.checkpoint.TrendDay

class TrendSeriesTest {
    private val start = LocalDate(2026, 1, 5)

    private fun days(vararg marks: Char) =
        marks.mapIndexed { index, mark ->
            TrendDay(
                date = start.plus(index.toLong(), DateTimeUnit.DAY),
                average = mark.digitToIntOrNull()?.toDouble(),
                skippedOrMissed = if (mark == 'x') 1 else 0,
            )
        }

    @Test
    fun aDayWithNoCheckpointKeepsTheLineGoing() {
        assertEquals(listOf(listOf(0, 1, 4)), trendRuns(days('3', '4', '-', '-', '5')))
    }

    @Test
    fun aMissedDayBreaksTheLine() {
        assertEquals(listOf(listOf(0), listOf(2, 3)), trendRuns(days('3', 'x', '4', '5')))
    }

    @Test
    fun aTouchPicksTheClosestAnsweredDay() {
        assertEquals(3, nearestAnsweredDay(days('3', 'x', '-', '4'), 1.8f))
    }

    @Test
    fun aWeekWithNoAnswersHasNoClosestDay() {
        assertNull(nearestAnsweredDay(days('x', '-'), 0f))
    }
}
