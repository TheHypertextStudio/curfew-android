package studio.hypertext.curfew.ui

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.hypertext.curfew.R

/**
 * Centered end-of-checkpoint message with a check mark and a title chosen by [outcome].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FinishedContent(outcome: PromptOutcome) {
    val titleRes = when (outcome) {
        PromptOutcome.SAVED -> R.string.checkpoint_finished_saved
        PromptOutcome.SKIPPED -> R.string.checkpoint_finished_skipped
        PromptOutcome.EXPIRED -> R.string.checkpoint_finished_expired
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
        MorphingMark(Modifier.size(128.dp), MaterialTheme.colorScheme.primaryContainer, check = true)
        Spacer(Modifier.height(28.dp))
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.checkpoint_finished_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Decorative blob that slowly morphs between two rounded shapes, filled with [color].
 * Draws [glyph] at [glyphSize] sp, or a drawn check mark when [check] is true. The morph loops
 * indefinitely, but only while system animations are enabled; otherwise it stays on its first shape.
 * The caller sets the size through [modifier]. The mark has no semantics and is purely decorative.
 */
@Composable
internal fun MorphingMark(
    modifier: Modifier,
    color: Color,
    glyph: String = "✦",
    glyphSize: Int = 18,
    check: Boolean = false,
) {
    val motion = rememberMotionEnabled()
    val t = if (motion) {
        val transition = rememberInfiniteTransition(label = "morph")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Reverse),
            label = "t",
        ).value
    } else {
        0f
    }
    fun lerp(a: Int, b: Int) = (a + (b - a) * t).toInt()
    val shape = RoundedCornerShape(
        topStartPercent = lerp(38, 60),
        topEndPercent = lerp(62, 40),
        bottomEndPercent = lerp(55, 42),
        bottomStartPercent = lerp(45, 58),
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (check) {
            val tick = MaterialTheme.colorScheme.onPrimaryContainer
            // Drawn rather than typed: the system font renders a check mark as a brush-stroke emoji glyph.
            Canvas(Modifier.size(56.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.12f, size.height * 0.54f)
                    lineTo(size.width * 0.40f, size.height * 0.80f)
                    lineTo(size.width * 0.88f, size.height * 0.22f)
                }
                drawPath(path, tick, style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        } else {
            Text(
                text = glyph,
                fontSize = glyphSize.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}
