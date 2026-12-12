package studio.hypertext.curfew.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.bottom
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.height
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.left
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.right
import androidx.compose.ui.test.top
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.readiness.AlarmPresentation
import studio.hypertext.curfew.readiness.AlarmReadiness
import studio.hypertext.curfew.readiness.ReadinessAction
import studio.hypertext.curfew.ui.theme.CurfewTheme
import java.io.IOException

/**
 * Captures the setup journey with deterministic state and actions so visual differences are
 * attributable to presentation.
 */
class SetupCaptureInstrumentedTest {
    @get:Rule val compose =
        createAndroidComposeRule<ComponentActivity>(
            effectContext =
                object : MotionDurationScale {
                    override val scaleFactor = 1f
                },
        )
    private var saves = 0

    @Before fun prepareWindow() {
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    @Test fun setupUsesTheAvailableWindowWithoutActivatingAnAlarm() {
        val callback = mutableStateOf<String?>(null)
        val verified = mutableStateOf(false)
        val exported = mutableStateOf(false)
        val required = mutableStateOf(setOf(ReadinessAction.GRANT_FULL_SCREEN_ACCESS))
        compose.setContent { SetupFixture(callback, verified, exported, required) }
        captureTimeAndDeferError()
        compose.onNodeWithText("I have a service").performScrollTo().performClick()
        capture("connection")
        assertSaveCheckInReachable()
        typeServiceAddressAndAwaitKeyboard()
        assertServiceAddressClearsBackAndKeyboard()
        capture("keyboard")
        Espresso.closeSoftKeyboard()
        captureTransferThroughReview()
        captureWakeTimeMotion()
        compose.runOnIdle { assertEquals(0, saves) }
    }

    @Composable
    private fun SetupFixture(
        callback: MutableState<String?>,
        verified: MutableState<Boolean>,
        exported: MutableState<Boolean>,
        required: MutableState<Set<ReadinessAction>>,
    ) {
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
                onSaveCallback = { _, _, _ ->
                    callback.value = "capture"
                    "capture"
                },
                sunriseAlarm = null,
                callbackId = callback.value,
                conditionLabel = callback.value?.let { "Morning check-in" },
                alarmBusy = false,
                alarmError = null,
                onSaveAlarm = { saves++ },
                onToggleAlarm = {},
                startSetup = true,
                conditionVerified = verified.value,
                onVerifyCondition = { verified.value = true },
                onGrantFullScreen = { required.value = emptySet() },
                onWelcomeChoice = { throw IOException("capture storage failure") },
                onExportCondition = { exported.value = true },
                conditionSetupFileSaved = exported.value,
            )
        }
    }

    private fun captureTimeAndDeferError() {
        capture("time")
        compose.onNodeWithText("Continue").performScrollTo().performClick()
        capture("introduction")
        compose.onNodeWithText("Save for later").performScrollTo().performClick()
        capture("defer-error")
        val errorBounds = compose.onNodeWithText("Couldn’t save your wake time. Try again.").getUnclippedBoundsInRoot()
        val retryBounds = compose.onNodeWithText("Save for later").getUnclippedBoundsInRoot()
        val viewport = compose.onRoot().getUnclippedBoundsInRoot()
        assertTrue(
            "The full error and retry must be visible after failure",
            errorBounds.top >= viewport.top && retryBounds.bottom <= viewport.bottom,
        )
    }

    private fun assertSaveCheckInReachable() {
        // Short windows and visible connection details can require scrolling.
        // The entire submit action must be reachable within the viewport.
        compose.onNodeWithText("Save check-in").performScrollTo()
        val action = compose.onNodeWithText("Save check-in").getUnclippedBoundsInRoot()
        val connectionViewport = compose.onRoot().getUnclippedBoundsInRoot()
        assertTrue(
            "The full Save action must be reachable",
            action.top >= connectionViewport.top && action.bottom <= connectionViewport.bottom,
        )
    }

    private fun imeBottom(): Int? =
        ViewCompat
            .getRootWindowInsets(compose.activity.window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.ime())
            ?.bottom

    private fun typeServiceAddressAndAwaitKeyboard() {
        compose
            .onNodeWithText("Service address")
            .performScrollTo()
            .performClick()
            .performTextInput("https://wake.example.test/check-in")
        compose.waitUntil(5_000) {
            ViewCompat
                .getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        // IME visibility precedes the final scroll/resize frame on some profiles.
        // Wait for the same whole-field invariant asserted below, rather than a fixed delay.
        compose.waitUntil(5_000) {
            val bounds = compose.onNode(hasSetTextAction() and hasText("Service address")).getUnclippedBoundsInRoot()
            val bottom = imeBottom() ?: 0
            bottom > 0 &&
                bounds.bottom.value <=
                (compose.activity.window.decorView.height - bottom) /
                compose.activity.resources.displayMetrics.density
        }
    }

    private fun assertServiceAddressClearsBackAndKeyboard() {
        val input = compose.onNode(hasSetTextAction() and hasText("Service address")).getUnclippedBoundsInRoot()
        val back = compose.onNodeWithContentDescription("Back").getUnclippedBoundsInRoot()
        val density = compose.activity.resources.displayMetrics.density
        val ime = requireNotNull(imeBottom())
        val keyboardTop = (compose.activity.window.decorView.height - ime) / density
        assertTrue(
            "The input must not overlap Back: $input, $back",
            input.top >= back.bottom || input.left >= back.right || input.right <= back.left,
        )
        assertTrue(
            "The whole input must stay above the IME: $input, $keyboardTop",
            input.bottom.value <= keyboardTop,
        )
    }

    private fun captureTransferThroughReview() {
        compose.onNodeWithText("Save check-in").performScrollTo().performClick()
        capture("transfer")
        if (compose.activity.resources.configuration.fontScale >= 1.5f) {
            compose.onNodeWithText("Test connection").performScrollTo()
            capture("transfer-actions")
        }
        compose.onNodeWithText("Save setup file").performScrollTo().performClick()
        capture("test-ready")
        if (compose.activity.resources.configuration.fontScale >= 1.5f) {
            compose.onNodeWithText("Test connection").performScrollTo()
            capture("test-ready-actions")
        }
        compose.onNodeWithText("Test connection").performScrollTo().performClick()
        capture("connected")
        compose.onNodeWithText("Continue").performScrollTo().performClick()
        capture("permissions")
        compose.onNodeWithText("Allow alarm screen").performScrollTo().performClick()
        capture("review")
        if (compose.activity.resources.configuration.fontScale >= 1.5f) {
            compose.onNodeWithText("Turn on alarm").performScrollTo()
            capture("review-actions")
        }
    }

    private fun captureWakeTimeMotion() {
        // Capture the actual shared wake-time transition with the navigation clock controlled.
        compose.onNodeWithContentDescription("Edit wake time").performScrollTo()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Edit wake time").performClick()
        for (time in listOf(16L, 96L, 240L, 800L)) {
            compose.mainClock
                .advanceTimeBy(
                    if (time == 16L) {
                        16
                    } else if (time == 96L) {
                        80
                    } else if (time == 240L) {
                        144
                    } else {
                        560
                    },
                )
            capture("motion-$time")
        }
        compose.mainClock.autoAdvance = true
    }

    private fun capture(scene: String) {
        val expected =
            when (scene) {
                "time" -> "Once"
                "introduction" -> "I have a service"
                "defer-error" -> "Couldn’t save your wake time. Try again."
                "connection", "keyboard" -> "Service address"
                "transfer", "transfer-actions" -> "Test connection"
                "test-ready", "test-ready-actions" -> "Test connection"
                "connected" -> "Connected"
                "permissions" -> "Allow alarm screen"
                "review", "review-actions" -> "Turn on alarm"
                else -> null
            }
        if (expected != null) {
            compose.waitUntil(5_000) { compose.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(expected).assertExists()
        }
        compose.waitForIdle()
        // The system screenshot includes IME and bars; allow the submitted Surface frame to reach the compositor.
        Thread.sleep(150)
        val output =
            InstrumentationRegistry
                .getInstrumentation()
                .targetContext.cacheDir
                .resolve("setup-$scene.png")
        output.outputStream().use {
            InstrumentationRegistry
                .getInstrumentation()
                .uiAutomation
                .takeScreenshot()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
