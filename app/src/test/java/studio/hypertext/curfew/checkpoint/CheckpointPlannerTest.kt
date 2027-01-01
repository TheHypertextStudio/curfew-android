package studio.hypertext.curfew.checkpoint

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Pins which alarms the planner schedules, cancels, and defers, using a recording fake gateway and a fixed clock.
 */
class CheckpointPlannerTest {
    private val zone = TimeZoneContext.System.get("America/Los_Angeles")
    private val now: Instant =
        LocalDate.parse("2026-11-30").atTime(LocalTime(9, 0)).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)

    private class FakeGateway : CheckpointAlarmGateway {
        val scheduled = mutableMapOf<String, Instant>()
        val deferred = mutableMapOf<String, Instant>()
        val cancelled = mutableListOf<String>()

        override fun schedule(
            checkpointId: String,
            at: Instant,
        ) {
            scheduled[checkpointId] = at
        }

        override fun scheduleDeferred(
            checkpointId: String,
            at: Instant,
        ) {
            deferred[checkpointId] = at
        }

        override fun cancel(checkpointId: String) {
            cancelled += checkpointId
            scheduled.remove(checkpointId)
            deferred.remove(checkpointId)
        }
    }

    private fun definition(
        id: String,
        enabled: Boolean = true,
    ) = CheckpointDefinition(
        id = id,
        name = id,
        questions = listOf(CheckpointQuestion.YesNo("q", "Okay?")),
        schedule = CheckpointSchedule.Fixed(LocalTime(15, 0)),
        weekdays = DayOfWeek.entries.toSet(),
        enabled = enabled,
    )

    @Test
    fun schedulesTheNextFiringForAnEnabledCheckpoint() {
        val gateway = FakeGateway()
        CheckpointPlanner(CheckpointScheduler(), gateway) { now }.reschedule(definition("a"), zone)
        assertEquals(
            LocalDate.parse("2026-11-30").atTime(LocalTime(15, 0)).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE),
            gateway.scheduled["a"],
        )
    }

    @Test
    fun cancelsADisabledCheckpointInsteadOfLeavingItsAlarm() {
        val gateway = FakeGateway()
        val planner = CheckpointPlanner(CheckpointScheduler(), gateway) { now }
        planner.reschedule(definition("a"), zone)
        planner.reschedule(definition("a", enabled = false), zone)
        assertTrue("a" !in gateway.scheduled)
        assertEquals(listOf("a"), gateway.cancelled)
    }

    @Test
    fun rescheduleAllCancelsCheckpointsThatNoLongerExist() {
        val gateway = FakeGateway()
        val planner = CheckpointPlanner(CheckpointScheduler(), gateway) { now }
        planner.rescheduleAll(listOf(definition("a"), definition("b")), zone)
        planner.rescheduleAll(listOf(definition("a")), zone, knownIds = setOf("a", "b"))
        assertEquals(setOf("a"), gateway.scheduled.keys)
        assertTrue("b" in gateway.cancelled)
    }

    @Test
    fun rescheduleAfterFireMovesPastScheduledMinuteWhenDeliveredSlightlyEarly() {
        val scheduled =
            LocalDate.parse("2026-11-30").atTime(LocalTime(15, 0)).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
        val slightlyEarly = scheduled.minus(400.milliseconds)
        val gateway = FakeGateway()
        val planner = CheckpointPlanner(CheckpointScheduler(), gateway) { slightlyEarly }
        planner.rescheduleAfterFire(definition("a"), scheduled, zone)
        assertEquals(
            LocalDate.parse("2026-12-01").atTime(LocalTime(15, 0)).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE),
            gateway.scheduled["a"],
        )
    }

    @Test
    fun scheduleDeferredTracksDeferredRetrySeparately() {
        val gateway = FakeGateway()
        val retryAt = now.plus(600.seconds)
        gateway.scheduleDeferred("a", retryAt)
        assertEquals(retryAt, gateway.deferred["a"])
        gateway.cancel("a")
        assertTrue("a" !in gateway.deferred)
    }
}
