package studio.hypertext.curfew.checkpoint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Pins which alarms the planner schedules, cancels, and defers, using a recording fake gateway and a fixed clock.
 */
class CheckpointPlannerTest {
    private val zone = ZoneId.of("America/Los_Angeles")
    private val now: Instant = ZonedDateTime.of(LocalDate.parse("2026-11-30"), LocalTime.of(9, 0), zone).toInstant()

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
        schedule = CheckpointSchedule.Fixed(LocalTime.of(15, 0)),
        weekdays = DayOfWeek.values().toSet(),
        enabled = enabled,
    )

    @Test
    fun schedulesTheNextFiringForAnEnabledCheckpoint() {
        val gateway = FakeGateway()
        CheckpointPlanner(CheckpointScheduler(), gateway) { now }.reschedule(definition("a"), zone)
        assertEquals(
            ZonedDateTime.of(LocalDate.parse("2026-11-30"), LocalTime.of(15, 0), zone).toInstant(),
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
        val scheduled = ZonedDateTime.of(LocalDate.parse("2026-11-30"), LocalTime.of(15, 0), zone).toInstant()
        val slightlyEarly = scheduled.minusMillis(400)
        val gateway = FakeGateway()
        val planner = CheckpointPlanner(CheckpointScheduler(), gateway) { slightlyEarly }
        planner.rescheduleAfterFire(definition("a"), scheduled, zone)
        assertEquals(
            ZonedDateTime.of(LocalDate.parse("2026-12-01"), LocalTime.of(15, 0), zone).toInstant(),
            gateway.scheduled["a"],
        )
    }

    @Test
    fun scheduleDeferredTracksDeferredRetrySeparately() {
        val gateway = FakeGateway()
        val retryAt = now.plusSeconds(600)
        gateway.scheduleDeferred("a", retryAt)
        assertEquals(retryAt, gateway.deferred["a"])
        gateway.cancel("a")
        assertTrue("a" !in gateway.deferred)
    }
}
