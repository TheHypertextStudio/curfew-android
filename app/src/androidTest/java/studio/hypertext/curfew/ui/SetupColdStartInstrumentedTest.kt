package studio.hypertext.curfew.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.bottom
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.height
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.top
import androidx.compose.ui.test.width
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.MainActivity
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.callback.CallbackConfigurationRepository
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.FirstUsePreferences
import studio.hypertext.curfew.platform.SunriseScheduler
import kotlin.time.Clock

/**
 * Exercises real Activity startup on isolated setup journals, including the Welcome screen and
 * a document result delivered after recreation.
 */
class SetupColdStartInstrumentedTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val journals = SetupJournalFixture(InstrumentationRegistry.getInstrumentation().targetContext)

    @Before fun isolateJournals(): Unit = runBlocking { journals.isolate() }

    @After fun restoreJournals(): Unit = runBlocking { journals.restore() }

    @Test fun aFreshLaunchWaitsForSetupBeforeChoosingTheFirstScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Get started").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Get started").assertIsDisplayed()
        }
    }

    @Test fun exportRetainsItsIdentityAcrossRecreation(): Unit =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val preferences = CurfewPreferences(context)
            val configurations = CallbackConfigurationRepository(context)
            val firstUse = FirstUsePreferences(context)
            firstUse.chooseContinue()
            firstUse.clearDraft()
            val connection = configurations.save("Export check-in", "https://export.example.test/wake", null)
            preferences.selectCallback(connection.callbackId)
            SunriseScheduler(context).save(
                SunriseSchedule(
                    "export-fixture",
                    LocalTime(7, 0),
                    null,
                    DayOfWeek.entries.toSet(),
                    false,
                    connection.callbackId,
                ),
            )
            val uri = createExportDocument(context)
            // ActivityScenario cannot recreate a stopped owner behind DocumentsUI.
            // Intercept the picker launch, then deliver its result through Android's registry.
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val monitor = interceptDocumentPicker(instrumentation)
            try {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithContentDescription("Settings").fetchSemanticsNodes().isNotEmpty()
                    }
                    compose.onNodeWithContentDescription("Settings").performClick()
                    compose.onNodeWithText("Check-in").performClick()
                    val primaryColor = actionColor("Save setup file")
                    compose.onNodeWithText("Save setup file").performScrollTo().performClick()
                    compose.waitUntil(5_000) { monitor.hits > 0 }
                    val requestCode = launchedRequestCode(scenario)
                    scenario.recreate()
                    scenario.onActivity { activity ->
                        activity.activityResultRegistry
                            .dispatchResult(
                                requestCode,
                                Activity.RESULT_OK,
                                Intent().setData(uri),
                            )
                    }
                    compose.waitUntil(5_000) { documentContains(context, uri, connection.callbackId) }
                    compose.onNodeWithText("Connected").assertDoesNotExist()
                    assertEquals(primaryColor, actionColor("Test connection"))
                    scenario.recreate()
                    compose.waitUntil(5_000) {
                        compose.onAllNodesWithText("Test connection").fetchSemanticsNodes().isNotEmpty()
                    }
                    assertEquals(primaryColor, actionColor("Test connection"))
                }
            } finally {
                instrumentation.removeMonitor(monitor)
                context.contentResolver.delete(uri, null, null)
                configurations.delete(connection.callbackId)
            }
        }

    private fun createExportDocument(context: Context): Uri =
        requireNotNull(
            context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "curfew-export-test.json")
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                },
            ),
        )

    private fun interceptDocumentPicker(instrumentation: Instrumentation): Instrumentation.ActivityMonitor =
        instrumentation
            .addMonitor(
                IntentFilter(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addDataType("application/json")
                },
                null,
                true,
            )

    private fun actionColor(text: String): Color {
        val action =
            compose
                .onNodeWithText(text)
                .performScrollTo()
                .captureToImage()
                .toPixelMap()
        return action[action.width / 2, 8]
    }

    private fun launchedRequestCode(scenario: ActivityScenario<MainActivity>): Int {
        var requestCode = 0
        scenario.onActivity { activity ->
            val saved = Bundle()
            activity.activityResultRegistry.onSaveInstanceState(saved)
            val launched =
                requireNotNull(saved.getStringArrayList("KEY_COMPONENT_ACTIVITY_LAUNCHED_KEYS")).single()
            val keys = requireNotNull(saved.getStringArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_KEYS"))
            requestCode =
                requireNotNull(saved.getIntegerArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_RCS"))[
                    keys
                        .indexOf(launched),
                ]
        }
        return requestCode
    }

    private fun documentContains(
        context: Context,
        uri: Uri,
        text: String,
    ): Boolean =
        runCatching {
            context.contentResolver
                .openInputStream(uri)
                ?.bufferedReader()
                ?.use { it.readText().contains(text) } ==
                true
        }.getOrDefault(false)

    @Test fun keyboardKeepsBackAndTheServiceAddressVisible(): Unit =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val firstUse = FirstUsePreferences(context)
            firstUse.chooseContinue()
            firstUse.clearDraft()
            SunriseScheduler(context).save(
                SunriseSchedule(
                    "keyboard-fixture",
                    LocalTime(7, 0),
                    null,
                    DayOfWeek.entries.toSet(),
                    false,
                    "missing-keyboard-fixture",
                ),
            )
            CurfewPreferences(context).selectCallback("missing-keyboard-fixture")
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithContentDescription("Settings").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithContentDescription("Settings").performClick()
                compose.onNodeWithText("Check-in").revealed().performClick()
                compose.onNodeWithText("Advanced integration").revealed().performClick()
                compose.onNodeWithText("I have a service").revealed().performClick()
                compose
                    .onNodeWithText("Service address")
                    .performScrollTo()
                    .performClick()
                    .performTextInput("https://wake.example.test/check-in")
                compose.waitUntil(5_000) { keyboardVisible(scenario) }
                compose.onNodeWithContentDescription("Back").assertIsDisplayed()
                val back = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
                assertTrue("The keyboard must not pan Back above the screen", back.top >= 0f)
                compose.onNodeWithText("Service address").assertIsDisplayed()
                val input = compose.onNode(hasSetTextAction() and hasText("Service address")).getUnclippedBoundsInRoot()
                val density = context.resources.displayMetrics.density
                val imeTop = imeTop(scenario, density)
                assertTrue(
                    "The complete address field must stay below Back",
                    input.top.value >= back.bottom / density,
                )
                assertTrue("The complete address field must stay above the keyboard", input.bottom.value <= imeTop)
            }
            FirstUsePreferences(context).chooseContinue()
            FirstUsePreferences(context).clearDraft()
        }

    private fun keyboardVisible(scenario: ActivityScenario<MainActivity>): Boolean {
        var keyboardVisible = false
        scenario.onActivity { activity ->
            val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)
            keyboardVisible = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true &&
                insets.getInsets(WindowInsetsCompat.Type.ime()).bottom > 0
        }
        return keyboardVisible
    }

    private fun imeTop(
        scenario: ActivityScenario<MainActivity>,
        density: Float,
    ): Float {
        var imeTop = 0f
        scenario.onActivity { activity ->
            val bottom =
                requireNotNull(ViewCompat.getRootWindowInsets(activity.window.decorView))
                    .getInsets(WindowInsetsCompat.Type.ime())
                    .bottom
            imeTop = (activity.window.decorView.height - bottom) / density
        }
        return imeTop
    }

    @Test fun verifiedDraftStartsAtPermissionsInsteadOfConnectionSetup(): Unit =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val preferences = CurfewPreferences(context)
            val firstUse = FirstUsePreferences(context)
            val configurations = CallbackConfigurationRepository(context)
            val connection = configurations.save("Cold-start check-in", "https://coldstart.example.test/wake", null)
            preferences.selectCallback(connection.callbackId)
            preferences.markCallbackVerifiedIfSelected(connection.callbackId)
            preferences.setTestSoundConfirmed(false)
            firstUse
                .saveDraft(
                    AlarmSetupDraft(
                        "cold-start",
                        LocalTime(7, 0),
                        Clock.System
                            .now()
                            .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
                            .date
                            .plus(1, DateTimeUnit.DAY),
                        emptySet(),
                    ),
                )
            try {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty()
                    }
                    compose.onNodeWithText("Connection details").assertDoesNotExist()
                    compose.onNodeWithText("I have a service").assertDoesNotExist()
                    compose.onNodeWithText("Alarm setup").assertExists()
                    scenario.recreate()
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithText("Alarm setup").fetchSemanticsNodes().isNotEmpty()
                    }
                    compose.onNodeWithText("Alarm setup").assertExists()
                    compose.onNodeWithText("Connection details").assertDoesNotExist()
                    compose.onNodeWithText("I have a service").assertDoesNotExist()
                }
            } finally {
                firstUse.chooseContinue()
                firstUse.clearDraft()
                configurations.delete(connection.callbackId)
            }
        }
}
