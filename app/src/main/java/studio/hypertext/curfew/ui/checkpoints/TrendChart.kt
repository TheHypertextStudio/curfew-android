package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.toJavaLocalDate
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.TrendDay
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.rememberAppLocale
import java.time.format.DateTimeFormatter

private val ChartHeight = 168.dp
private val LineWidth = 2.dp
private val PointSide = 7.dp
private val PickedSide = 11.dp

/** Width of the surface-colored edge that separates a point from the line under it. */
private val PointRing = 2.dp
private val HairlineWidth = 1.dp
private const val MAX_LABELLED_STEPS = 5
private const val AVERAGE_DASH_PX = 10f

private class TrendColors(
    val line: Color,
    val surface: Color,
    val grid: Color,
    val muted: Color,
)

/** Where each day and rating sits inside the canvas, leaving room for the axis labels. */
private class TrendScale(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
    private val dayCount: Int,
    private val scaleMax: Int,
) {
    private val step = (right - left) / (dayCount - 1).coerceAtLeast(1)

    fun x(index: Int): Float = left + index * step

    fun y(rating: Double): Float {
        val ratio = ((rating - 1.0) / (scaleMax - 1).coerceAtLeast(1)).coerceIn(0.0, 1.0)
        return bottom - (bottom - top) * ratio.toFloat()
    }

    fun dayAt(x: Float): Float = (x - left) / step
}

/**
 * Day-by-day ratings with a labelled scale, week dates, the month's average as a dashed line,
 * hollow squares for missed days, and a picked day that follows taps and horizontal drags.
 */
@Composable
internal fun TrendChart(
    days: List<TrendDay>,
    scaleMax: Int,
    average: Double,
    picked: Int?,
    onPick: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = TrendColors(scheme.primary, scheme.surfaceContainerLow, scheme.outlineVariant, scheme.onSurfaceVariant)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.muted)
    val measurer = rememberTextMeasurer()
    val locale = rememberAppLocale()
    val pick by rememberUpdatedState(onPick)
    val description =
        stringResource(R.string.checkpoint_trend_chart_description, String.format(locale, "%.1f", average))
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(ChartHeight)
                .semantics { contentDescription = description }
                .pointerInput(days) {
                    fun pickAt(x: Float) {
                        val scale = scaleFor(size.width.toFloat(), size.height.toFloat(), days.size, scaleMax)
                        nearestAnsweredDay(days, scale.dayAt(x))?.let(pick)
                    }
                    detectTapGestures { pickAt(it.x) }
                }.pointerInput(days) {
                    detectHorizontalDragGestures { change, _ ->
                        val scale = scaleFor(size.width.toFloat(), size.height.toFloat(), days.size, scaleMax)
                        nearestAnsweredDay(days, scale.dayAt(change.position.x))?.let(pick)
                    }
                },
        ) {
            if (days.isEmpty()) return@Canvas
            val scale = scaleFor(size.width, size.height, days.size, scaleMax)
            drawScale(scale, scaleMax, colors, measurer, labelStyle)
            drawWeekDates(scale, days, DateTimeFormatter.ofPattern("MMM d", locale), measurer, labelStyle)
            drawLine(
                colors.muted,
                Offset(scale.left, scale.y(average)),
                Offset(scale.right, scale.y(average)),
                HairlineWidth.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(AVERAGE_DASH_PX, AVERAGE_DASH_PX)),
            )
            drawRatings(scale, days, picked, colors)
        }
        if (days.any { it.average == null && it.skippedOrMissed > 0 }) MissedLegend(colors.muted)
    }
}

private fun androidx.compose.ui.unit.Density.scaleFor(
    width: Float,
    height: Float,
    dayCount: Int,
    scaleMax: Int,
) = TrendScale(
    left = CurfewSpacing.Comfortable.toPx(),
    right = width - PickedSide.toPx(),
    top = PickedSide.toPx(),
    bottom = height - CurfewSpacing.CardInset.toPx() - PickedSide.toPx(),
    dayCount = dayCount,
    scaleMax = scaleMax,
)

private fun DrawScope.drawScale(
    scale: TrendScale,
    scaleMax: Int,
    colors: TrendColors,
    measurer: TextMeasurer,
    style: TextStyle,
) {
    val labelled =
        if (scaleMax <=
            MAX_LABELLED_STEPS
        ) {
            (1..scaleMax).toList()
        } else {
            listOf(1, (scaleMax + 1) / 2, scaleMax)
        }
    labelled.forEach { rating ->
        val y = scale.y(rating.toDouble())
        drawLine(colors.grid, Offset(scale.left, y), Offset(scale.right, y), HairlineWidth.toPx())
        val label = measurer.measure(rating.toString(), style)
        drawText(label, topLeft = Offset(0f, y - label.size.height / 2f))
    }
}

private fun DrawScope.drawWeekDates(
    scale: TrendScale,
    days: List<TrendDay>,
    format: DateTimeFormatter,
    measurer: TextMeasurer,
    style: TextStyle,
) {
    days.forEachIndexed { index, day ->
        if (day.date.dayOfWeek == DayOfWeek.MONDAY) {
            val label = measurer.measure(format.format(day.date.toJavaLocalDate()), style)
            val x = (scale.x(index) - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
            drawText(label, topLeft = Offset(x, size.height - label.size.height))
        }
    }
}

private fun DrawScope.drawRatings(
    scale: TrendScale,
    days: List<TrendDay>,
    picked: Int?,
    colors: TrendColors,
) {
    fun point(index: Int) = Offset(scale.x(index), scale.y(days[index].average ?: 1.0))
    picked?.takeIf { days.getOrNull(it)?.average != null }?.let {
        drawLine(colors.muted, Offset(scale.x(it), scale.top), Offset(scale.x(it), scale.bottom), HairlineWidth.toPx())
    }
    trendRuns(days).forEach { run ->
        run.zipWithNext { from, to -> drawLine(colors.line, point(from), point(to), LineWidth.toPx()) }
    }
    days.forEachIndexed { index, day ->
        if (day.average != null) {
            val side = if (index == picked) PickedSide else PointSide
            square(point(index), (side + PointRing * 2).toPx(), colors.surface)
            square(point(index), side.toPx(), colors.line)
        } else if (day.skippedOrMissed > 0) {
            val center = Offset(scale.x(index), scale.bottom)
            square(center, PointSide.toPx(), colors.surface)
            square(center, PointSide.toPx(), colors.muted, Stroke(HairlineWidth.toPx()))
        }
    }
}

private fun DrawScope.square(
    center: Offset,
    side: Float,
    color: Color,
    stroke: Stroke? = null,
) {
    val topLeft = Offset(center.x - side / 2f, center.y - side / 2f)
    if (stroke == null) {
        drawRect(color, topLeft, Size(side, side))
    } else {
        drawRect(color, topLeft, Size(side, side), style = stroke)
    }
}

/** Names the hollow square, the one mark the axes don't explain. */
@Composable
private fun MissedLegend(color: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(PointSide)) { drawRect(color, style = Stroke(HairlineWidth.toPx())) }
        Text(
            stringResource(R.string.checkpoint_trend_missed),
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}
