package studio.hypertext.curfew.nearby
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** When the phone stops sending nearby packets. The times fall on clock marks, so they don't show the unlock. */
internal object NearbyUnlockTimes {
    /** How often a phone repeats its unlock after the first run. */
    val REPEAT_EVERY: Duration = 15.minutes

    /** Long enough for several packets, so a sleeping radio or a lost one doesn't matter. */
    val REPEAT_LENGTH: Duration = 30.seconds

    private val firstRun = 4.minutes
    private val firstRunMark = 5.minutes
    private val offer = 2.hours
    private val offerMark = 30.minutes

    /** The first five-minute mark at least four minutes away. Android stops background work after ten. */
    fun firstRunEnds(now: Instant): Instant = nextMark(now.plus(firstRun), firstRunMark)

    /** The first half-hour mark at least two hours after the unlock. */
    fun offerEnds(releasedAt: Instant): Instant = nextMark(releasedAt.plus(offer), offerMark)

    private fun nextMark(
        earliest: Instant,
        every: Duration,
    ): Instant {
        val step = every.inWholeMilliseconds
        return Instant.fromEpochMilliseconds(-Math.floorDiv(-earliest.toEpochMilliseconds(), step) * step)
    }
}
