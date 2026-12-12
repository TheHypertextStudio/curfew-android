package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.ui.CurfewAlpha
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.circularBadge
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.rememberAppLocale
import java.time.DayOfWeek
import java.time.format.TextStyle

/** Number of hourly columns rendered across the 24-hour rhythm dot matrix. */
private const val DOT_MATRIX_HOUR_COLUMNS = 24

/** Number of stacked dot rows giving vertical visual weight to active hours. */
private const val DOT_MATRIX_ROWS = 5

/** Fraction of grid cell pitch used as the resting circle radius for matrix dots. */
private const val DOT_CELL_RADIUS_RATIO = 0.27f

/** Multiplier applied to middle rows of exact active hours so scheduled hours stand out. */
private const val EXACT_HOUR_DOT_SCALE = 1.28f

/** Opacity for inactive background hours inside the hero rhythm dot matrix. */
private const val BASE_DOT_ALPHA = 0.16f

/** Total height of the 24-hour hero rhythm dot matrix canvas. */
private val DotMatrixCanvasHeight = 68.dp

/** Minimum allowed dot radius in dp on narrow phone screens. */
private val DotRadiusMin = 2.2.dp

/** Maximum allowed dot radius in dp on expanded tablet hero cards. */
private val DotRadiusMax = 4.5.dp

/** Minimum repeat interval step in minutes plotted onto the hourly rhythm matrix. */
private const val MIN_INTERVAL_STEP_MINUTES = 30

/** Minutes per hour used to convert checkpoint schedules into hour-of-day buckets. */
private const val MINUTES_PER_HOUR = 60

/** Center rows highlighted with adjacent halo glow and larger active dots inside the 5-row matrix. */
private val EmphasizedDotRowRange = 1..3

/**
 * A 24-hour dot matrix. Hours with an enabled checkpoint light up and their neighbors glow, so
 * the day's rhythm reads at a glance. Decorative, so it adds no semantics.
 */
@Composable
internal fun DayRhythmDotMatrix(
    definitions: List<CheckpointDefinition>,
    modifier: Modifier = Modifier,
    canvasHeight: Dp = DotMatrixCanvasHeight,
) {
    val scheme = MaterialTheme.colorScheme
    val activeHours = activeHoursSet(definitions)
    val baseDot = scheme.onPrimaryContainer.copy(alpha = BASE_DOT_ALPHA)
    val activeDot = scheme.primary
    val secondaryDot = scheme.primary.copy(alpha = CurfewAlpha.MUTED_LABEL)

    Canvas(modifier = modifier.fillMaxWidth().height(canvasHeight)) {
        val stepX = size.width / DOT_MATRIX_HOUR_COLUMNS
        val stepY = size.height / DOT_MATRIX_ROWS
        val baseRadius =
            (minOf(stepX, stepY) * DOT_CELL_RADIUS_RATIO).coerceIn(DotRadiusMin.toPx(), DotRadiusMax.toPx())
        for (col in 0 until DOT_MATRIX_HOUR_COLUMNS) {
            val isExact = col in activeHours
            val isAdjacent = !isExact && ((col - 1) in activeHours || (col + 1) in activeHours)
            for (row in 0 until DOT_MATRIX_ROWS) {
                val center = Offset(stepX * (col + 0.5f), stepY * (row + 0.5f))
                val color =
                    when {
                        isExact -> activeDot
                        isAdjacent && row in EmphasizedDotRowRange -> secondaryDot
                        else -> baseDot
                    }
                val radius =
                    if (isExact &&
                        row in EmphasizedDotRowRange
                    ) {
                        baseRadius * EXACT_HOUR_DOT_SCALE
                    } else {
                        baseRadius
                    }
                drawCircle(color = color, radius = radius, center = center)
            }
        }
    }
}

/**
 * Collects the hours of day (0-23) in which any enabled checkpoint can fire, for the hero's 24-hour activity strip.
 * Window schedules mark every hour from start to end hour inclusive and do not wrap past midnight.
 * Interval schedules step by the interval, floored at 30 minutes, from `from` to `until` inclusive.
 * Disabled definitions are ignored. Pure function; safe to call during composition.
 */
private fun activeHoursSet(definitions: List<CheckpointDefinition>): Set<Int> {
    val hours = mutableSetOf<Int>()
    definitions.filter { it.enabled }.forEach { def ->
        when (val schedule = def.schedule) {
            is CheckpointSchedule.Fixed -> {
                hours += schedule.time.hour
            }

            is CheckpointSchedule.Window -> {
                for (h in schedule.start.hour..schedule.end.hour) hours += h
            }

            is CheckpointSchedule.Interval -> {
                var minute = schedule.from.hour * MINUTES_PER_HOUR + schedule.from.minute
                val endMin = schedule.until.hour * MINUTES_PER_HOUR + schedule.until.minute
                val step =
                    schedule.every
                        .toMinutes()
                        .toInt()
                        .coerceAtLeast(MIN_INTERVAL_STEP_MINUTES)
                while (minute <= endMin) {
                    hours += (minute / MINUTES_PER_HOUR).coerceIn(0, DOT_MATRIX_HOUR_COLUMNS - 1)
                    minute += step
                }
            }
        }
    }
    return hours
}

/**
 * Seven weekday dots. With [onToggle] the dots are 48 dp toggles for the editor; without it
 * they are a compact read-only summary for cards. Each dot announces its day and state.
 */
@Composable
internal fun WeekdayDotStrip(
    selectedDays: Set<DayOfWeek>,
    onToggle: ((DayOfWeek) -> Unit)? = null,
    enabled: Boolean = true,
    compactDotSize: Dp = CheckpointMetrics.WeekdayDotCompactSize,
) {
    val locale = rememberAppLocale()
    val scheme = MaterialTheme.colorScheme
    val interactive = onToggle != null
    if (!interactive) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(CheckpointMetrics.WeekdayDotCompactGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DayOfWeek.entries.forEach { day ->
                val on = day in selectedDays
                val containerColor by animateColorAsState(
                    targetValue =
                        when {
                            !enabled && on -> scheme.surfaceContainerHighest
                            on -> scheme.primary
                            else -> scheme.surfaceContainerHigh.copy(alpha = CurfewAlpha.INACTIVE_CONTAINER)
                        },
                    animationSpec = curfewEffectsSpec(),
                    label = "weekday_dot_bg",
                )
                val contentColor by animateColorAsState(
                    targetValue =
                        when {
                            !enabled && on -> scheme.onSurfaceVariant
                            on -> scheme.onPrimary
                            else -> scheme.onSurfaceVariant
                        },
                    animationSpec = curfewEffectsSpec(),
                    label = "weekday_dot_fg",
                )
                val cd =
                    stringResource(
                        if (on) R.string.checkpoint_weekday_on else R.string.checkpoint_weekday_off,
                        day.getDisplayName(TextStyle.FULL, locale),
                    )
                Box(
                    modifier =
                        Modifier.circularBadge(compactDotSize, containerColor).semantics {
                            contentDescription = cd
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = day.getDisplayName(TextStyle.NARROW, locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor,
                        maxLines = 1,
                    )
                }
            }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gapTotal = CurfewSpacing.ActionCluster * (DayOfWeek.entries.size - 1)
        val circleSize =
            ((maxWidth - gapTotal) / DayOfWeek.entries.size)
                .coerceIn(28.dp, CheckpointMetrics.WeekdayDotInteractiveSize)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DayOfWeek.entries.forEach { day ->
                val on = day in selectedDays
                val cd =
                    stringResource(
                        if (on) R.string.checkpoint_weekday_on else R.string.checkpoint_weekday_off,
                        day.getDisplayName(TextStyle.FULL, locale),
                    )
                val containerColor by animateColorAsState(
                    targetValue =
                        when {
                            !enabled && on -> scheme.surfaceContainerHighest
                            on -> scheme.primary
                            else -> scheme.surfaceContainerHigh
                        },
                    animationSpec = curfewEffectsSpec(),
                    label = "weekday_dot_bg",
                )
                val contentColor by animateColorAsState(
                    targetValue =
                        when {
                            !enabled && on -> scheme.onSurfaceVariant
                            on -> scheme.onPrimary
                            else -> scheme.onSurfaceVariant
                        },
                    animationSpec = curfewEffectsSpec(),
                    label = "weekday_dot_fg",
                )
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = CurfewControls.MinTouchTarget)
                            .semantics { contentDescription = cd }
                            .clickable(role = Role.Checkbox, onClick = { onToggle(day) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier.circularBadge(circleSize, containerColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = day.getDisplayName(TextStyle.NARROW, locale),
                            style = MaterialTheme.typography.labelLarge,
                            color = contentColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
