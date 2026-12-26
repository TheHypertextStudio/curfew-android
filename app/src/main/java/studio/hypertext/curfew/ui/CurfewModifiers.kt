package studio.hypertext.curfew.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/**
 * Applies full-width sizing and the primary hero call-to-action minimum height (56 dp) used on
 * primary confirmation, alarm readiness, and onboarding action buttons.
 */
internal fun Modifier.fullWidthHeroAction(): Modifier = fillMaxWidth().heightIn(min = CurfewControls.HeroActionHeight)

/**
 * Applies full-width sizing and the standard primary action button minimum height (52 dp) for
 * multi-step forms, dialogs, and bottom-sheet completion buttons.
 */
internal fun Modifier.fullWidthPrimaryAction(): Modifier =
    fillMaxWidth().heightIn(min = CurfewControls.PrimaryActionHeight)

/**
 * Applies full-width sizing and the accessible 48 dp minimum touch target height for full-width
 * tonal and text buttons.
 */
internal fun Modifier.fullWidthTouchTarget(): Modifier = fillMaxWidth().heightIn(min = CurfewControls.MinTouchTarget)

/**
 * Sizes a task's button. It fills the column on a phone; beside the navigation rail it is as wide
 * as its label, because a wide pane would stretch it far past its text.
 */
@Composable
internal fun Modifier.taskAction(minHeight: Dp = CurfewControls.HeroActionHeight): Modifier =
    (
        this.takeIf { LocalCurfewHasNavigationRail.current }
            ?: fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = CurfewControls.MaxActionWidth)
                .fillMaxWidth()
    ).heightIn(min = minHeight)

/**
 * Marks a heading text element for screen readers and keyboard accessibility traversal without
 * adding visual chrome.
 */
internal fun Modifier.sectionHeading(): Modifier = semantics { heading() }

/**
 * Clips and fills a circular icon or numbered index badge of fixed [badgeSize] with [backgroundColor].
 */
internal fun Modifier.circularBadge(
    badgeSize: Dp,
    backgroundColor: Color,
): Modifier =
    size(badgeSize)
        .clip(CircleShape)
        .background(backgroundColor)

/**
 * Adds bottom-only safe-drawing padding (navigation bar and gesture handle inset) while leaving
 * top and horizontal insets owned by the parent scaffold.
 */
@Composable
internal fun Modifier.safeBottomInsetPadding(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
