package studio.hypertext.curfew.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class AlarmCampaignEngineTest {
    private val engine = AlarmCampaignEngine()
    private val start = Instant.parse("2026-08-10T07:00:00Z")
    private val policy = AlarmRecurrencePolicy.default()
    private val scheduled = AlarmCampaignState.Scheduled("campaign", start, policy, setOf("device"))

    @Test
    fun `the default cadence rings for two minutes then stays quiet for one`() {
        val ringing = engine.advanceTo(scheduled, start) as AlarmCampaignState.Ringing
        assertEquals(start.plus(2.minutes), ringing.ringEndsAt)

        val quiet = engine.advanceTo(ringing, ringing.ringEndsAt) as AlarmCampaignState.Quiet
        assertEquals(ringing.ringEndsAt.plus(1.minutes), quiet.nextAttemptAt)
    }

    @Test
    fun `the campaign keeps advancing beyond the former attempt ceiling`() {
        val ringing = engine.advanceTo(scheduled, start.plus(72.minutes))
        assertTrue(ringing is AlarmCampaignState.Ringing)
        assertEquals(25, (ringing as AlarmCampaignState.Ringing).attempt)
    }

    @Test
    fun `only a verified release or override makes the campaign terminal`() {
        val ringing = engine.advanceTo(scheduled, start) as AlarmCampaignState.Ringing
        assertTrue(engine.onConditionUnavailable(ringing) is AlarmCampaignState.Ringing)
        assertTrue(engine.satisfy(ringing, start.plus(1.seconds), "Docket") is AlarmCampaignState.Satisfied)
    }
}
