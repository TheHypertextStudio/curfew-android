package studio.hypertext.curfew.ui.checkpoints

import studio.hypertext.curfew.checkpoint.TrendDay
import kotlin.math.abs

/**
 * Splits [days] into runs of answered day indexes that a trend line may join. A day with no
 * checkpoint keeps the run going. A skipped or missed day ends it.
 */
internal fun trendRuns(days: List<TrendDay>): List<List<Int>> {
    val runs = mutableListOf<MutableList<Int>>()
    var open = false
    days.forEachIndexed { index, day ->
        when {
            day.average != null -> {
                if (!open) runs += mutableListOf<Int>()
                runs.last() += index
                open = true
            }

            day.skippedOrMissed > 0 -> {
                open = false
            }
        }
    }
    return runs
}

/** Returns the index of the answered day closest to [index], or null when no day was answered. */
internal fun nearestAnsweredDay(
    days: List<TrendDay>,
    index: Float,
): Int? {
    val tried = mutableListOf<Int>()
    var distance = 0
    while (true) {
        val near = listOf(index.toInt() - distance, index.toInt() + 1 + distance)
        near.firstOrNull { days.getOrNull(it)?.average != null }?.let { return it }
        tried += near
        distance++
    }
}
