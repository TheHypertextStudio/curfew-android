package studio.hypertext.curfew.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.core.content.ContextCompat
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.checkin.PlaceCheckIn
import studio.hypertext.curfew.checkin.PlaceDraft
import studio.hypertext.curfew.ui.theme.CurfewTheme

/** Render-only fixtures: no enrollment is persisted and none of these codes can release an alarm. */
class PlaceCheckInCaptureInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun capturePlaces() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        org.junit.Assume.assumeTrue(
            "Run through the owned native matrix driver",
            InstrumentationRegistry.getArguments().getString("curfew.place.capture") == "true",
        )
        org.junit.Assert.assertEquals(
            "The driver must deny camera access before starting instrumentation",
            PackageManager.PERMISSION_DENIED,
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA),
        )
        val draft = PlaceCheckIn.create("Bathroom")
        var scene by mutableStateOf("place-intro")
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent { PlaceScene(scene, draft) }
        for (next in listOf("place-intro", "place-code", "place-ready", "place-error", "place-camera-denied")) {
            compose.runOnIdle { scene = next }
            val expected =
                when (next) {
                    "place-intro" -> "Make my code"
                    "place-ready" -> "Ready for your alarm"
                    "place-camera-denied" -> "Allow camera"
                    else -> "Save to Photos"
                }
            compose.waitUntil(5_000) { compose.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() }
            if (next ==
                "place-code"
            ) {
                compose.onNodeWithContentDescription("Your Bathroom check-in code").assertDoesNotExist()
            }
            compose.waitForIdle()
            if (next == "place-code" &&
                context.resources.configuration.screenWidthDp / context.resources.configuration.fontScale >= 640
            ) {
                compose.onNodeWithText("Save to Photos").assertIsDisplayed()
                compose.onNodeWithText("Print").assertIsDisplayed()
                compose.onNodeWithText("Scan code").assertIsDisplayed()
            }
            if (next == "place-error") {
                compose
                    .onNodeWithText("Couldn't open printing. Save it to Photos instead.")
                    .assertIsDisplayed()
                compose.onNodeWithText("Save to Photos").assertIsDisplayed()
            }
            val file = context.cacheDir.resolve("responsive-$next.png")
            Thread.sleep(150) // Allow the submitted frame to reach the system screenshot.
            file.outputStream().use {
                instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Composable
    private fun PlaceScene(
        scene: String,
        draft: PlaceDraft,
    ) {
        CurfewTheme {
            Surface {
                when (scene) {
                    "place-camera-denied" -> {
                        PlaceScanScreen("Bathroom", {}, {})
                    }

                    "place-code", "place-error" -> {
                        PlaceCodeScreen(
                            placeName = draft.enrollment.label,
                            code =
                                studio.hypertext.curfew.checkin.PlaceCodeImage
                                    .create(draft.payload, 600),
                            error =
                                "Couldn't open printing. Save it to Photos instead.".takeIf {
                                    scene == "place-error"
                                },
                            onSave = { true },
                            onPrint = {},
                            onScan = {},
                        )
                    }

                    else -> {
                        PlaceCheckInSetup(
                            draft = null,
                            enrollment = draft.enrollment.takeIf { scene == "place-ready" },
                            busy = false,
                            error = null,
                            onMakeCode = {},
                            onFinishCode = {},
                            onReplace = {},
                            onRemove = {},
                            onAdvanced = {},
                            onDone = {},
                            onUseForAlarm = null,
                            cameraReady = true,
                        )
                    }
                }
            }
        }
    }
}
