package studio.hypertext.curfew.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.checkin.PlaceCheckIn
import studio.hypertext.curfew.checkin.PlaceDraft
import studio.hypertext.curfew.ui.theme.CurfewTheme

/**
 * Checks that injected system insets and keyboard changes do not hide or
 * overlap task controls. This fixture does not establish physical notch or navigation behavior.
 */
class ScreenInsetsInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun standaloneScreensKeepActionsOutsideCutoutsAndSystemBars() {
        val scene = mutableStateOf("ringing")
        val draft = PlaceCheckIn.create("Bathroom")
        val instrumentation =
            androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation()
        val pkg = instrumentation.targetContext.packageName
        instrumentation.uiAutomation.executeShellCommand("pm revoke $pkg android.permission.CAMERA").close()
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent { StandaloneScene(scene.value, draft) }
        for ((screen, actions) in listOf(
            "ringing" to listOf("Scan code", "Alarm recovery"),
            "recovery" to listOf("Open security settings"),
            "scanner" to listOf("Allow camera"),
            "welcome" to listOf("Get started"),
            "load-error" to listOf("Try again"),
            "place" to listOf("Save to Photos", "Print", "Scan code"),
        )) {
            compose.runOnIdle { scene.value = screen }
            compose.waitForIdle()
            injectInsets()
            for (action in actions) {
                val node = compose.onNodeWithText(action)
                if (screen != "ringing" && screen != "recovery") node.revealed()
                node.assertIsDisplayed()
                val bounds = node.fetchSemanticsNode().boundsInWindow
                val root = compose.onRoot().fetchSemanticsNode().boundsInWindow
                assertTrue("$screen/$action overlaps left cutout: $bounds", bounds.left >= 219f)
                assertTrue("$screen/$action overlaps status bar: $bounds", bounds.top >= 79f)
                assertTrue("$screen/$action overlaps side navigation: $bounds", bounds.right <= root.right - 139f)
                assertTrue("$screen/$action overlaps bottom navigation: $bounds", bounds.bottom <= root.bottom - 99f)
            }
        }
    }

    @Test fun appNavigationConsumesSafeInsetsOnceAcrossDestinations() {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent { InsetsAppFixture() }
        injectInsets()
        safe(compose.onNodeWithContentDescription("Settings"), "Settings")
        safe(compose.onNodeWithContentDescription("Edit alarm"), "Edit alarm")
        compose.onNodeWithContentDescription("Edit alarm").performClick()
        injectInsets()
        safe(compose.onNodeWithContentDescription("Back"), "Wake time back")
        val backLeft =
            compose
                .onNodeWithContentDescription("Back")
                .fetchSemanticsNode()
                .boundsInWindow.left
        assertTrue("Nested bars must not pad the cutout twice", backLeft < 350f)
        safe(compose.onNodeWithText("Continue").revealed(), "Continue")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Settings").performClick()
        injectInsets()
        compose.onNodeWithText("Account").revealed()
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        safe(compose.onNodeWithText("Account"), "Account")
        compose.onNodeWithText("Account").performClick()
        injectInsets()
        safe(compose.onNodeWithText("Sign in").revealed(), "Sign in")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Check-in").revealed().performClick()
        injectInsets()
        safe(compose.onNodeWithText("I have a service").revealed(), "Check-in")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Alarm setup").revealed().performClick()
        injectInsets()
        safe(compose.onNodeWithText("Allow alarm screen").revealed(), "Alarm setup")
    }

    @Composable
    private fun StandaloneScene(
        scene: String,
        draft: PlaceDraft,
    ) {
        CurfewTheme {
            Surface {
                when (scene) {
                    "ringing" -> {
                        AlarmRingingScreen("07:00", "Bathroom", "Scan code", {}, {})
                    }

                    "recovery" -> {
                        AlarmRecoveryScreen("Bathroom", false, false, null, {}, {}, {}, {}, {})
                    }

                    "scanner" -> {
                        PlaceScanScreen("Bathroom", {}, {})
                    }

                    "welcome" -> {
                        CurfewWelcomeScreen({}, motionEnabled = false)
                    }

                    "load-error" -> {
                        FirstUseLoadErrorScreen({})
                    }

                    else -> {
                        PlaceCodeScreen(
                            placeName = draft.enrollment.label,
                            code =
                                studio.hypertext.curfew.checkin.PlaceCodeImage
                                    .create(draft.payload, 600),
                            error = null,
                            onSave = { true },
                            onPrint = {},
                            onScan = {},
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun InsetsAppFixture() {
        CurfewTheme {
            CurfewAppFixture(
                readiness =
                    studio.hypertext.curfew.readiness.AlarmReadiness(
                        false,
                        setOf(studio.hypertext.curfew.readiness.ReadinessAction.GRANT_FULL_SCREEN_ACCESS),
                        emptySet(),
                        studio.hypertext.curfew.readiness.AlarmPresentation.FULL_SCREEN,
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
                onSaveCallback = { _, _, _ -> "unused" },
                sunriseAlarm = null,
                callbackId = null,
                conditionLabel = null,
                alarmBusy = false,
                alarmError = null,
                onSaveAlarm = {},
                onToggleAlarm = {},
            )
        }
    }

    @Test fun alarmBackgroundStillDrawsBehindSystemInsets() {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            CurfewTheme(darkTheme = false) {
                AlarmRingingScreen("07:00", "Bathroom", "Scan code", {}, {})
            }
        }
        injectInsets()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val surface =
            studio.hypertext.curfew.ui.theme.CurfewLightColorScheme.surface
                .toArgb()
        org.junit.Assert
            .assertEquals("Safe controls must not inset the background", surface, image.getPixel(2, image.height / 2))
        org.junit.Assert.assertEquals(
            "Background must extend under side navigation",
            surface,
            image.getPixel(
                image.width - 3,
                image.height / 2,
            ),
        )
    }

    private fun injectInsets() {
        compose.waitForIdle()
        compose.runOnUiThread {
            val content = compose.activity.findViewById<ViewGroup>(android.R.id.content)
            val insets =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 80, 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 140, 100))
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(220, 0, 0, 0))
                    .build()
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
        }
        compose.waitForIdle()
    }

    private fun safe(
        node: SemanticsNodeInteraction,
        label: String,
    ) {
        node.assertIsDisplayed()
        val bounds = node.fetchSemanticsNode().boundsInWindow
        val root = compose.onRoot().fetchSemanticsNode().boundsInWindow
        assertTrue("$label overlaps cutout/status: $bounds", bounds.left >= 219f && bounds.top >= 79f)
        assertTrue(
            "$label overlaps navigation: $bounds",
            bounds.right <= root.right - 139f && bounds.bottom <= root.bottom - 99f,
        )
    }
}
