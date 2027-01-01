package studio.hypertext.curfew.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseOccurrence
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.ui.theme.CurfewTheme
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

/** Renders [content] in a window of [size], or in the device's own window when null. */
@Composable
private fun InWindow(
    size: DpSize?,
    content: @Composable () -> Unit,
) {
    if (size == null) {
        content()
    } else {
        DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size), content)
    }
}

class SunriseDailyLayoutInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val scale = mutableFloatStateOf(1f)
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val locale = context.resources.configuration.locales[0]
    private val wakeTime = LocalTime(7, 0)

    private fun show(
        fontScale: Float,
        nextDate: LocalDate? = null,
        onceDate: LocalDate? = null,
        width: Int = 320,
        height: Int? = null,
        canArm: Boolean = true,
        occurrenceAt: Instant? = null,
        rail: Boolean = false,
        window: DpSize? = null,
    ) {
        scale.floatValue = fontScale
        compose.setContent {
            InWindow(window) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, scale.floatValue),
                    LocalCurfewHasNavigationRail provides rail,
                ) {
                    CurfewTheme(dynamicColor = false) {
                        val bounded = height?.let { Modifier.height(it.dp) } ?: Modifier.fillMaxHeight()
                        Box(Modifier.testTag("daily-fixture").width(width.dp).then(bounded)) {
                            SunriseDailyScreen(
                                alarm =
                                    SavedSunriseAlarm(
                                        SunriseSchedule(
                                            "layout-alarm",
                                            wakeTime,
                                            onceDate,
                                            if (onceDate ==
                                                null
                                            ) {
                                                DayOfWeek.entries.take(5).toSet()
                                            } else {
                                                emptySet()
                                            },
                                            true,
                                            "check-in",
                                        ),
                                        nextDate?.let {
                                            SunriseOccurrence(
                                                "layout-occurrence",
                                                it,
                                                occurrenceAt
                                                    ?: it.atTime(wakeTime).toInstant(
                                                        TimeZoneContext.System.currentTimeZone(),
                                                        TransitionHandler.USE_OFFSET_BEFORE,
                                                    ),
                                            )
                                        },
                                    ),
                                conditionLabel = "Morning check-in",
                                conditionVerified = true,
                                canArm = canArm,
                                busy = false,
                                error = null,
                                onEdit = {},
                                onCheckIn = {},
                                onSetup = {},
                                onToggle = {},
                            )
                        }
                    }
                }
            }
        }
    }

    @Test fun sidewaysPhoneShowsTheRepeatDaysWithoutScrolling() {
        // A 914x411 phone, less its top bar and bottom bar.
        show(1f, width = 914, window = DpSize(914.dp, 283.dp))
        // Bounds are clipped to what is on screen, so a hidden row is shorter than its layout.
        val day = weekday(DayOfWeek.MONDAY).fetchSemanticsNode()
        assertTrue(
            "The repeat days must be fully on screen: ${day.boundsInRoot} of ${day.size}",
            day.boundsInRoot.height >= day.size.height - 1,
        )
    }

    @Test fun editableTimeExposesTheActualOccurrenceWithoutAnotherVisibleDateLabel() {
        val date =
            Clock.System
                .now()
                .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
                .date
                .plus(3, DateTimeUnit.DAY)
        val actualTime = LocalTime(8, 15)
        show(
            1f,
            nextDate = date,
            occurrenceAt =
                date.atTime(actualTime).toInstant(
                    TimeZoneContext.System.currentTimeZone(),
                    TransitionHandler.USE_OFFSET_BEFORE,
                ),
        )
        val formattedDate =
            date.toJavaLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        compose.onNodeWithContentDescription("Edit alarm").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                "$formattedDate, ${timeLabel(actualTime, DateFormat.is24HourFormat(context), locale)}",
            ),
        )
        compose.onNodeWithText(formattedDate).assertDoesNotExist()
    }

    @Test fun besideTheRailTheAlarmFillsThePaneWithTheCheckInAlongTheBottom() {
        show(1f, width = 320, height = 560, rail = true)
        val pane = compose.onNodeWithTag("daily-fixture").fetchSemanticsNode().boundsInRoot
        val time = compose.onNodeWithContentDescription("Edit alarm").fetchSemanticsNode().boundsInRoot
        val checkIn = compose.onNodeWithText("Morning check-in").fetchSemanticsNode().boundsInRoot
        val toggle = compose.onNodeWithContentDescription("Alarm").fetchSemanticsNode().boundsInRoot
        assertTrue("The switch sits above the time", toggle.bottom <= time.top)
        assertTrue("The check-in sits in the bottom quarter: $checkIn in $pane", checkIn.top > pane.height * 0.75f)
    }

    @Test fun enabledAlarmReportsAttentionWhenReadinessIsLost() {
        show(1f, width = 390, canArm = false)
        compose.onNodeWithText("Needs attention").assertExists()
        compose.onNodeWithText("Alarm on").assertDoesNotExist()
        compose.onNodeWithText("Finish setup").assertExists()
    }

    @Test fun ordinaryAlarmDoesNotSpendARowRepeatingItsSwitchState() {
        show(1f, width = 390)
        compose.onNodeWithText("Alarm on").assertDoesNotExist()
        val toggle = compose.onNodeWithContentDescription("Alarm").fetchSemanticsNode().boundsInRoot
        val numeric =
            wakeTime
                .toJavaLocalTime()
                .format(
                    DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", locale),
                )
        val time = compose.onNodeWithText(numeric, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("The switch belongs beside the time", toggle.center.y in time.top..time.bottom)
        val checkIn = compose.onNodeWithText("Morning check-in").fetchSemanticsNode().boundsInRoot
        val fixtureTop =
            compose
                .onNodeWithTag("daily-fixture")
                .fetchSemanticsNode()
                .boundsInRoot.top
        val heightDp = (checkIn.bottom - fixtureTop) / context.resources.displayMetrics.density
        assertTrue(
            "The ordinary alarm and check-in must fit within 280dp: height=$heightDp time=$time checkIn=$checkIn fixtureTop=$fixtureTop",
            heightDp <= 280f,
        )
    }

    @Test fun ordinaryPhoneGivesTheWakeTimeVisualPriority() {
        show(1f, width = 390)
        val numeric =
            wakeTime
                .toJavaLocalTime()
                .format(
                    DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", locale),
                )
        val time = compose.onNodeWithText(numeric, useUnmergedTree = true).textLayout()
        val status = weekday(DayOfWeek.MONDAY).textLayout()
        assertTrue(
            "The chosen time must lead the single-alarm screen",
            time.layoutInput.style.fontSize.value >= 5f * status.layoutInput.style.fontSize.value,
        )
    }

    @Test fun enlargedTextKeepsTheDailyGroupAtTheTop() {
        show(2f)
        val start = compose.onNodeWithContentDescription("Edit alarm").fetchSemanticsNode().boundsInRoot
        val density = context.resources.displayMetrics.density
        assertTrue(
            "Enlarged text must start near the top instead of centering a long task",
            start.top -
                compose
                    .onNodeWithTag("daily-fixture")
                    .fetchSemanticsNode()
                    .boundsInRoot.top <= 40f * density,
        )
    }

    @Test fun shortPhoneKeepsTheDailyGroupAtTheTop() {
        show(1f, width = 390, height = 360)
        val start = compose.onNodeWithContentDescription("Edit alarm").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "The editable time must fit within the initial 56dp of the short task: $start",
            start.top -
                compose
                    .onNodeWithTag("daily-fixture")
                    .fetchSemanticsNode()
                    .boundsInRoot.top <=
                56f * context.resources.displayMetrics.density,
        )
    }

    @Test fun weekdaysRemainSeparatedAtNarrowWidthAndLargeText() {
        show(2f)
        val markers = DayOfWeek.entries.map(::markerBounds)
        markers.zipWithNext().forEach { (left, right) ->
            assertTrue("Weekday markers must have a visible gap: $left / $right", right.left - left.right >= 1f)
        }
        DayOfWeek.entries.forEach { day ->
            val layout = weekday(day).textLayout()
            assertFalse(
                "The weekday label must not clip: day=$day marker=${markerBounds(day)} ${layout.diagnostics()}",
                layout.hasVisualOverflow,
            )
        }
    }

    @Test fun scaledNarrowWindowKeepsEveryWeekdayReadable() {
        show(2f, width = 240)
        DayOfWeek.entries.forEach { day ->
            assertFalse(
                "The weekday must remain readable in a narrow scaled window: $day",
                weekday(day).textLayout().hasVisualOverflow,
            )
        }
    }

    @Test fun scaledNarrowCheckInDoesNotSplitItsFirstWord() {
        show(2f, width = 240)
        val layout = compose.onNodeWithText("Morning check-in", useUnmergedTree = true).textLayout()
        assertEquals(
            "A decorative icon must not squeeze Morning onto two lines",
            layout.getLineForOffset(0),
            layout.getLineForOffset(6),
        )
    }

    @Test fun weekdayMarkersGrowWithLargeText() {
        show(1f)
        val normalHeight = markerBounds(DayOfWeek.MONDAY).height
        compose.runOnIdle { scale.floatValue = 2f }
        compose.waitForIdle()
        val largeHeight = markerBounds(DayOfWeek.MONDAY).height
        assertTrue(
            "The marker must grow around the larger label: $normalHeight -> $largeHeight",
            largeHeight > normalHeight,
        )
    }

    @Test fun numericTimeKeepsHierarchyWithoutClippingAtLargeText() {
        show(2f)
        val twentyFour = DateFormat.is24HourFormat(context)
        val numeric =
            wakeTime
                .toJavaLocalTime()
                .format(DateTimeFormatter.ofPattern(if (twentyFour) "HH:mm" else "h:mm", locale))
        val numericLayout = compose.onNodeWithText(numeric, useUnmergedTree = true).textLayout()
        val statusLayout = weekday(DayOfWeek.MONDAY).textLayout()
        assertFalse("The numeric time must not clip: ${numericLayout.diagnostics()}", numericLayout.hasVisualOverflow)
        assertTrue(
            "The time must remain larger than a day label",
            numericLayout.layoutInput.style.fontSize.value >= statusLayout.layoutInput.style.fontSize.value * 1.5f,
        )
        if (!twentyFour) {
            val period = wakeTime.toJavaLocalTime().format(DateTimeFormatter.ofPattern("a", locale))
            val periodLayout = compose.onNodeWithText(period, useUnmergedTree = true).textLayout()
            assertFalse("The period must not clip: ${periodLayout.diagnostics()}", periodLayout.hasVisualOverflow)
            assertTrue(
                "The period must not compete with the numeric time",
                numericLayout.layoutInput.style.fontSize.value >= periodLayout.layoutInput.style.fontSize.value * 1.5f,
            )
        }
    }

    @Test fun weeklyAlarmDoesNotRepeatTodayBelowItsDays() {
        show(
            1f,
            Clock.System
                .now()
                .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
                .date,
        )
        compose.onNodeWithText("Today").assertDoesNotExist()
    }

    @Test fun weeklyAlarmDoesNotRepeatTomorrowBelowItsDays() {
        show(
            1f,
            Clock.System
                .now()
                .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
                .date
                .plus(1, DateTimeUnit.DAY),
        )
        compose.onNodeWithText("Tomorrow").assertDoesNotExist()
    }

    @Test fun narrowTimeKeepsPeriodInlineWhenItFits() {
        if (DateFormat.is24HourFormat(context)) return
        show(1f)
        val numeric =
            compose.onNodeWithText(
                wakeTime.toJavaLocalTime().format(DateTimeFormatter.ofPattern("h:mm", locale)),
                useUnmergedTree = true,
            )
        val period =
            compose.onNodeWithText(
                wakeTime.toJavaLocalTime().format(DateTimeFormatter.ofPattern("a", locale)),
                useUnmergedTree = true,
            )
        val numericBaseline = numeric.fetchSemanticsNode().boundsInRoot.top + numeric.textLayout().firstBaseline
        val periodBaseline = period.fetchSemanticsNode().boundsInRoot.top + period.textLayout().firstBaseline
        assertEquals("AM/PM must share the time baseline when it fits", numericBaseline, periodBaseline, 1f)
    }

    @Test fun oneNightAlarmRetainsItsChosenDate() {
        val date =
            Clock.System
                .now()
                .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
                .date
                .plus(3, DateTimeUnit.DAY)
        show(1f, nextDate = date, onceDate = date)
        compose
            .onNodeWithText(
                date.toJavaLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)),
            ).assertExists()
    }

    @Test fun scheduleAndCheckInStayVisuallyGrouped() {
        show(
            1f,
            Clock.System
                .now()
                .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
                .date,
        )
        val dayBottom = markerBounds(DayOfWeek.MONDAY).bottom
        val checkInTop =
            compose
                .onNodeWithText("Morning check-in")
                .fetchSemanticsNode()
                .boundsInRoot.top
        val density = context.resources.displayMetrics.density
        assertTrue("The check-in must stay within 72dp of the repeat days", checkInTop - dayBottom <= 72f * density)
    }

    @Test fun timeFormattingPreservesClockPreferenceAndLocalizedPeriod() {
        val twentyFour = DateFormat.is24HourFormat(context)
        val skeleton = if (twentyFour) "Hm" else "hm"
        for (testLocale in listOf(Locale.US, Locale.GERMANY, Locale.JAPAN)) {
            for (time in listOf(LocalTime(0, 0), LocalTime(12, 0), LocalTime(23, 5))) {
                val pattern = DateFormat.getBestDateTimePattern(testLocale, skeleton)
                val expected =
                    time
                        .toJavaLocalTime()
                        .format(DateTimeFormatter.ofPattern(pattern, testLocale))
                        .replace('\u202F', '\u00A0')
                assertEquals(expected, timeLabel(time, twentyFour, testLocale))
            }
        }
    }

    private fun weekday(day: DayOfWeek): SemanticsNodeInteraction =
        compose.onNodeWithContentDescription(
            "${day.toJavaDayOfWeek().getDisplayName(TextStyle.FULL, locale)}, ${if (day.isoDayNumber <= 5) "selected" else "not selected"}",
            useUnmergedTree = true,
        )

    private fun markerBounds(day: DayOfWeek): Rect =
        requireNotNull(weekday(day).fetchSemanticsNode().layoutInfo.parentInfo).coordinates.boundsInRoot()

    private fun TextLayoutResult.diagnostics(): String =
        buildString {
            append("text=${layoutInput.text.text} widthOverflow=$didOverflowWidth heightOverflow=$didOverflowHeight ")
            append("constraints=${layoutInput.constraints} size=$size fontSize=${layoutInput.style.fontSize} ")
            append(
                "lineHeight=${layoutInput.style.lineHeight} density=${layoutInput.density.density} fontScale=${layoutInput.density.fontScale} ",
            )
            append("lineCount=$lineCount maxLines=${layoutInput.maxLines} softWrap=${layoutInput.softWrap}")
            for (line in 0 until lineCount) {
                append(
                    " line$line(left=${getLineLeft(
                        line,
                    )},right=${getLineRight(
                        line,
                    )},top=${getLineTop(line)},bottom=${getLineBottom(line)},ellipsized=${isLineEllipsized(line)})",
                )
            }
        }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }
}
