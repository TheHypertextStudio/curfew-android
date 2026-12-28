package studio.hypertext.curfew.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import org.junit.Rule
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseOccurrence
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.ui.theme.CurfewTheme
import java.time.format.DateTimeFormatter
import kotlin.time.Instant

/**
 * Shared Compose rule, fixtures, and picker helpers for the Sunrise schedule editor
 * instrumented tests. Each subclass owns one behavior area so no test file grows past the
 * 500-line source limit.
 */
abstract class SunriseEditorTestBase {
    @get:Rule
    val compose = createComposeRule()
    protected val schedule =
        SunriseSchedule(
            "sunrise-1",
            LocalTime(7, 0),
            null,
            DayOfWeek.entries.toSet(),
            true,
            "condition-1",
        )
    protected val alarm =
        SavedSunriseAlarm(
            schedule,
            SunriseOccurrence(
                "morning-1",
                LocalDate(2026, 10, 20),
                Instant.parse("2026-10-20T14:00:00Z"),
            ),
        )

    protected fun timeControl(time: LocalTime): SemanticsNodeInteraction {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val locale = context.resources.configuration.locales[0]
        val numeric =
            time.toJavaLocalTime().format(
                DateTimeFormatter.ofPattern(
                    if (android.text.format.DateFormat
                            .is24HourFormat(context)
                    ) {
                        "HH:mm"
                    } else {
                        "h:mm"
                    },
                    locale,
                ),
            )
        return compose.onNode(hasContentDescription("Wake $numeric", substring = true) and hasClickAction())
    }

    @Composable
    protected fun EditorFixture(content: @Composable () -> Unit) {
        val activity = LocalActivity.current
        SideEffect {
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = true
                    isAppearanceLightNavigationBars = true
                }
            }
        }
        CurfewTheme(darkTheme = false, dynamicColor = false) {
            Surface(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().systemBarsPadding()) { content() }
            }
        }
    }

    protected fun saveEditor() {
        compose.onNodeWithText("Save alarm").revealed()
        awaitEditorWindow()
        compose
            .onNodeWithText("Save alarm")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
    }

    protected fun awaitEditorWindow() {
        // Dialog semantics can disappear before the platform window and IME finish
        // dismissing. Wait for the actual editor window before injecting one tap.
        compose.waitUntil(10_000) {
            var ready = false
            compose.runOnUiThread {
                val roots =
                    android.view.inspector.WindowInspector
                        .getGlobalWindowViews()
                        .filter { it.isAttachedToWindow && it.visibility == android.view.View.VISIBLE }
                ready = roots.singleOrNull()?.let { root ->
                    val insets =
                        androidx.core.view.ViewCompat
                            .getRootWindowInsets(root)
                    root.isLaidOut && !root.isLayoutRequested && !root.isInLayout &&
                        insets
                            ?.getInsets(
                                androidx.core.view.WindowInsetsCompat.Type
                                    .ime(),
                            )?.bottom == 0
                } == true
            }
            ready
        }
    }

    protected fun openDateInput() {
        if (compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty()) {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            compose.onNodeWithText("Type date").performClick()
        }
    }

    protected fun enterDate(date: LocalDate) {
        openDateInput()
        val locale =
            InstrumentationRegistry
                .getInstrumentation()
                .targetContext.resources.configuration.locales[0]
        val order =
            android.text.format.DateFormat
                .getBestDateTimePattern(locale, "yMd")
                .filter { it in "yMd" }
                .toList()
                .distinct()
        val digits =
            order.joinToString("") { part ->
                date.toJavaLocalDate().format(
                    DateTimeFormatter.ofPattern(
                        when (part) {
                            'y' -> "yyyy"
                            'M' -> "MM"
                            else -> "dd"
                        },
                        locale,
                    ),
                )
            }
        val input = compose.onAllNodes(hasSetTextAction())[0]
        focusPickerInput(input)
        input.performTextReplacement(digits)
    }

    protected fun focusPickerInput(input: SemanticsNodeInteraction) {
        input.performClick().assertIsFocused()
        // A text field can be ready in semantics before its IME moves the dialog, and API 36
        // can drop the initial showSoftInput while the dialog window focus settles.
        val ready = runCatching { awaitPickerIme(2_500) }.isSuccess
        if (!ready) {
            input.performClick().assertIsFocused()
            // CI emulators with a hardware keyboard never show the soft keyboard at all. The
            // tests type through semantics, so a settled window is enough to go on.
            if (runCatching { awaitPickerIme(5_000) }.isFailure) compose.waitForIdle()
        }
    }

    /**
     * Scrolls to [text] and asserts it is on screen, retrying while a dialog or the keyboard
     * finishes closing and the editor relays out under the scroll.
     */
    protected fun assertShownAfterScroll(text: String) {
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText(text).performScrollTo().assertIsDisplayed() }.isSuccess
        }
    }

    private fun awaitPickerIme(timeoutMillis: Long) {
        compose.waitUntil(timeoutMillis) {
            var ready = false
            compose.runOnUiThread {
                val focused =
                    android.view.inspector.WindowInspector
                        .getGlobalWindowViews()
                        .singleOrNull {
                            it.isAttachedToWindow && it.visibility == android.view.View.VISIBLE && it.hasWindowFocus()
                        }
                val insets = focused?.let(androidx.core.view.ViewCompat::getRootWindowInsets)
                ready = focused != null && focused.isLaidOut && !focused.isLayoutRequested && !focused.isInLayout &&
                    insets?.isVisible(
                        androidx.core.view.WindowInsetsCompat.Type
                            .ime(),
                    ) == true &&
                    insets
                        .getInsets(
                            androidx.core.view.WindowInsetsCompat.Type
                                .ime(),
                        ).bottom > 0
            }
            ready
        }
    }

    protected fun enterTime(
        hour: Int,
        minute: Int,
    ) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("alarm-hour").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithTag("time-input-mode").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithTag("alarm-hour").fetchSemanticsNodes().isEmpty()) {
            compose.onNodeWithTag("time-input-mode").performClick()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("alarm-hour").fetchSemanticsNodes().size == 1 &&
                compose.onAllNodesWithTag("alarm-minute").fetchSemanticsNodes().size == 1
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val use24Hour =
            android.text.format.DateFormat
                .is24HourFormat(context)
        val displayHour = if (use24Hour) hour else (hour % 12).takeIf { it != 0 } ?: 12
        val hourInput = compose.onNodeWithTag("alarm-hour")
        focusPickerInput(hourInput)
        hourInput.performTextReplacement(displayHour.toString())
        val minuteInput = compose.onNodeWithTag("alarm-minute")
        focusPickerInput(minuteInput)
        minuteInput.performTextReplacement(minute.toString().padStart(2, '0'))
        if (!use24Hour) {
            val label =
                LocalTime(hour, minute)
                    .toJavaLocalTime()
                    .format(DateTimeFormatter.ofPattern("a", context.resources.configuration.locales[0]))
            compose.onNode(hasText(label) and hasAnyAncestor(isDialog()), useUnmergedTree = true).performClick()
        }
    }

    protected fun confirmTime(
        hour: Int,
        minute: Int,
    ) {
        enterTime(hour, minute)
        compose.onNodeWithText("Done").performClick()
    }
}
