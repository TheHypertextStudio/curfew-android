package studio.hypertext.curfew.ui

import androidx.compose.runtime.toMutableStateList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the first-run setup guarantees of [CurfewNavigationState]: before a Sunrise alarm is
 * saved, no sequence of navigation calls puts Daily in the back stack, and Back at the setup root
 * reports that the activity should finish.
 */
class CurfewNavigationStateTest {
    /** Builds a navigation state from the same cold-launch stack the app uses. */
    private fun state(
        first: CurfewDestination,
        setupRequired: Boolean,
        hasDraft: Boolean = false,
    ) = CurfewNavigationState(initialBackStack(first, setupRequired, hasDraft).toMutableStateList(), setupRequired)

    @Test
    fun freshInstallStartsAtWelcomeWithNothingBeneathIt() {
        val nav = state(CurfewDestination.Welcome, setupRequired = true)

        assertEquals(listOf(CurfewDestination.Welcome), nav.backStack.toList())
        assertFalse("Back at the root must let the activity finish", nav.popBack())
    }

    @Test
    fun resumedDraftStartsAtTheWakeTimeEditorNotHome() {
        val nav = state(CurfewDestination.CheckIn, setupRequired = true, hasDraft = true)

        assertEquals(listOf(CurfewDestination.Edit, CurfewDestination.CheckIn), nav.backStack.toList())
        assertTrue(nav.popBack())
        assertFalse(nav.popBack())
        assertEquals(CurfewDestination.Edit, nav.currentDestination)
    }

    @Test
    fun noPathReachesDailyBeforeAnAlarmIsSaved() {
        val nav = state(CurfewDestination.Welcome, setupRequired = true)
        val moves: List<(CurfewNavigationState) -> Unit> =
            listOf(
                { it.navigate(CurfewDestination.Edit) },
                { it.navigate(CurfewDestination.Daily) },
                { it.navigate(CurfewDestination.CheckIn) },
                { it.popBack() },
                { it.navigateToRoot() },
                { it.navigate(CurfewDestination.Readiness) },
                { it.navigate(CurfewDestination.Review) },
                { it.navigate(CurfewDestination.Settings) },
                { it.navigate(CurfewDestination.Daily) },
            )
        // Every ordering of three moves, so a later fix cannot open one path by accident.
        for (a in moves) {
            for (b in moves) {
                for (c in moves) {
                    val probe = state(CurfewDestination.Welcome, setupRequired = true)
                    a(probe)
                    b(probe)
                    c(probe)
                    assertFalse(
                        "Daily entered setup: ${probe.backStack.toList()}",
                        CurfewDestination.Daily in probe.backStack,
                    )
                    while (probe.popBack()) Unit
                    assertEquals(CurfewDestination.Welcome, probe.currentDestination)
                }
            }
        }
        nav.navigate(CurfewDestination.Daily)
        assertEquals(listOf(CurfewDestination.Welcome), nav.backStack.toList())
    }

    @Test
    fun navigateToRootDuringSetupReturnsToTheSetupRoot() {
        val nav = state(CurfewDestination.Edit, setupRequired = true)
        nav.navigate(CurfewDestination.CheckIn)
        nav.navigate(CurfewDestination.Readiness)

        nav.navigateToRoot()

        assertEquals(listOf(CurfewDestination.Edit), nav.backStack.toList())
    }

    @Test
    fun savingTheAlarmMakesDailyTheOnlyEntry() {
        val nav = state(CurfewDestination.Welcome, setupRequired = true)
        nav.navigate(CurfewDestination.Edit)
        nav.navigate(CurfewDestination.Review)

        nav.finishSetup()

        assertFalse(nav.setupRequired)
        assertEquals(listOf(CurfewDestination.Daily), nav.backStack.toList())
        assertFalse(nav.popBack())
    }

    @Test
    fun finishedSetupKeepsDailyBeneathOtherScreens() {
        val nav = state(CurfewDestination.Settings, setupRequired = false)

        assertEquals(listOf(CurfewDestination.Daily, CurfewDestination.Settings), nav.backStack.toList())
        nav.navigate(CurfewDestination.Daily)
        assertEquals(listOf(CurfewDestination.Daily), nav.backStack.toList())
    }

    @Test
    fun nonSetupLaunchTargetDuringSetupFallsBackToWelcome() {
        assertEquals(
            listOf(CurfewDestination.Welcome),
            initialBackStack(CurfewDestination.Daily, setupRequired = true, hasDraft = false),
        )
    }
}
