package studio.hypertext.curfew.nearby

import java.time.Duration
import java.time.Instant

/** When the phone stops sending nearby packets. The times fall on clock marks, so they don't show the unlock. */
internal object NearbyUnlockTimes {
    /** How often a phone repeats its unlock after the first run. */
    val REPEAT_EVERY: Duration = Duration.ofMinutes(15)

    /** Long enough for several packets, so a sleeping radio or a lost one doesn't matter. */
    val REPEAT_LENGTH: Duration = Duration.ofSeconds(30)

    private val firstRun = Duration.ofMinutes(4)
    private val firstRunMark = Duration.ofMinutes(5)
    private val offer = Duration.ofHours(2)
    private val offerMark = Duration.ofMinutes(30)

    /** The first five-minute mark at least four minutes away. Android stops background work after ten. */
    fun firstRunEnds(now: Instant): Instant = nextMark(now.plus(firstRun), firstRunMark)

    /** The first half-hour mark at least two hours after the unlock. */
    fun offerEnds(releasedAt: Instant): Instant = nextMark(releasedAt.plus(offer), offerMark)

    private fun nextMark(
        earliest: Instant,
        every: Duration,
    ): Instant {
        val step = every.toMillis()
        return Instant.ofEpochMilli(-Math.floorDiv(-earliest.toEpochMilli(), step) * step)
    }
}
