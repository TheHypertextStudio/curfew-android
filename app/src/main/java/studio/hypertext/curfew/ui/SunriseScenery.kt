package studio.hypertext.curfew.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The Sunrise sun's fill, shared by Welcome and the block screen so both read as one place. */
internal val SunriseSunColor = Color(0xFFEE9157)

/**
 * Curfew's Sunrise scene: a sun rising over two hills. Welcome shows it under its heading, and the
 * block screen fills its sky with it. [ambient] tucks the sun low and to the side so a hero can
 * sit over the sky. The near hill uses `secondaryContainer`, so a panel in that color below the
 * scene continues the ground without a seam.
 */
@Composable
internal fun SunriseLandscape(
    motion: SunriseMotion,
    modifier: Modifier = Modifier,
    ambient: Boolean = false,
) {
    val ground = MaterialTheme.colorScheme.secondaryContainer
    val distant = lerp(ground, MaterialTheme.colorScheme.secondary, .28f)
    Canvas(modifier.clipToBounds()) {
        val sunRadius =
            if (ambient) {
                minOf(size.width * .12f, size.height * .14f)
            } else {
                minOf(
                    size.width * .21f,
                    size.height * .43f,
                )
            }
        val horizon = if (ambient) .94f else .64f
        val sunY = if (ambient) .84f else .46f
        drawCircle(
            SunriseSunColor,
            sunRadius,
            Offset(
                size.width * (if (ambient) .90f else .78f),
                size.height * sunY + (1f - motion.position.value) * sunRadius * 1.4f,
            ),
        )
        val farHorizon =
            Path().apply {
                moveTo(0f, size.height)
                cubicTo(
                    size.width * .35f,
                    size.height * .98f,
                    size.width * .64f,
                    size.height * (horizon - .16f),
                    size.width,
                    size.height * (horizon - .09f),
                )
                lineTo(size.width, size.height)
                close()
            }
        drawPath(farHorizon, distant)
        // The oval drops about 5% of its height by the sides. In the low ambient scene it has to stay
        // above the bottom edge there, or the sky shows beside the panel that continues the ground.
        val nearHillHeight = if (ambient) 1f else 1.45f
        drawOval(
            ground,
            topLeft = Offset(-size.width * .65f, size.height * horizon),
            size = Size(size.width * 2.3f, size.height * nearHillHeight),
        )
    }
}

/** One staged entrance: [position] slides content up and [opacity] fades it in, both 0 to 1. */
internal class SunriseMotion(
    val position: Animatable<Float, AnimationVector1D>,
    val opacity: Animatable<Float, AnimationVector1D>,
)

/**
 * Starts an entrance after [delayMillis]. With motion off (the system's reduced-motion setting),
 * the content starts in place and fully visible.
 */
@Composable
internal fun rememberSunriseMotion(
    enabled: Boolean,
    delayMillis: Long,
): SunriseMotion {
    val motion =
        remember(enabled) {
            SunriseMotion(Animatable(if (enabled) 0f else 1f), Animatable(if (enabled) 0f else 1f))
        }
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    LaunchedEffect(enabled) {
        if (enabled) {
            delay(delayMillis)
            coroutineScope {
                launch { motion.position.animateTo(1f, spatial) }
                launch { motion.opacity.animateTo(1f, effects) }
            }
        }
    }
    return motion
}

/** Applies [motion] to this content, rising [distance] as it fades in. */
internal fun Modifier.sunriseEntrance(
    motion: SunriseMotion,
    distance: Dp,
): Modifier =
    graphicsLayer {
        alpha = motion.opacity.value.coerceIn(0f, 1f)
        translationY = (1f - motion.position.value) * distance.toPx()
    }
