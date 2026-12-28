package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalTime
import java.time.format.DateTimeFormatter

/** Upper font-size ceiling in sp when auto-fitting the hero wake time inside [DailyAlarmTime]. */
private const val ALARM_TIME_MAX_FONT_SP = 100f

/** Lower font-size floor in sp when binary-searching the largest single-line wake time fit. */
private const val ALARM_TIME_MIN_FONT_SP = 8f

/** Binary search iteration count for fitting [DailyAlarmTime] to container width. */
private const val ALARM_TIME_FIT_ITERATIONS = 10

/** Extra pixel safety buffer prevented right-edge glyph clipping during wake-time measurement. */
private const val MEASURED_TEXT_PADDING_PX = 2

/** Tight display tracking keeping multi-digit wake times visually cohesive. */
private val AlarmTimeLetterSpacing = (-1).sp

/** Minimum numeric-to-AM/PM font ratio before moving the period marker onto its own line. */
private const val PERIOD_INLINE_MIN_SCALE = 2.5f

/**
 * Renders the main wake time using the supplied clock format and font-size limit. It changes
 * presentation without changing the schedule.
 */
@Composable
internal fun DailyAlarmTime(
    time: LocalTime,
    modifier: Modifier = Modifier,
    maxFontSize: Float = ALARM_TIME_MAX_FONT_SP,
) {
    val use24Hour = rememberUse24HourFormat()
    val locale = rememberAppLocale()
    val numeric = time.toJavaLocalTime().format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm", locale))
    val period = if (use24Hour) null else time.toJavaLocalTime().format(DateTimeFormatter.ofPattern("a", locale))
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val numericStyle =
        MaterialTheme.typography.displayLarge.copy(
            fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
            letterSpacing = AlarmTimeLetterSpacing,
            fontFeatureSettings = "tnum",
        )
    val periodStyle = MaterialTheme.typography.titleMedium
    BoxWithConstraints(modifier) {
        val periodWidth = period?.let { measurer.measure(it, periodStyle).size.width + MEASURED_TEXT_PADDING_PX }
        // Keep the time dominant before choosing a shared AM/PM baseline.
        val minimumInlineTime =
            measurer
                .measure(
                    numeric,
                    numericStyle.copy(fontSize = (periodStyle.fontSize.value * PERIOD_INLINE_MIN_SCALE).sp),
                    maxLines = 1,
                ).size.width + MEASURED_TEXT_PADDING_PX
        val inlineGapPx = with(density) { CurfewSpacing.Tight.toPx() }
        val inlinePeriod = periodWidth != null && minimumInlineTime + periodWidth + inlineGapPx <= constraints.maxWidth
        val available =
            constraints.maxWidth - MEASURED_TEXT_PADDING_PX.toFloat() -
                if (inlinePeriod) {
                    requireNotNull(periodWidth) + inlineGapPx
                } else {
                    0f
                }
        var low = ALARM_TIME_MIN_FONT_SP
        var high = maxFontSize
        repeat(ALARM_TIME_FIT_ITERATIONS) {
            val candidate = (low + high) / 2f
            val width = measurer.measure(numeric, numericStyle.copy(fontSize = candidate.sp), maxLines = 1).size.width
            if (width <= available) low = candidate else high = candidate
        }
        val fittedStyle = numericStyle.copy(fontSize = low.sp, lineHeight = low.sp)
        if (inlinePeriod) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                verticalAlignment = androidx.compose.ui.Alignment.Bottom,
            ) {
                val numericWidth =
                    measurer.measure(numeric, fittedStyle, maxLines = 1).size.width + MEASURED_TEXT_PADDING_PX
                Text(
                    numeric,
                    style = fittedStyle,
                    maxLines = 1,
                    modifier = Modifier.width(with(density) { numericWidth.toDp() }).alignByBaseline(),
                )
                Text(
                    requireNotNull(period),
                    style = periodStyle,
                    modifier =
                        Modifier
                            .width(
                                with(density) {
                                    requireNotNull(periodWidth).toDp()
                                },
                            ).alignByBaseline(),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
                Text(numeric, style = fittedStyle, maxLines = 1, modifier = Modifier.fillMaxWidth())
                if (period != null) Text(period, style = periodStyle, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
