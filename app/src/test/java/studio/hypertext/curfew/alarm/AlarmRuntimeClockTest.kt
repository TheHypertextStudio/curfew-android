package studio.hypertext.curfew.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class AlarmRuntimeClockTest {
    private val start = Instant.parse("2026-10-20T07:00:00Z")
    private val engine = AlarmCampaignEngine()
    private val scheduled =
        AlarmCampaignState.Scheduled("morning", start, AlarmRecurrencePolicy.default(), setOf("phone"))
    private val ringing = engine.advanceTo(scheduled, start)

    private fun snapshot(state: AlarmCampaignState) = AlarmRuntimeSnapshot(state, start, 1000, "boot")

    @Test fun `active elapsed time ignores a forward wall clock jump`() {
        assertEquals(
            start.plus(10.seconds),
            AlarmRuntimeClock.effectiveNow(snapshot(ringing), start.plus(310.seconds), 11000, "boot"),
        )
    }

    @Test fun `active elapsed time ignores a backward wall clock jump`() {
        assertEquals(
            start.plus(10.seconds),
            AlarmRuntimeClock.effectiveNow(snapshot(ringing), start.minus(300.seconds), 11000, "boot"),
        )
    }

    @Test fun `scheduled alarms follow the changed wall clock`() {
        assertEquals(
            start.plus(310.seconds),
            AlarmRuntimeClock.effectiveNow(snapshot(scheduled), start.plus(310.seconds), 11000, "boot"),
        )
    }

    @Test fun `a new boot uses wall time instead of a prior elapsed clock`() {
        assertEquals(
            start.plus(310.seconds),
            AlarmRuntimeClock.effectiveNow(snapshot(ringing), start.plus(310.seconds), 11000, "new-boot"),
        )
    }

    @Test fun `saving after a clock jump retains the logical active anchor`() {
        val checkpoint =
            AlarmRuntimeClock.checkpoint(snapshot(ringing), ringing, start.plus(310.seconds), 11000, "boot")
        assertEquals(start.plus(10.seconds), checkpoint.persistedAtWall)
        assertEquals(
            start.plus(15.seconds),
            AlarmRuntimeClock.effectiveNow(checkpoint, start.plus(315.seconds), 16000, "boot"),
        )
    }

    @Test fun `a different occurrence cannot inherit an active clock anchor`() {
        val another = (ringing as AlarmCampaignState.Ringing).copy(campaignId = "another")
        assertEquals(
            start.plus(310.seconds),
            AlarmRuntimeClock
                .checkpoint(snapshot(ringing), another, start.plus(310.seconds), 11000, "boot")
                .persistedAtWall,
        )
    }

    @Test fun `first active checkpoint uses the wall time at activation`() {
        assertEquals(
            start.plus(310.seconds),
            AlarmRuntimeClock
                .checkpoint(snapshot(scheduled), ringing, start.plus(310.seconds), 11000, "boot")
                .persistedAtWall,
        )
    }

    @Test fun `ring boundary maps its remaining duration to changed wall time`() {
        assertEquals(
            start.plus(420.seconds),
            AlarmRuntimeClock.nextTransitionAt(snapshot(ringing), start.plus(310.seconds), 11000, "boot"),
        )
    }

    @Test fun `quiet boundary also follows elapsed time`() {
        val quiet = engine.advanceTo(ringing, start.plus(120.seconds))
        val saved = AlarmRuntimeSnapshot(quiet, start.plus(120.seconds), 121000, "boot")
        assertEquals(
            start.plus(480.seconds),
            AlarmRuntimeClock.nextTransitionAt(saved, start.plus(430.seconds), 131000, "boot"),
        )
    }

    @Test fun `scheduled trigger remains an absolute local schedule boundary`() {
        assertEquals(
            start,
            AlarmRuntimeClock.nextTransitionAt(snapshot(scheduled), start.minus(300.seconds), 11000, "boot"),
        )
    }

    @Test fun `terminal outcomes have no transition`() {
        val terminal = engine.satisfy(ringing, start.plus(1.seconds), "Verified")
        assertNull(AlarmRuntimeClock.nextTransitionAt(snapshot(terminal), start.plus(310.seconds), 11000, "boot"))
    }
}
