package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

private val DayCircle = 40.dp
private val DayTouchHeight = 48.dp

// Below this per-day width the circles would touch, so the row wraps instead of shrinking them.
private val MinimumDaySlot = 42.dp

/**
 * The days a repeating alarm rings, as one row of seven circular toggles labelled with narrow day names
 * (M T W T F S S). Selected days fill with the primary color and carry a check, unselected days are
 * outlined, so the two states differ in shape, color, and icon rather than in tint alone.
 *
 * The row fits a 360dp phone at 100% text. When enlarged text makes a circle wider than its share of
 * the row, the toggles wrap four then three, so Sunday is never left alone on a line.
 */
@Composable
internal fun WakeDayToggles(
    mask: Int,
    enabled: Boolean,
    locale: Locale,
    onToggle: (DayOfWeek) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Enlarged circles never grow past a quarter of the row, so the wrapped week stays four then three.
        val circle = minOf(DayCircle * fontScale, maxOf(DayCircle, (maxWidth - 8.dp * 3) / 4 - 2.dp))
        val slot = maxOf(circle + 2.dp, MinimumDaySlot)
        val toggle: @Composable (DayOfWeek, Modifier) -> Unit = { day, itemModifier ->
            WakeDayToggle(day, mask and (1 shl day.ordinal) != 0, enabled, locale, circle, onToggle, itemModifier)
        }
        if (slot * 7 <= maxWidth) {
            Row(Modifier.fillMaxWidth()) {
                DayOfWeek.entries.forEach { day -> toggle(day, Modifier.weight(1f)) }
            }
        } else {
            val wrapped = wrappedSlot(maxWidth, slot)
            FlowRow(
                maxItemsInEachRow = 4,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DayOfWeek.entries.forEach { day -> toggle(day, Modifier.width(wrapped)) }
            }
        }
    }
}

/** Widest slot that still places four toggles per line, never narrower than one circle. */
private fun wrappedSlot(
    maxWidth: Dp,
    slot: Dp,
): Dp = maxOf(slot, minOf((maxWidth - 8.dp * 3) / 4, slot * 1.5f))

@Composable
private fun WakeDayToggle(
    day: DayOfWeek,
    selected: Boolean,
    enabled: Boolean,
    locale: Locale,
    circle: Dp,
    onToggle: (DayOfWeek) -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) colors.primary else colors.surface, curfewEffectsSpec())
    val content by animateColorAsState(if (selected) colors.onPrimary else colors.onSurface, curfewEffectsSpec())
    Box(
        modifier
            .height(maxOf(DayTouchHeight, circle + 8.dp))
            .toggleable(selected, enabled = enabled, role = Role.Checkbox) { onToggle(day) }
            .semantics { contentDescription = "Repeat on ${day.getDisplayName(TextStyle.FULL, locale)}" },
        contentAlignment = Alignment.Center,
    ) {
        Box {
            Surface(
                shape = CircleShape,
                color = container,
                contentColor = content,
                border = if (selected) null else BorderStroke(1.5.dp, colors.outline),
                modifier = Modifier.size(circle).clearAndSetSemantics {},
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        day.getDisplayName(TextStyle.NARROW, locale),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
            AnimatedVisibility(
                visible = selected,
                enter = scaleIn(curfewEffectsSpec()),
                exit = scaleOut(curfewEffectsSpec()),
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                    border = BorderStroke(2.dp, colors.surface),
                    modifier = Modifier.size(18.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_check_rounded), null, Modifier.padding(3.dp))
                }
            }
        }
    }
}
