package studio.hypertext.curfew.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.readiness.AlarmPresentation
import studio.hypertext.curfew.readiness.AlarmReadiness
import studio.hypertext.curfew.readiness.ReadinessAction
import studio.hypertext.curfew.ui.theme.CurfewTheme
import kotlin.time.Clock

/**
 * Exercises setup navigation and activation with in-memory feature state, independent of
 * Android scheduling permissions.
 */
class SetupFlowInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val required = mutableStateOf<Set<ReadinessAction>>(emptySet())
    private var saves = 0
    private val alarm = mutableStateOf<studio.hypertext.curfew.alarm.SavedSunriseAlarm?>(null)
    private val draft =
        AlarmSetupDraft(
            "draft",
            LocalTime(7, 0),
            Clock.System
                .now()
                .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
                .date
                .plus(1, DateTimeUnit.DAY),
            emptySet(),
        )

    private fun show(
        welcome: Boolean = false,
        resume: Boolean = true,
        draft: AlarmSetupDraft? = this.draft,
        verified: Boolean = true,
        restoration: StateRestorationTester? = null,
    ) {
        val content: @Composable () -> Unit = {
            CurfewTheme {
                CurfewAppFixture(
                    readiness =
                        AlarmReadiness(
                            required.value.isEmpty(),
                            required.value,
                            emptySet(),
                            AlarmPresentation.FULL_SCREEN,
                        ),
                    accountEnrolled = false,
                    accountSignedIn = false,
                    accountRecoveryState = null,
                    onGrantExactAlarm = {},
                    onGrantNotifications = {},
                    onRepairAlarmChannel = {},
                    onPlayTestSound = {},
                    onAcknowledgeLimitations = {},
                    onOpenAccount = {},
                    onEnrollAccount = {},
                    onRestoreRecoveryKey = {},
                    onAcknowledgeRecoveryKey = {},
                    onSaveCallback = { _, _, _ -> "condition-1" },
                    sunriseAlarm = alarm.value,
                    callbackId = if (verified) "connection" else null,
                    conditionLabel = if (verified) "Morning check-in" else null,
                    alarmBusy = false,
                    alarmError = null,
                    onSaveAlarm = { saves++ },
                    onToggleAlarm = {},
                    showWelcome = welcome,
                    startSetup = resume,
                    setupDraft = draft,
                    conditionVerified = verified,
                    onGrantFullScreen = { required.value = emptySet() },
                )
            }
        }
        if (restoration == null) compose.setContent(content) else restoration.setContent(content)
    }

    @Test fun reviewBackDoesNotBounceThroughCompletedPermissions() {
        required.value = setOf(ReadinessAction.GRANT_FULL_SCREEN_ACCESS)
        show()
        compose.onNodeWithText("Allow alarm screen").revealed().performClick()
        compose.onNodeWithText("Turn on alarm").revealed().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Turn on alarm").assertDoesNotExist()
        compose.onNodeWithText("Set your week").revealed().assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, saves) }
    }

    @Test fun reviewRetainsItsDraftAfterSavedStateRestoration() {
        val restore = StateRestorationTester(compose)
        show(welcome = true, resume = false, draft = null, restoration = restore)
        compose.onNodeWithText("Get started").performClick()
        compose.onNodeWithText("Continue").revealed().performClick()
        compose.onNodeWithText("Turn on alarm").revealed().assertExists()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Turn on alarm").revealed().assertIsDisplayed()
        compose.onNodeWithText("Morning check-in").assertExists()
    }

    @Test fun coldResumedReviewCanGoBackToItsWakeTime() {
        show()
        compose.onNodeWithText("Turn on alarm").revealed().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Set your week").revealed().assertIsDisplayed()
    }

    @Test fun welcomeAdvancesWithoutWritingPreferences() {
        show(welcome = true, resume = false, draft = null)
        compose.onNodeWithText("Get started").performClick()
        compose.onNodeWithText("Set your week").assertExists()
        compose.onNodeWithText("Couldn’t save your wake time. Try again.").assertDoesNotExist()
        compose.onNodeWithText("Not now").assertDoesNotExist()
    }

    @Test fun backFromManualConnectionReturnsToItsIntroduction() {
        // Setup now offers only a place code, so the manual connection is reached from Settings.
        show(resume = false, draft = null, verified = false)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Check-in").revealed().performClick()
        compose.onNodeWithText("I have a service").revealed().performClick()
        compose.onNodeWithText("Service address").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("I have a service").revealed().assertIsDisplayed()
        compose.onNodeWithText("Service address").assertDoesNotExist()
    }

    @Test fun restoredPendingActivationCanRetryInsteadOfStayingBusy() {
        val restore = StateRestorationTester(compose)
        show(restoration = restore)
        compose.onNodeWithText("Turn on alarm").revealed().performClick()
        compose.onNodeWithText("Turning on…").assertExists()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Turn on alarm").revealed().assertIsEnabled()
    }

    @Test fun activationCommittedAfterRestorationReconcilesToDaily() {
        val restore = StateRestorationTester(compose)
        show(restoration = restore)
        compose.onNodeWithText("Turn on alarm").revealed().performClick()
        restore.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            alarm.value =
                studio.hypertext.curfew.alarm
                    .SavedSunriseAlarm(draft.toSchedule("connection"), null)
        }
        compose.onNodeWithContentDescription("Settings").assertIsDisplayed()
        compose.onNodeWithText("Turn on alarm").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, saves) }
    }

    @Test fun returningFromPermissionsInSettingsDoesNotOpenCheckIn() {
        show(resume = false, draft = null, verified = false)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Alarm setup").performClick()
        compose.onNodeWithText("Done").revealed().performClick()
        compose.onNodeWithText("Account").assertExists()
        compose.onNodeWithText("I have a service").assertDoesNotExist()
    }
}
