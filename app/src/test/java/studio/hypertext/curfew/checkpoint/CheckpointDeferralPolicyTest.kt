package studio.hypertext.curfew.checkpoint

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

/**
 * Pins the defer-once-then-drop rule for wake alarms, calls, and Do Not Disturb.
 */
class CheckpointDeferralPolicyTest {
    @Test
    fun deliversWhenNothingBlocks() {
        val decision =
            CheckpointDeferralPolicy.decide(
                DeferralContext(
                    wakeAlarmActive = false,
                    inPhoneCall = false,
                    dndActive = false,
                    alreadyDeferred = false,
                ),
            )
        assertEquals(DeferralDecision.Deliver, decision)
    }

    @Test
    fun defersOnceWhenWakeAlarmCallOrDndIsActive() {
        val expected = DeferralDecision.Defer(10.minutes)
        assertEquals(expected, CheckpointDeferralPolicy.decide(DeferralContext(true, false, false, false)))
        assertEquals(expected, CheckpointDeferralPolicy.decide(DeferralContext(false, true, false, false)))
        assertEquals(expected, CheckpointDeferralPolicy.decide(DeferralContext(false, false, true, false)))
    }

    @Test
    fun dropsAsMissedIfStillBlockedAfterDeferral() {
        assertEquals(
            DeferralDecision.DropAsMissed,
            CheckpointDeferralPolicy.decide(DeferralContext(true, false, false, true)),
        )
        assertEquals(
            DeferralDecision.DropAsMissed,
            CheckpointDeferralPolicy.decide(DeferralContext(false, true, false, true)),
        )
        assertEquals(
            DeferralDecision.DropAsMissed,
            CheckpointDeferralPolicy.decide(DeferralContext(false, false, true, true)),
        )
    }

    @Test
    fun deliversAfterDeferralOnceClear() {
        assertEquals(
            DeferralDecision.Deliver,
            CheckpointDeferralPolicy.decide(DeferralContext(false, false, false, true)),
        )
    }
}
