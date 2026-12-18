package studio.hypertext.curfew.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Docket's "Action feedback" rules, as Curfew's ActionButton applies them. */
class ActionButtonRulesTest {
    @Test
    fun labelsFollowThePhase() {
        assertEquals("Save", ActionButtonRules.label(ActionButtonPhase.Idle, "Save", "Saved"))
        assertEquals("Save", ActionButtonRules.label(ActionButtonPhase.Working, "Save", "Saved"))
        assertEquals("Saved", ActionButtonRules.label(ActionButtonPhase.Done, "Save", "Saved"))
        assertEquals("Try again", ActionButtonRules.label(ActionButtonPhase.Failed, "Save", "Saved"))
    }

    @Test
    fun resetsAfterThreeSeconds() {
        assertEquals(3_000L, ActionButtonRules.RESET_MS)
    }

    @Test
    fun outcomeIsDoneOnlyWhenTheActionHappened() =
        runBlocking {
            assertEquals(ActionButtonPhase.Done, ActionButtonRules.outcome { true })
            assertEquals(ActionButtonPhase.Failed, ActionButtonRules.outcome { false })
            assertEquals(ActionButtonPhase.Failed, ActionButtonRules.outcome { error("disk full") })
        }

    @Test(expected = CancellationException::class)
    fun cancellationIsNotAFailure() {
        runBlocking { ActionButtonRules.outcome { throw CancellationException("left the screen") } }
    }
}
