package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** Active pane arrangement resolved from live container width and foldable hinge posture. */
private enum class PaneLayoutMode { COMPACT, MEDIUM, EXPANDED, TABLETOP }

/** Animated measurements, backdrop colors, and hinge-aware pane metrics for [CurfewSupportingPaneLayout]. */
private data class SupportingPaneMetrics(
    val mode: PaneLayoutMode,
    val backdrop: Color,
    val startPad: Dp,
    val paneGap: Dp,
    val primaryWeight: Float,
    val secondaryWeight: Float,
    val topFoldHeight: Dp,
    val foldGapHeight: Dp,
)

/** Computes smoothly animated spacing, colors, and hinge-aware layout metrics for supporting panes. */
@Composable
private fun rememberSupportingPaneMetrics(
    maxWidth: Dp,
    hasMediumStrip: Boolean,
    forceTwoPaneAtMediumWidth: Boolean,
    allowWidePanes: Boolean,
    containerTopPx: Float,
    containerLeftPx: Float,
): SupportingPaneMetrics {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val startPad = LocalCurfewContentStartPadding.current
    val posture = LocalCurfewPosture.current ?: currentWindowAdaptiveInfoV2().windowPosture
    val spatialDp = curfewSpatialSpec<Dp>()
    val verticalHinge = posture.hingeList.firstOrNull { it.isVertical && (it.isSeparating || it.isOccluding) }
    val horizontalHinge = posture.hingeList.firstOrNull { !it.isVertical && (it.isSeparating || it.isOccluding) }
    val mode =
        when {
            !allowWidePanes -> PaneLayoutMode.COMPACT
            horizontalHinge != null && hasMediumStrip -> PaneLayoutMode.TABLETOP
            verticalHinge != null -> PaneLayoutMode.EXPANDED
            maxWidth >= CurfewBreakpoints.ExpandedWindow -> PaneLayoutMode.EXPANDED
            forceTwoPaneAtMediumWidth && maxWidth >= CurfewBreakpoints.MediumWindow -> PaneLayoutMode.EXPANDED
            maxWidth >= CurfewBreakpoints.MediumWindow && hasMediumStrip -> PaneLayoutMode.MEDIUM
            else -> PaneLayoutMode.COMPACT
        }
    val backdrop by animateColorAsState(scheme.surfaceContainer, curfewEffectsSpec(), label = "supporting_backdrop")
    val hingeWidthDp = with(density) { (verticalHinge?.bounds?.width ?: 0f).toDp() }
    val paneGap by animateDpAsState(
        targetValue =
            if (mode == PaneLayoutMode.EXPANDED &&
                hingeWidthDp > CurfewSpacing.PaneGap
            ) {
                hingeWidthDp
            } else {
                CurfewSpacing.PaneGap
            },
        animationSpec = spatialDp,
        label = "supporting_pane_gap",
    )
    val availableWidthPx = with(density) { maxWidth.toPx() }
    val verticalSplitFraction =
        if (verticalHinge != null && availableWidthPx > 0f) {
            ((verticalHinge.bounds.left - containerLeftPx) / availableWidthPx).coerceIn(0.42f, 0.65f)
        } else {
            CurfewPaneRatios.SUPPORTING_PRIMARY_WEIGHT
        }
    val topFoldHeight =
        if (horizontalHinge != null) {
            with(density) { (horizontalHinge.bounds.top - containerTopPx).coerceAtLeast(180f).toDp() }
        } else {
            0.dp
        }
    val foldGapHeight =
        if (horizontalHinge != null) {
            with(density) { horizontalHinge.bounds.height.toDp() }.coerceAtLeast(CurfewSpacing.Compact)
        } else {
            0.dp
        }
    return SupportingPaneMetrics(
        mode = mode,
        backdrop = backdrop,
        startPad = startPad,
        paneGap = paneGap,
        primaryWeight = verticalSplitFraction,
        secondaryWeight = 1f - verticalSplitFraction,
        topFoldHeight = topFoldHeight,
        foldGapHeight = foldGapHeight,
    )
}

/**
 * Reusable Material 3 Expressive supporting-pane layout with live [LookaheadScope] reflow and
 * foldable hinge posture support.
 *
 * - Expanded (`>= 840 dp`, book posture, or medium widths when [forceTwoPaneAtMediumWidth] is true):
 *   [primaryPane] fills a rounded `surface` sheet on the left while [supportingPane] renders on
 *   the right under optional [supportingTitle], leaving a clear gap across vertical hinges.
 * - Tabletop (horizontal separating/occluding hinge): keeps [primaryPane] strictly above the
 *   hinge and [mediumSupportingStrip] cleanly below the hinge.
 * - Medium (`600..839 dp`): [primaryPane] sits above [mediumSupportingStrip].
 * - Compact (`< 600 dp`, or any width when [allowWidePanes] is false): [compactContent] renders
 *   inside a cross-fading slot.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun CurfewSupportingPaneLayout(
    compactContent: @Composable () -> Unit,
    primaryPane: @Composable () -> Unit,
    supportingPane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supportingTitle: String? = null,
    mediumSupportingStrip: (@Composable () -> Unit)? = null,
    forceTwoPaneAtMediumWidth: Boolean = false,
    allowWidePanes: Boolean = true,
) {
    val currentCompact by rememberUpdatedState(compactContent)
    val currentPrimary by rememberUpdatedState(primaryPane)
    val currentSupporting by rememberUpdatedState(supportingPane)
    val currentTitle by rememberUpdatedState(supportingTitle)
    val currentMediumStrip by rememberUpdatedState(mediumSupportingStrip)
    var containerTopPx by remember { mutableFloatStateOf(0f) }
    var containerLeftPx by remember { mutableFloatStateOf(0f) }

    val effectsFloat = curfewEffectsSpec<Float>()
    val boundsTransform = curfewBoundsTransform()

    val primarySlot =
        remember {
            movableContentOf {
                val corners by animateDpAsState(CurfewRadii.Sheet, curfewSpatialSpec(), label = "primary_sheet_corners")
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(corners),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Box(Modifier.fillMaxSize()) { currentPrimary() }
                }
            }
        }
    val supportingSlot = remember { movableContentOf { currentSupporting() } }
    val stripSlot =
        remember {
            movableContentOf {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .safeBottomInsetPadding()
                            .padding(bottom = CurfewSpacing.Tight),
                ) {
                    currentMediumStrip?.invoke()
                }
            }
        }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInWindow()
                    containerTopPx = pos.y
                    containerLeftPx = pos.x
                },
    ) {
        val metrics =
            rememberSupportingPaneMetrics(
                maxWidth = maxWidth,
                hasMediumStrip = currentMediumStrip != null,
                forceTwoPaneAtMediumWidth = forceTwoPaneAtMediumWidth,
                allowWidePanes = allowWidePanes,
                containerTopPx = containerTopPx,
                containerLeftPx = containerLeftPx,
            )
        AnimatedContent(
            targetState = metrics.mode == PaneLayoutMode.COMPACT,
            transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
            label = "supporting_compact_wide",
        ) { isCompact ->
            if (isCompact) {
                currentCompact()
            } else {
                LookaheadScope {
                    when (metrics.mode) {
                        PaneLayoutMode.EXPANDED -> {
                            ExpandedSupportingLayout(
                                metrics,
                                currentTitle,
                                boundsTransform,
                                primarySlot,
                                supportingSlot,
                            )
                        }

                        PaneLayoutMode.TABLETOP -> {
                            TabletopSupportingLayout(metrics, boundsTransform, primarySlot, stripSlot)
                        }

                        else -> {
                            MediumSupportingLayout(metrics, boundsTransform, primarySlot, stripSlot)
                        }
                    }
                }
            }
        }
    }
}

/** Side-by-side expanded pane layout inside a [LookaheadScope]. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LookaheadScope.ExpandedSupportingLayout(
    metrics: SupportingPaneMetrics,
    supportingTitle: String?,
    boundsTransform: BoundsTransform,
    primarySlot: @Composable () -> Unit,
    supportingSlot: @Composable () -> Unit,
) {
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    Row(
        modifier =
            Modifier
                .fillMaxSize()
                .background(metrics.backdrop)
                .padding(start = metrics.startPad, end = CurfewSpacing.ScreenMargin, top = CurfewSpacing.Tiny),
        horizontalArrangement = Arrangement.spacedBy(metrics.paneGap),
    ) {
        Box(
            modifier =
                Modifier
                    .weight(metrics.primaryWeight)
                    .fillMaxHeight()
                    .safeBottomInsetPadding()
                    .padding(bottom = CurfewSpacing.Compact)
                    .animateBounds(lookaheadScope = this@ExpandedSupportingLayout, boundsTransform = boundsTransform),
        ) {
            primarySlot()
        }
        Column(
            modifier =
                Modifier
                    .weight(metrics.secondaryWeight)
                    .fillMaxHeight()
                    .animateBounds(lookaheadScope = this@ExpandedSupportingLayout, boundsTransform = boundsTransform),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
        ) {
            AnimatedVisibility(
                visible = supportingTitle != null,
                enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
            ) {
                Text(
                    text = supportingTitle.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(start = CurfewSpacing.Tiny, top = CurfewSpacing.Tiny),
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { supportingSlot() }
        }
    }
}

/** Top-sheet and bottom-strip medium layout inside a [LookaheadScope]. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LookaheadScope.MediumSupportingLayout(
    metrics: SupportingPaneMetrics,
    boundsTransform: BoundsTransform,
    primarySlot: @Composable () -> Unit,
    stripSlot: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(metrics.backdrop)
                .padding(start = metrics.startPad, end = CurfewSpacing.ScreenMargin, top = CurfewSpacing.Tiny),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
    ) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .animateBounds(lookaheadScope = this@MediumSupportingLayout, boundsTransform = boundsTransform),
        ) {
            primarySlot()
        }
        stripSlot()
    }
}

/** Horizontal hinge tabletop layout placing the primary sheet above the fold and controls below it. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LookaheadScope.TabletopSupportingLayout(
    metrics: SupportingPaneMetrics,
    boundsTransform: BoundsTransform,
    primarySlot: @Composable () -> Unit,
    stripSlot: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(metrics.backdrop)
                .padding(start = metrics.startPad, end = CurfewSpacing.ScreenMargin, top = CurfewSpacing.Tiny),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(metrics.topFoldHeight)
                    .animateBounds(lookaheadScope = this@TabletopSupportingLayout, boundsTransform = boundsTransform),
        ) {
            primarySlot()
        }
        Spacer(Modifier.height(metrics.foldGapHeight))
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .animateBounds(lookaheadScope = this@TabletopSupportingLayout, boundsTransform = boundsTransform),
        ) {
            stripSlot()
        }
    }
}
