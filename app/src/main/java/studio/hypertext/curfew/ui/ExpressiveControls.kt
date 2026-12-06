package studio.hypertext.curfew.ui

import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Corner radius of the edges shared between neighbouring options in a connected group.
 */
private val InnerRadius = 8.dp

/** True unless the user turned system animations off, which also stops decorative looping motion. */
@Composable
fun rememberMotionEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
}

/**
 * Spring for the selected option's weight change; low damping gives a slight overshoot.
 * Skipped via `snap()` when motion is disabled.
 */
private val SelectionFloatSpring = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)
/**
 * Spring for the selected option's corner radii, matching [SelectionFloatSpring] so size and shape settle together.
 */
private val SelectionDpSpring = spring<Dp>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)

/**
 * A row of options that read as one connected control. The chosen option grows and rounds
 * off, so the choice is visible from shape and size and never depends on color alone.
 */
@Composable
fun ConnectedOptionRow(
    labels: List<String>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    textStyleBig: Boolean = false,
) {
    val motion = rememberMotionEnabled()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selected
            val weight by animateFloatAsState(
                targetValue = if (isSelected) 1.7f else 1f,
                animationSpec = if (motion) SelectionFloatSpring else snap(),
                label = "weight",
            )
            val outer = height / 2
            val start by animateDpAsState(
                targetValue = if (isSelected || index == 0) outer else InnerRadius,
                animationSpec = if (motion) SelectionDpSpring else snap(),
                label = "start",
            )
            val end by animateDpAsState(
                targetValue = if (isSelected || index == labels.lastIndex) outer else InnerRadius,
                animationSpec = if (motion) SelectionDpSpring else snap(),
                label = "end",
            )
            OptionSurface(
                label = label,
                selected = isSelected,
                shape = RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start),
                onClick = { onSelect(index) },
                modifier = Modifier
                    .weight(weight)
                    .fillMaxHeight(),
                big = textStyleBig,
                compact = height < 56.dp,
                singleLine = true,
            )
        }
    }
}

/** The vertical version, for answers that are sentences and would not fit side by side. */
@Composable
fun ConnectedOptionColumn(
    labels: List<String>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 56.dp,
) {
    val motion = rememberMotionEnabled()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selected
            val outer = itemHeight / 2
            val top by animateDpAsState(
                targetValue = if (isSelected || index == 0) outer else InnerRadius,
                animationSpec = if (motion) SelectionDpSpring else snap(),
                label = "top",
            )
            val bottom by animateDpAsState(
                targetValue = if (isSelected || index == labels.lastIndex) outer else InnerRadius,
                animationSpec = if (motion) SelectionDpSpring else snap(),
                label = "bottom",
            )
            OptionSurface(
                label = label,
                selected = isSelected,
                shape = RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom),
                onClick = { onSelect(index) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = itemHeight),
                big = false,
                singleLine = false,
            )
        }
    }
}

/**
 * A single selectable option drawn as a filled, clickable surface with the given corner [shape].
 * Exposed to accessibility as a radio button whose selected state follows [selected]. [big] and [compact]
 * choose the text style (big wins); [singleLine] centers one ellipsized line, otherwise the label wraps to
 * three lines, start-aligned. Fills the width given by [modifier] and holds no state of its own.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OptionSurface(
    label: String,
    selected: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier,
    big: Boolean,
    compact: Boolean = false,
    singleLine: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) scheme.primary else scheme.secondaryContainer, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = when {
                big -> MaterialTheme.typography.headlineMediumEmphasized
                compact -> MaterialTheme.typography.labelLargeEmphasized
                else -> MaterialTheme.typography.titleMediumEmphasized
            },
            color = if (selected) scheme.onPrimary else scheme.onSecondaryContainer,
            textAlign = if (singleLine) TextAlign.Center else TextAlign.Start,
            maxLines = if (singleLine) 1 else 3,
            softWrap = !singleLine,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (singleLine) 6.dp else 18.dp, vertical = 10.dp),
        )
    }
}

/** A 56 dp pill that squares off while pressed. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tonal: Boolean = false,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val radius by animateDpAsState(
        targetValue = if (pressed) 16.dp else 28.dp,
        animationSpec = if (motion) spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium) else snap(),
        label = "radius",
    )
    val scheme = MaterialTheme.colorScheme
    val container = when {
        !enabled -> scheme.surfaceVariant
        tonal -> scheme.secondaryContainer
        else -> scheme.primary
    }
    val content = when {
        !enabled -> scheme.onSurfaceVariant
        tonal -> scheme.onSecondaryContainer
        else -> scheme.onPrimary
    }
    val shape = RoundedCornerShape(radius)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(container, shape)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = content,
        )
    }
}
