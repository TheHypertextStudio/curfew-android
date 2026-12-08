package studio.hypertext.curfew.account

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies which package IDs and build flags allow browser OAuth sign-in. */
class AccountSignInAvailabilityTest {
    @Test
    fun productionAndStagingApplicationsCanStartAccountSignInWhenEnabled() {
        assertTrue(canUseAccountSignIn("studio.hypertext.curfew", signInEnabled = true))
        assertTrue(canUseAccountSignIn("studio.hypertext.curfew.staging", signInEnabled = true))
    }

    @Test
    fun isolatedDisabledAndUnrecognizedApplicationsCannotStartSignIn() {
        for (id in listOf("studio.hypertext.curfew.acceptance", "studio.hypertext.curfew.other", "")) {
            assertFalse(canUseAccountSignIn(id, signInEnabled = true))
        }
        assertFalse(canUseAccountSignIn("studio.hypertext.curfew", signInEnabled = false))
    }
}
