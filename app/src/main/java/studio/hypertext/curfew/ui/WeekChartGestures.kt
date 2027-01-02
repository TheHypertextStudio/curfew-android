package studio.hypertext.curfew.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.unit.LayoutDirection
import studio.hypertext.curfew.alarm.NIGHT_STEP_MINUTES
import studio.hypertext.curfew.alarm.Night
import studio.hypertext.curfew.alarm.NightEnd
import studio.hypertext.curfew.alarm.WeekAxis
import studio.hypertext.curfew.alarm.movedBy
import studio.hypertext.curfew.alarm.movedTo

/**
 * What a chart does while an end of a night is dragged. [onGrab] runs once the finger has moved far
 * enough to be a drag, [onMove] for each step it crosses, and [onRelease] when it lifts or the
 * system takes the gesture.
 */
internal data class NightDragActions(
    val onGrab: () -> Unit,
    val onMove: (Night) -> Unit,
    val onRelease: () -> Unit,
)

/**
 * Drags the bedtime or the alarm of [night] along [axis]. In a row the nearer end follows the
 * finger. In a column only the space around an end can be grabbed, so the page still scrolls from
 * the rest of the bar. A tap passes through to whatever is under this modifier.
 */
@Composable
internal fun Modifier.nightDrag(
    night: Night?,
    axis: WeekAxis,
    vertical: Boolean,
    enabled: Boolean,
    actions: NightDragActions,
): Modifier {
    val currentNight by rememberUpdatedState(night)
    val currentAxis by rememberUpdatedState(axis)
    val currentActions by rememberUpdatedState(actions)
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl && !vertical
    if (!enabled || night == null) return this
    return pointerInput(vertical, mirrored) {
        val reach = (CurfewWeekChart.GrabReach.toPx()).takeIf { vertical } ?: Float.POSITIVE_INFINITY
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val length = (size.height.takeIf { vertical } ?: size.width).toFloat()
            val along = down.position.y.takeIf { vertical } ?: down.position.x
            val touched = (length - along).takeIf { mirrored } ?: along
            // The scale is fixed at the start, so a chart that widens does not run from the finger.
            val scale = currentAxis
            val grabbed =
                currentNight?.let { nearestEnd(it, scale, touched / length, reach / length) }
                    ?: return@awaitEachGesture
            val from = currentNight?.let { scale.minuteAt(it, grabbed) } ?: return@awaitEachGesture
            var travelled = 0f

            fun follow(delta: Float) {
                travelled += (-delta).takeIf { mirrored } ?: delta
                val before = currentNight ?: return
                val after = before.movedTo(grabbed, from + travelled / length * (scale.end - scale.start))
                if (after != before) currentActions.onMove(after)
            }

            var past = 0f
            val first = awaitSlop(vertical, down) { past = it } ?: return@awaitEachGesture
            currentActions.onGrab()
            try {
                follow(past)
                followDrag(vertical, first) { follow(it) }
            } finally {
                currentActions.onRelease()
            }
        }
    }
}

/** Where [end] of [night] is in minutes on this axis's clock. The caller has checked that it exists. */
private fun WeekAxis.minuteAt(
    night: Night,
    end: NightEnd,
): Float {
    val fraction = bedtimeFraction(night).takeIf { end == NightEnd.BEDTIME } ?: wakeFraction(night)
    return start + fraction * (this.end - start)
}

/** The end of [night] nearest to [touched], a fraction of [axis], or null when none is within [reach]. */
private fun nearestEnd(
    night: Night,
    axis: WeekAxis,
    touched: Float,
    reach: Float,
): NightEnd? {
    val toWake = kotlin.math.abs(axis.wakeFraction(night) - touched)
    val toBedtime = axis.bedtimeFraction(night)?.let { kotlin.math.abs(it - touched) } ?: Float.POSITIVE_INFINITY
    val nearest = NightEnd.BEDTIME.takeIf { toBedtime < toWake } ?: NightEnd.WAKE
    return nearest.takeIf { minOf(toBedtime, toWake) <= reach }
}

/** Waits until the finger has moved far enough along the bar, or returns null when it was a tap or a scroll. */
private suspend fun AwaitPointerEventScope.awaitSlop(
    vertical: Boolean,
    down: PointerInputChange,
    onPast: (Float) -> Unit,
): PointerInputChange? {
    val passed = { change: PointerInputChange, past: Float ->
        change.consume()
        onPast(past)
    }
    return if (vertical) {
        awaitVerticalTouchSlopOrCancellation(down.id, passed)
    } else {
        awaitHorizontalTouchSlopOrCancellation(down.id, passed)
    }
}

/** Reports each movement along the bar until the finger lifts. */
private suspend fun AwaitPointerEventScope.followDrag(
    vertical: Boolean,
    first: PointerInputChange,
    onDelta: (Float) -> Unit,
) {
    if (vertical) {
        verticalDrag(first.id) { change ->
            onDelta(change.positionChange().y)
            change.consume()
        }
    } else {
        horizontalDrag(first.id) { change ->
            onDelta(change.positionChange().x)
            change.consume()
        }
    }
}

/** The screen-reader actions that do what dragging does, one step at a time. */
internal fun nightStepActions(
    night: Night,
    onMove: (Night) -> Unit,
): List<CustomAccessibilityAction> {
    val ends = listOfNotNull(NightEnd.BEDTIME.takeIf { night.bedtime != null }, NightEnd.WAKE)
    return ends.flatMap { end ->
        val name = "Bedtime".takeIf { end == NightEnd.BEDTIME } ?: "Wake time"
        listOf(-1 to "earlier", 1 to "later").map { (steps, direction) ->
            CustomAccessibilityAction("$name $NIGHT_STEP_MINUTES minutes $direction") {
                val moved = night.movedBy(end, steps)
                if (moved != night) onMove(moved)
                moved != night
            }
        }
    }
}

/**
 * Draws a short handle inside each end of a bar that can be dragged. [alpha] fades them in, and a
 * night without a bedtime has one only at its alarm.
 */
internal fun Modifier.nightHandles(
    color: Color,
    vertical: Boolean,
    hasBedtime: Boolean,
    alpha: () -> Float,
): Modifier =
    drawWithContent {
        drawContent()
        val thickness = CurfewWeekChart.HandleThickness.toPx()
        val handle = CurfewWeekChart.HandleLength.toPx()
        val inset = CurfewWeekChart.HandleInset.toPx()
        val length = size.height.takeIf { vertical } ?: size.width
        val mirrored = layoutDirection == LayoutDirection.Rtl && !vertical
        val starts = listOfNotNull(inset.takeIf { hasBedtime }, length - inset - thickness)
        for (start in starts) {
            val along = (length - start - thickness).takeIf { mirrored } ?: start
            val corner = CornerRadius(thickness / 2)
            val across = ((size.width.takeIf { vertical } ?: size.height) - handle) / 2
            drawRoundRect(
                color = color,
                topLeft = Offset(across, along).takeIf { vertical } ?: Offset(along, across),
                size = Size(handle, thickness).takeIf { vertical } ?: Size(thickness, handle),
                cornerRadius = corner,
                alpha = alpha(),
            )
        }
    }
