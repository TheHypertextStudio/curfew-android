package studio.hypertext.curfew.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.readiness.AlarmPresentation
import studio.hypertext.curfew.readiness.AlarmReadiness
import studio.hypertext.curfew.readiness.ReadinessAction
import studio.hypertext.curfew.ui.theme.CurfewTheme

class CurfewOnboardingInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun setupReadErrorOffersRetryWithoutFreshSetupOrReset() {
        var retries = 0
        compose.setContent { CaptureTheme { FirstUseLoadErrorScreen(onRetry = { retries++ }) } }
        compose.onNodeWithText("Couldn’t load setup").assertIsDisplayed()
        compose.onNodeWithText("Try again").revealed().performClick()
        compose.runOnIdle { assertEquals(1, retries) }
        compose.onNodeWithText("Get started").assertDoesNotExist()
        compose.onNodeWithText("Reset").assertDoesNotExist()
    }

    @Test fun welcomeOffersGetStartedAndSignInWithoutPersistenceOrDeferralState() {
        var continued = 0
        var signedIn = 0
        compose.setContent {
            CaptureTheme { CurfewWelcomeScreen(onContinue = { continued++ }, onSignIn = { signedIn++ }) }
        }
        compose.onNodeWithText("Your nights.\nYour mornings.").assertIsDisplayed()
        val wordmark = compose.onNodeWithText("Curfew").fetchSemanticsNode().boundsInRoot
        val viewport = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val introduction = compose.onNodeWithText("Your nights.\nYour mornings.").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Welcome branding belongs to the centered introduction",
            kotlin.math.abs(wordmark.center.x - introduction.center.x) < viewport.width * .08f,
        )
        capture("welcome")
        compose.onNodeWithText("Get started").revealed().performClick()
        compose.onNodeWithText("Sign in").revealed().performClick()
        compose.onNodeWithText("Not now").assertDoesNotExist()
        compose.onNodeWithText("Couldn’t save setup. Try again.").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, continued)
            assertEquals(1, signedIn)
        }
        compose.onNodeWithText("Turn on alarm").assertDoesNotExist()
    }

    @Test fun reviewDoesNotActivateUntilExplicitChoice() {
        var activations = 0
        compose.setContent {
            CaptureTheme {
                AlarmSetupReview(
                    AlarmSetupDraft(
                        "draft-1",
                        LocalTime(7, 0),
                        LocalDate(2026, 10, 21),
                        emptySet(),
                    ),
                    "Morning check-in",
                    false,
                    null,
                    onActivate = { activations++ },
                )
            }
        }
        compose.runOnIdle { assertEquals(0, activations) }
        compose.onNodeWithText("Morning check-in").revealed().assertIsDisplayed()
        capture("review")
        compose.onNodeWithText("Turn on alarm").revealed().performClick()
        compose.runOnIdle { assertEquals(1, activations) }
    }

    @Test fun missingFullScreenAccessShowsItsPurposeAndNoCompletedChecklist() {
        var requests = 0
        compose.setContent {
            CaptureTheme {
                AlarmReadinessScreen(
                    AlarmReadiness(
                        false,
                        setOf(ReadinessAction.GRANT_FULL_SCREEN_ACCESS),
                        emptySet(),
                        AlarmPresentation.LOCK_SCREEN_NOTIFICATION,
                    ),
                    {},
                    {},
                    {},
                    {},
                    {},
                    {},
                    {},
                    onGrantFullScreen = { requests++ },
                )
            }
        }
        compose.onNodeWithText("On your lock screen").assertIsDisplayed()
        compose.onNodeWithText("Allow Curfew to appear over your lock screen.").assertIsDisplayed()
        compose.onNodeWithText("Play alarm preview").assertDoesNotExist()
        compose.onNodeWithText("Exact alarms").assertDoesNotExist()
        compose.onNodeWithText("Notifications").assertDoesNotExist()
        capture("full-screen-access")
        compose.onNodeWithText("Allow alarm screen").revealed().performClick()
        compose.runOnIdle { assertEquals(1, requests) }
        compose.onNodeWithText("On your lock screen").assertIsDisplayed()
    }

    @Test fun liveCapabilityChangeMovesToSoundWithoutClaimingHearing() {
        val required = mutableStateOf(setOf(ReadinessAction.GRANT_FULL_SCREEN_ACCESS, ReadinessAction.PLAY_TEST_SOUND))
        var sounds = 0
        compose.setContent {
            CaptureTheme {
                AlarmReadinessScreen(
                    AlarmReadiness(required.value.isEmpty(), required.value, emptySet(), AlarmPresentation.FULL_SCREEN),
                    {},
                    {},
                    {},
                    { sounds++ },
                    {},
                    {},
                    {},
                    onGrantFullScreen = {
                        required.value = setOf(ReadinessAction.PLAY_TEST_SOUND)
                    },
                )
            }
        }
        compose.onNodeWithText("Allow alarm screen").revealed().performClick()
        compose.onNodeWithText("Try your alarm").assertIsDisplayed()
        capture("sound")
        compose.onNodeWithText("Play alarm preview").revealed().performClick()
        compose.runOnIdle { assertEquals(1, sounds) }
        compose.onNodeWithText("Try your alarm").assertIsDisplayed()
        compose.onNodeWithText("Ready").assertDoesNotExist()
    }

    @androidx.compose.runtime.Composable
    private fun CaptureTheme(content: @androidx.compose.runtime.Composable () -> Unit) {
        CurfewTheme {
            androidx.compose.material3.Surface(
                modifier =
                    androidx.compose.ui.Modifier
                        .fillMaxSize(),
            ) { content() }
        }
    }

    @Test fun aVerifiedConnectionStillLetsSetupContinueAfterBack() {
        var next = 0
        compose.setContent {
            CaptureTheme {
                CheckInScreen(
                    "saved-id",
                    "Morning check-in",
                    true,
                    false,
                    null,
                    { _, _, _ -> "condition-1" },
                    {},
                    {},
                    onDone = { next++ },
                    inSetup = true,
                )
            }
        }
        compose.onNodeWithText("Continue").revealed().performClick()
        compose.runOnIdle { assertEquals(1, next) }
    }

    private fun capture(scene: String) {
        val output =
            InstrumentationRegistry
                .getInstrumentation()
                .targetContext.cacheDir
                .resolve("onboarding-$scene.png")
        output.outputStream().use {
            compose
                .onRoot()
                .captureToImage()
                .asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
