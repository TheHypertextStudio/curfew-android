package studio.hypertext.curfew.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R

/** Outer diameter of the celebratory completion emblem on the prompt finished phase. */
private val FinishedEmblemSize = 128.dp

/** Default icon size drawn inside [MorphingMark] when [check] is false. */
private val DefaultMarkIconSize = 20.dp

/** Stroke width of the drawn check-mark tick inside [MorphingMark]. */
private val CheckMarkStrokeWidth = 8.dp

/** Duration in milliseconds of one organic morph cycle when motion is enabled. */
private const val MORPH_CYCLE_DURATION_MS = 4000

/** Normalized path coordinates for the hand-drawn check mark inside [MorphingMark]. */
private const val CHECK_START_X_RATIO = 0.12f
private const val CHECK_START_Y_RATIO = 0.54f
private const val CHECK_ELBOW_X_RATIO = 0.40f
private const val CHECK_ELBOW_Y_RATIO = 0.80f
private const val CHECK_END_X_RATIO = 0.88f
private const val CHECK_END_Y_RATIO = 0.22f

/** Corner radius percentage endpoints for the organic morphing blob contour. */
private const val MORPH_TOP_START_MIN_PCT = 38
private const val MORPH_TOP_START_MAX_PCT = 60
private const val MORPH_TOP_END_MIN_PCT = 62
private const val MORPH_TOP_END_MAX_PCT = 40
private const val MORPH_BOTTOM_END_MIN_PCT = 55
private const val MORPH_BOTTOM_END_MAX_PCT = 42
private const val MORPH_BOTTOM_START_MIN_PCT = 45
private const val MORPH_BOTTOM_START_MAX_PCT = 58

/**
 * Centered end-of-checkpoint message with a check mark and a title chosen by [outcome].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FinishedContent(outcome: PromptOutcome) {
    val titleRes =
        when (outcome) {
            PromptOutcome.SAVED -> R.string.checkpoint_finished_saved
            PromptOutcome.SKIPPED -> R.string.checkpoint_finished_skipped
            PromptOutcome.EXPIRED -> R.string.checkpoint_finished_expired
        }
    val subtitleRes =
        when (outcome) {
            PromptOutcome.SAVED -> R.string.checkpoint_finished_saved_subtitle
            PromptOutcome.SKIPPED -> null
            PromptOutcome.EXPIRED -> R.string.checkpoint_finished_expired_subtitle
        }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = CurfewSpacing.Comfortable),
    ) {
        MorphingMark(
            Modifier.size(FinishedEmblemSize),
            MaterialTheme.colorScheme.primaryContainer,
            check = outcome == PromptOutcome.SAVED,
        )
        Spacer(Modifier.height(CurfewSpacing.SectionPadding))
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.sectionHeading(),
        )
        if (subtitleRes != null) {
            Spacer(Modifier.height(CurfewSpacing.Tight))
            Text(
                text = stringResource(subtitleRes),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Decorative blob that slowly morphs between two rounded shapes, filled with [color].
 * Draws [iconRes] at [iconSize], or a drawn check mark when [check] is true. The morph loops
 * indefinitely, but only while system animations are enabled; otherwise it stays on its first shape.
 * The caller sets the size through [modifier]. The mark has no semantics and is purely decorative.
 */
@Composable
internal fun MorphingMark(
    modifier: Modifier,
    color: Color,
    @DrawableRes iconRes: Int = R.drawable.ic_schedule_24,
    iconSize: Dp = DefaultMarkIconSize,
    check: Boolean = false,
) {
    val motion = rememberMotionEnabled()
    val t =
        if (motion) {
            val transition = rememberInfiniteTransition(label = "morph")
            transition
                .animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec =
                        infiniteRepeatable(
                            tween(MORPH_CYCLE_DURATION_MS, easing = LinearEasing),
                            RepeatMode.Reverse,
                        ),
                    label = "t",
                ).value
        } else {
            0f
        }

    fun lerp(
        a: Int,
        b: Int,
    ) = (a + (b - a) * t).toInt()
    val shape =
        RoundedCornerShape(
            topStartPercent = lerp(MORPH_TOP_START_MIN_PCT, MORPH_TOP_START_MAX_PCT),
            topEndPercent = lerp(MORPH_TOP_END_MIN_PCT, MORPH_TOP_END_MAX_PCT),
            bottomEndPercent = lerp(MORPH_BOTTOM_END_MIN_PCT, MORPH_BOTTOM_END_MAX_PCT),
            bottomStartPercent = lerp(MORPH_BOTTOM_START_MIN_PCT, MORPH_BOTTOM_START_MAX_PCT),
        )
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (check) {
            val tick = MaterialTheme.colorScheme.onPrimaryContainer
            // Drawn rather than typed: the system font renders a check mark as a brush-stroke emoji glyph.
            Canvas(Modifier.size(CurfewControls.HeroActionHeight)) {
                val path =
                    Path().apply {
                        moveTo(size.width * CHECK_START_X_RATIO, size.height * CHECK_START_Y_RATIO)
                        lineTo(size.width * CHECK_ELBOW_X_RATIO, size.height * CHECK_ELBOW_Y_RATIO)
                        lineTo(size.width * CHECK_END_X_RATIO, size.height * CHECK_END_Y_RATIO)
                    }
                drawPath(
                    path,
                    tick,
                    style = Stroke(width = CheckMarkStrokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        } else {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = contentColorFor(color),
                modifier = Modifier.size(iconSize),
            )
        }
    }
}
