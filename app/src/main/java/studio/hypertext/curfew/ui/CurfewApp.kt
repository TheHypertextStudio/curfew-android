package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** Active chrome flags derived from live window dimensions and keyboard visibility. */
internal data class ShellChromeLayout(
    val useRail: Boolean,
    val useBottomBar: Boolean,
    val showTopBar: Boolean,
    val showSettingsAction: Boolean,
)

/** Resolves which navigation controls belong on screen for the supplied container bounds. */
internal fun resolveShellChromeLayout(
    maxWidth: Dp,
    maxHeight: Dp,
    showNavigation: Boolean,
    compactKeyboard: Boolean,
    keyboardOpen: Boolean,
): ShellChromeLayout {
    val wide = maxWidth >= CurfewBreakpoints.MediumWindow
    val useRail = showNavigation && wide && maxHeight >= CurfewBreakpoints.NavigationRailMinHeight
    val useBottomBar = showNavigation && !compactKeyboard && !keyboardOpen && wide && !useRail && maxWidth > maxHeight
    return ShellChromeLayout(
        useRail = useRail,
        useBottomBar = useBottomBar,
        showTopBar = !compactKeyboard,
        showSettingsAction = !useRail && !useBottomBar,
    )
}

/**
 * Adaptive navigation chrome for Curfew. It reads live container bounds inside a [LookaheadScope],
 * slides and fades [CurfewNavigationRail], [CurfewNavigationBar], top bars, and container colors
 * across window size transitions, and delegates screen layout to destinations. The bottom bar
 * slides away while the person scrolls toward the end of a page and returns when they scroll back,
 * reach the end, or open another destination.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun CurfewApp(
    navigation: CurfewNavigationState,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    topBar: @Composable (CurfewDestination, showSettingsAction: Boolean) -> Unit = { destination, showSettings ->
        if (destination != CurfewDestination.CheckpointHistory && destination != CurfewDestination.CheckpointEditor) {
            CurfewTopBar(
                currentDestination = destination,
                onBack = onBack,
                onOpenSettings = onOpenSettings,
                showSettingsAction = showSettings,
                onOpenCheckpoints = { navigation.navigate(CurfewDestination.Checkpoints) },
            )
        }
    },
    content: @Composable (CurfewDestination, inlineHeader: (@Composable () -> Unit)?) -> Unit,
) {
    val destination = navigation.currentDestination
    // These screens draw edge to edge: the Sunrise sky or the camera.
    val showTopChrome = destination !in FullBleedDestinations
    // Home sections are unreachable until the first alarm is saved, so setup shows no rail or bar.
    val showNavigation =
        showTopChrome && destination != CurfewDestination.CheckpointEditor && !navigation.setupRequired
    val density = LocalDensity.current
    val imeHeight = WindowInsets.ime.getBottom(density)
    val availableHeight = with(density) { (LocalWindowInfo.current.containerSize.height - imeHeight).toDp() }
    val compactKeyboard =
        destination == CurfewDestination.CheckIn &&
            imeHeight > 0 &&
            availableHeight < CurfewBreakpoints.InlineHeaderMaxHeight
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val spatialOffset = curfewSpatialSpec<IntOffset>()
    val effectsFloat = curfewEffectsSpec<Float>()
    val boundsTransform = curfewBoundsTransform()
    val barScroll = rememberNavigationBarScrollState()
    LaunchedEffect(destination) { barScroll.show() }

    LookaheadScope {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val chrome =
                resolveShellChromeLayout(
                    maxWidth = maxWidth,
                    maxHeight = maxHeight,
                    showNavigation = showNavigation,
                    compactKeyboard = compactKeyboard,
                    keyboardOpen = imeHeight > 0,
                )
            val scheme = MaterialTheme.colorScheme
            val containerColor by animateColorAsState(
                targetValue = if (chrome.useRail) scheme.surfaceContainer else scheme.background,
                animationSpec = curfewEffectsSpec(),
                label = "shell_container",
            )
            val bar: @Composable () -> Unit = { topBar(destination, chrome.showSettingsAction) }

            CompositionLocalProvider(
                LocalCurfewHasNavigationRail provides chrome.useRail,
                LocalCurfewContentStartPadding provides if (chrome.useRail) 0.dp else CurfewSpacing.ScreenMargin,
            ) {
                Row(Modifier.fillMaxSize()) {
                    AnimatedVisibility(
                        visible = chrome.useRail,
                        enter =
                            slideInHorizontally(spatialOffset) { -it } + expandHorizontally(spatialIntSize) +
                                fadeIn(effectsFloat),
                        exit =
                            slideOutHorizontally(spatialOffset) { -it } + shrinkHorizontally(spatialIntSize) +
                                fadeOut(effectsFloat),
                    ) {
                        CurfewNavigationRail(destination, onNavigate = navigation::navigate)
                    }
                    Scaffold(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .nestedScroll(barScroll.connection)
                                .animateBounds(lookaheadScope = this@LookaheadScope, boundsTransform = boundsTransform)
                                .consumeWindowInsets(
                                    if (chrome.useRail) {
                                        WindowInsets.safeDrawing.only(
                                            WindowInsetsSides.Start,
                                        )
                                    } else {
                                        WindowInsets(0, 0, 0, 0)
                                    },
                                ),
                        containerColor = containerColor,
                        contentWindowInsets =
                            if (showTopChrome) {
                                WindowInsets.safeDrawing.only(
                                    if (chrome.useRail) WindowInsetsSides.End else WindowInsetsSides.Horizontal,
                                )
                            } else {
                                WindowInsets(0, 0, 0, 0)
                            },
                        topBar = {
                            AnimatedVisibility(
                                visible = chrome.showTopBar,
                                enter =
                                    slideInVertically(spatialOffset) { -it } + expandVertically(spatialIntSize) +
                                        fadeIn(effectsFloat),
                                exit =
                                    slideOutVertically(spatialOffset) { -it } + shrinkVertically(spatialIntSize) +
                                        fadeOut(effectsFloat),
                            ) {
                                bar()
                            }
                        },
                        bottomBar = {
                            AnimatedVisibility(
                                visible = chrome.useBottomBar && barScroll.visible,
                                enter =
                                    slideInVertically(spatialOffset) { it } + expandVertically(spatialIntSize) +
                                        fadeIn(effectsFloat),
                                exit =
                                    slideOutVertically(spatialOffset) { it } + shrinkVertically(spatialIntSize) +
                                        fadeOut(effectsFloat),
                            ) {
                                CurfewNavigationBar(destination, onNavigate = navigation::navigate)
                            }
                        },
                    ) { padding ->
                        CurfewNavGraph(
                            navigation = navigation,
                            onBack = onBack,
                            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                        ) { entry ->
                            content(entry, bar.takeIf { compactKeyboard && entry == CurfewDestination.CheckIn })
                        }
                    }
                }
            }
        }
    }
}
