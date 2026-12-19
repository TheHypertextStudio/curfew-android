package studio.hypertext.curfew.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Tracks whether the bottom navigation bar should show while the person scrolls. Scrolling toward
 * the end of a page hides the bar so the content gets the room. Scrolling back, or pulling past
 * the end of a page, brings it back so navigation is never more than one gesture away.
 *
 * Small drags below [thresholdPx] are ignored so a slow, uneven finger does not flicker the bar.
 */
internal class NavigationBarScrollState(
    private val thresholdPx: Float,
) {
    /** Whether the bar should currently be on screen. */
    var visible by mutableStateOf(true)
        private set

    private var travel = 0f

    /** Connection to attach with `Modifier.nestedScroll` around the scrolling content. */
    val connection =
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                onScroll(consumedY = consumed.y, unconsumedY = available.y)
                return Offset.Zero
            }
        }

    /**
     * Applies one scroll delta. Negative [consumedY] means the content moved toward its end.
     * A negative [unconsumedY] means the person pushed past the end, so the bar returns.
     */
    fun onScroll(
        consumedY: Float,
        unconsumedY: Float,
    ) {
        if (unconsumedY < 0f) {
            show()
            return
        }
        if (consumedY == 0f) return
        travel = if (travel * consumedY < 0f) consumedY else travel + consumedY
        when {
            travel <= -thresholdPx -> visible = false
            travel >= thresholdPx -> show()
        }
    }

    /** Shows the bar again, for example after the person opens another destination. */
    fun show() {
        visible = true
        travel = 0f
    }

    /** Defaults for [NavigationBarScrollState]. */
    companion object {
        /** Scroll distance in one direction before the bar reacts. */
        val Threshold: Dp = 24.dp
    }
}

/** Remembers a [NavigationBarScrollState] whose threshold follows the screen density. */
@Composable
internal fun rememberNavigationBarScrollState(): NavigationBarScrollState {
    val thresholdPx = with(LocalDensity.current) { NavigationBarScrollState.Threshold.toPx() }
    return remember(thresholdPx) { NavigationBarScrollState(thresholdPx) }
}
