package studio.hypertext.curfew.ui

import androidx.activity.BackEventCompat
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp

/**
 * Shared transition scopes exposed by [CurfewNavGraph] so nested screens can participate in
 * destination-level shared bounds transitions.
 */
internal data class CurfewMotionScope(
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
)

/** Ambient shared transition scope provided to active navigation destinations. */
internal val LocalCurfewMotion = staticCompositionLocalOf<CurfewMotionScope?> { null }

/**
 * Attaches a shared-bounds transition keyed by [key] when running inside [CurfewNavGraph].
 */
@Composable
internal fun Modifier.curfewSharedBounds(key: String): Modifier {
    val motion = LocalCurfewMotion.current ?: return this
    return with(motion.shared) {
        this@curfewSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = motion.visibility,
        )
    }
}

/**
 * Applies a scrubbed scale, fade, and directional edge shift during an active predictive-back
 * gesture (`progress` in `0f..1f`), returning an unmodified Modifier when motion is disabled or
 * no gesture is active.
 */
@Composable
internal fun Modifier.predictiveBackSurface(
    progress: Float,
    swipeEdge: Int,
    maxShift: Dp = CurfewPredictiveBack.EditorDragShift,
): Modifier {
    if (!rememberMotionEnabled() || progress <= 0f) return this
    val clamped = progress.coerceIn(0f, 1f)
    val shiftPx = with(LocalDensity.current) { maxShift.toPx() }
    val direction = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
    val scale = lerp(1f, CurfewPredictiveBack.EXITING_SURFACE_MIN_SCALE, clamped)
    val alpha = lerp(1f, CurfewPredictiveBack.EXITING_SURFACE_MIN_ALPHA, clamped)
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
        translationX = direction * shiftPx * clamped
    }
}

/**
 * Spatial spring specification from Material 3's motion scheme, or an immediate [snap] when
 * system animations are turned off.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> curfewSpatialSpec(): FiniteAnimationSpec<T> =
    if (rememberMotionEnabled()) MaterialTheme.motionScheme.defaultSpatialSpec() else snap()

/**
 * Effects animation specification from Material 3's motion scheme, or an immediate [snap] when
 * system animations are turned off.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> curfewEffectsSpec(): FiniteAnimationSpec<T> =
    if (rememberMotionEnabled()) MaterialTheme.motionScheme.defaultEffectsSpec() else snap()

/**
 * Bounds transform for `LookaheadScope` layout animations using [curfewSpatialSpec].
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun curfewBoundsTransform(): BoundsTransform {
    val spec = curfewSpatialSpec<Rect>()
    return BoundsTransform { _, _ -> spec }
}
