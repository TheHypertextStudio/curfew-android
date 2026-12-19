package studio.hypertext.curfew.ui

import androidx.activity.BackEventCompat
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import studio.hypertext.curfew.R

/**
 * Renders the Navigation 3 back stack with Reduce-Motion-aware forward, pop, and scrubbed
 * predictive-back transitions. Entry decorators retain saveable state and ViewModels per destination.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CurfewNavGraph(
    navigation: CurfewNavigationState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (CurfewDestination) -> Unit,
) {
    val motionEnabled = rememberMotionEnabled()
    val spatial = curfewSpatialSpec<IntOffset>()
    val effects = curfewEffectsSpec<Float>()

    SharedTransitionLayout {
        val sharedScope = this
        NavDisplay(
            backStack = navigation.backStack,
            entryDecorators =
                listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
            transitionSpec = { forwardNavTransition(motionEnabled, spatial, effects) },
            popTransitionSpec = { popNavTransition(motionEnabled, spatial, effects) },
            predictivePopTransitionSpec = { swipeEdge ->
                predictivePopNavTransition(swipeEdge, motionEnabled, spatial, effects)
            },
            onBack = onBack,
            modifier = modifier.fillMaxSize(),
            entryProvider = { destination ->
                NavEntry(destination) {
                    CompositionLocalProvider(
                        LocalCurfewMotion provides CurfewMotionScope(sharedScope, LocalNavAnimatedContentScope.current),
                    ) {
                        val title = stringResource(destination.paneTitle)
                        Box(
                            Modifier.fillMaxSize().semantics { paneTitle = title },
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            content(destination)
                        }
                    }
                }
            },
        )
    }
}

/** Builds the forward push transition between scenes. */
private fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.forwardNavTransition(
    motionEnabled: Boolean,
    spatial: FiniteAnimationSpec<IntOffset>,
    effects: FiniteAnimationSpec<Float>,
): ContentTransform {
    if (!motionEnabled) return EnterTransition.None togetherWith ExitTransition.None
    val incoming =
        slideInHorizontally(spatial) { it / CurfewPredictiveBack.DESTINATION_SLIDE_DIVISOR } + fadeIn(effects)
    val outgoing =
        slideOutHorizontally(spatial) { -it / CurfewPredictiveBack.DESTINATION_SLIDE_DIVISOR } + fadeOut(effects)
    return incoming togetherWith outgoing
}

/** Builds the standard programmatic pop transition between scenes. */
private fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.popNavTransition(
    motionEnabled: Boolean,
    spatial: FiniteAnimationSpec<IntOffset>,
    effects: FiniteAnimationSpec<Float>,
): ContentTransform {
    if (!motionEnabled) return EnterTransition.None togetherWith ExitTransition.None
    val incoming =
        slideInHorizontally(spatial) { -it / CurfewPredictiveBack.DESTINATION_SLIDE_DIVISOR } + fadeIn(effects)
    val outgoing =
        slideOutHorizontally(spatial) { it / CurfewPredictiveBack.DESTINATION_SLIDE_DIVISOR } + fadeOut(effects)
    return incoming togetherWith outgoing
}

/** Builds the gesture-scrubbed predictive-back transition matching Android's swipe edge direction. */
private fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.predictivePopNavTransition(
    swipeEdge: Int,
    motionEnabled: Boolean,
    spatial: FiniteAnimationSpec<IntOffset>,
    effects: FiniteAnimationSpec<Float>,
): ContentTransform {
    if (!motionEnabled) return EnterTransition.None togetherWith ExitTransition.None
    val direction = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1 else 1
    val incoming =
        slideInHorizontally(spatial) { -direction * (it / CurfewPredictiveBack.INCOMING_PARALLAX_DIVISOR) } +
            scaleIn(effects, initialScale = CurfewPredictiveBack.INCOMING_SURFACE_START_SCALE) +
            fadeIn(effects)
    val outgoing =
        slideOutHorizontally(spatial) { direction * (it / CurfewPredictiveBack.EXIT_SLIDE_DIVISOR) } +
            scaleOut(effects, targetScale = CurfewPredictiveBack.EXITING_SURFACE_MIN_SCALE) +
            fadeOut(effects)
    return incoming togetherWith outgoing
}

/**
 * Localized title used by navigation surfaces and accessibility to identify a destination.
 */
internal val CurfewDestination.paneTitle: Int
    get() =
        when (this) {
            CurfewDestination.Daily -> R.string.pane_alarm
            CurfewDestination.Readiness -> R.string.pane_alarm_setup
            CurfewDestination.Edit -> R.string.pane_wake_time
            CurfewDestination.CheckIn -> R.string.check_in_label
            CurfewDestination.Review -> R.string.pane_your_alarm
            CurfewDestination.Settings -> R.string.pane_settings
            CurfewDestination.Appearance -> R.string.settings_appearance_title
            CurfewDestination.Account -> R.string.pane_account
            CurfewDestination.Enforcement -> R.string.pane_protection
            CurfewDestination.Checkpoints -> R.string.checkpoints_title
            CurfewDestination.CheckpointHistory -> R.string.checkpoint_history_title
            CurfewDestination.CheckpointEditor -> R.string.checkpoint_editor_pane
            CurfewDestination.Welcome -> R.string.pane_welcome
            CurfewDestination.CodeIntro -> R.string.check_in_label
            CurfewDestination.PlaceName -> R.string.pane_place_name
            CurfewDestination.PlaceCode -> R.string.pane_place_code
            CurfewDestination.PlaceScan -> R.string.pane_scan_code
            CurfewDestination.PlaceDone -> R.string.pane_place_code
        }
