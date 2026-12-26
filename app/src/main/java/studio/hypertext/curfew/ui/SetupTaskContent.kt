package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.HingePolicy
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.SupportingPaneScaffold
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldValue
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Initial viewport can be restored by a host or supplied by screenshot fixtures.
internal val LocalTaskInitialScroll = staticCompositionLocalOf { 0 }

/** Structural layout mode selected for [SetupTaskContent] from container bounds and fold posture. */
private enum class SetupLayoutMode { TABLETOP, PAIRED, ART, STACKED }

/** Derived spacing, pane mode, and fold-hinge measurements for [SetupTaskContent]. */
private data class SetupPaneMetrics(
    val mode: SetupLayoutMode,
    val gutter: Dp,
    val topFoldHeight: Dp,
    val bottomFoldHeight: Dp,
    val foldGapHeight: Dp,
)

/**
 * Adaptive two-section task scaffold used by onboarding and setup routes. Uses [LookaheadScope],
 * `movableContentOf`, `animateBounds`, and [SupportingPaneScaffold] so transitions between paired,
 * stacked, and hinged layouts preserve live child state and animate without jumping. Pass [railArt]
 * when the task is only text and a button or two: beside the navigation rail its symbol then fills a
 * panel, instead of the buttons standing alone in a second column. Setup screens pass [centered]
 * so a short task sits in the middle of the window.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun SetupTaskContent(
    posture: Posture? = null,
    pairedMinWidth: Dp = CurfewBreakpoints.PairedSetupWidth,
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    railArt: Int? = null,
    centered: Boolean = false,
    introduction: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inDetailPane = LocalInSettingsDetailPane.current
    val adaptive = currentWindowAdaptiveInfoV2()
    val actualPosture = posture ?: adaptive.windowPosture
    val boundsTransform = curfewBoundsTransform()
    val effectsFloat = curfewEffectsSpec<Float>()
    var origin by remember { mutableStateOf(Offset.Zero) }

    val currentIntroduction by rememberUpdatedState(introduction)
    val currentContent by rememberUpdatedState(content)

    val purposeSlot =
        remember {
            movableContentOf { paired: Boolean, gutter: Dp ->
                SetupSlotColumn(
                    tag = "setup-purpose",
                    inDetailPane = inDetailPane,
                    paired = paired,
                    horizontalPadding = gutter,
                    verticalPadding = if (inDetailPane) CurfewSpacing.Compact else CurfewSpacing.Comfortable,
                    itemSpacing = CurfewSpacing.SheetPadding,
                    content = { currentIntroduction() },
                )
            }
        }
    val workSlot =
        remember {
            movableContentOf { paired: Boolean, gutter: Dp ->
                SetupSlotColumn(
                    tag = "setup-work",
                    inDetailPane = inDetailPane,
                    paired = paired,
                    horizontalPadding = gutter,
                    verticalPadding = CurfewSpacing.PaneGap,
                    itemSpacing = CurfewSpacing.PaneGap,
                    content = { currentContent() },
                )
            }
        }

    LookaheadScope {
        Column(Modifier.fillMaxSize().setupSafeArea(inDetailPane).setupRailSheet()) {
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onGloballyPositioned { coordinates ->
                        val nextOrigin = coordinates.positionInWindow()
                        if (origin != nextOrigin) origin = nextOrigin
                    },
            ) {
                val metrics =
                    rememberSetupPaneMetrics(
                        maxWidth = maxWidth,
                        maxHeight = maxHeight,
                        originY = origin.y,
                        posture = actualPosture,
                        pairedMinWidth = pairedMinWidth,
                        inDetailPane = inDetailPane,
                        hasRailArt = railArt != null,
                    )
                val isPaired = metrics.mode == SetupLayoutMode.PAIRED

                AnimatedContent(
                    targetState = metrics.mode,
                    transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
                    modifier = Modifier.fillMaxSize(),
                    label = "setup_layout_mode",
                ) { mode ->
                    when (mode) {
                        SetupLayoutMode.TABLETOP -> {
                            TabletopSetupLayout(
                                metrics = metrics,
                                boundsTransform = boundsTransform,
                                purposeSlot = { purposeSlot(false, metrics.gutter) },
                                workSlot = { workSlot(false, metrics.gutter) },
                            )
                        }

                        SetupLayoutMode.PAIRED -> {
                            PairedSetupLayout(
                                windowInfo = WindowAdaptiveInfo(adaptive.windowSizeClass, actualPosture),
                                maxWidth = maxWidth,
                                maxHeight = maxHeight,
                                boundsTransform = boundsTransform,
                                centered = centered,
                                purposeSlot = { purposeSlot(isPaired, metrics.gutter) },
                                workSlot = { workSlot(isPaired, metrics.gutter) },
                            )
                        }

                        SetupLayoutMode.ART -> {
                            SetupRailArtLayout(
                                art = requireNotNull(railArt),
                                viewport = maxHeight,
                                purposeSlot = { purposeSlot(false, metrics.gutter) },
                                workSlot = { workSlot(false, metrics.gutter) },
                            )
                        }

                        SetupLayoutMode.STACKED -> {
                            StackedSetupLayout(
                                viewport = maxHeight,
                                boundsTransform = boundsTransform,
                                centered = centered,
                                purposeSlot = { purposeSlot(false, metrics.gutter) },
                                workSlot = { workSlot(false, metrics.gutter) },
                            )
                        }
                    }
                }
            }
            if (bottomBar != null) SetupBottomBar(inDetailPane, bottomBar)
        }
    }
}

/**
 * Keeps the task's primary action fully on screen below the scrolling content. The parent column already
 * applies the navigation-bar and keyboard insets, so the action sits above them at every text size.
 */
@Composable
private fun SetupBottomBar(
    inDetailPane: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("setup-bottom-bar")) {
        val gutter =
            if (!inDetailPane && maxWidth < CurfewBreakpoints.NarrowContent) {
                CurfewSpacing.ScreenMargin
            } else {
                CurfewSpacing.Comfortable
            }
        val besideRail = LocalCurfewHasNavigationRail.current && !inDetailPane
        val alignment = if (inDetailPane) Alignment.TopStart else Alignment.TopCenter
        Column(
            Modifier
                .align(alignment)
                .setupColumnWidth(inDetailPane, paired = false)
                .padding(horizontal = gutter, vertical = CurfewSpacing.PaneGap),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.PaneGap),
            horizontalAlignment = if (besideRail) Alignment.End else Alignment.Start,
            content = content,
        )
    }
}

/**
 * Beside the navigation rail the task sits on one sheet that fills the pane, like the app's other
 * wide screens. Phones and the Settings detail sheet keep their own background.
 */
@Composable
internal fun Modifier.setupRailSheet(): Modifier =
    if (LocalCurfewHasNavigationRail.current && !LocalInSettingsDetailPane.current) {
        padding(
            start = CurfewSpacing.RailAdjacentStart,
            end = CurfewSpacing.Compact,
            bottom = CurfewSpacing.Compact,
        ).clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
    } else {
        this
    }

/** Resolves the setup layout mode, animated gutter, and horizontal fold heights for the active window. */
@Composable
private fun rememberSetupPaneMetrics(
    maxWidth: Dp,
    maxHeight: Dp,
    originY: Float,
    posture: Posture,
    pairedMinWidth: Dp,
    inDetailPane: Boolean,
    hasRailArt: Boolean,
): SetupPaneMetrics {
    val density = LocalDensity.current
    val spatialDp = curfewSpatialSpec<Dp>()
    val horizontalHinge =
        posture.hingeList
            .firstOrNull { !it.isVertical && (it.isSeparating || it.isOccluding) }
            .takeUnless { inDetailPane }
    val hasVerticalHinge = posture.hingeList.any { it.isVertical && (it.isSeparating || it.isOccluding) }
    val wideLandscape = maxWidth / density.fontScale.coerceAtLeast(1f) >= pairedMinWidth && maxWidth > maxHeight
    val wideBesideRail =
        LocalCurfewHasNavigationRail.current &&
            maxWidth / density.fontScale.coerceAtLeast(1f) >= CurfewPaneRatios.RailPairedSetupMinWidth
    val mode =
        when {
            horizontalHinge != null -> SetupLayoutMode.TABLETOP
            !inDetailPane && !hasVerticalHinge && hasRailArt && wideBesideRail -> SetupLayoutMode.ART
            !inDetailPane && (wideLandscape || wideBesideRail || hasVerticalHinge) -> SetupLayoutMode.PAIRED
            else -> SetupLayoutMode.STACKED
        }
    val baseGutter =
        if (!inDetailPane && maxWidth < CurfewBreakpoints.NarrowContent) {
            CurfewSpacing.ScreenMargin
        } else {
            CurfewSpacing.Comfortable
        }
    val gutter by animateDpAsState(baseGutter, spatialDp, label = "setup_gutter")
    if (horizontalHinge == null) {
        return SetupPaneMetrics(mode, gutter, topFoldHeight = 0.dp, bottomFoldHeight = 0.dp, foldGapHeight = 0.dp)
    }
    val totalHeightPx = with(density) { maxHeight.toPx() }
    val abovePx = (horizontalHinge.bounds.top - originY).coerceIn(0f, totalHeightPx)
    val belowPx = (horizontalHinge.bounds.bottom - originY).coerceIn(abovePx, totalHeightPx)
    return with(density) {
        SetupPaneMetrics(
            mode = mode,
            gutter = gutter,
            topFoldHeight = abovePx.toDp(),
            bottomFoldHeight = (totalHeightPx - belowPx).toDp(),
            foldGapHeight = (belowPx - abovePx).toDp(),
        )
    }
}

/** Applies outer safe-drawing insets for standalone screens while letting embedded detail sheets own edge margins. */
private fun Modifier.setupSafeArea(inDetailPane: Boolean): Modifier =
    if (inDetailPane) imePadding() else safeDrawingPadding().imePadding()

/** Keeps setup columns at a readable width, both on their own page and inside the Settings detail sheet. */
@Composable
private fun Modifier.setupColumnWidth(
    inDetailPane: Boolean,
    paired: Boolean,
): Modifier =
    when {
        inDetailPane -> widthIn(max = CurfewPaneRatios.DetailSetupMaxColumnWidth).fillMaxWidth()
        LocalCurfewHasNavigationRail.current -> fillMaxWidth()
        paired -> widthIn(max = CurfewPaneRatios.PairedSetupMaxColumnWidth).fillMaxWidth()
        else -> widthIn(max = CurfewPaneRatios.SingleSetupMaxColumnWidth).fillMaxWidth()
    }

/** Framed column slot shared by [SetupTaskContent]'s introduction and interactive form sections. */
@Composable
private fun SetupSlotColumn(
    tag: String,
    inDetailPane: Boolean,
    paired: Boolean,
    horizontalPadding: Dp,
    verticalPadding: Dp,
    itemSpacing: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val alignment = if (inDetailPane) Alignment.TopStart else Alignment.TopCenter
    Box(Modifier.fillMaxWidth().testTag(tag), contentAlignment = alignment) {
        Column(
            modifier =
                Modifier
                    .setupColumnWidth(inDetailPane, paired)
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalArrangement = Arrangement.spacedBy(itemSpacing),
            content = content,
        )
    }
}

/** Vertically scrollable pane with animated lookahead bounds for tabletop and paired columns. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LookaheadScope.SetupScrollablePane(
    boundsTransform: BoundsTransform,
    minHeight: Dp,
    fixedHeight: Dp? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable () -> Unit,
) {
    val sizeModifier = if (fixedHeight != null) Modifier.fillMaxWidth().height(fixedHeight) else Modifier.fillMaxSize()
    Box(
        sizeModifier
            .verticalScroll(rememberScrollState(LocalTaskInitialScroll.current))
            .heightIn(min = minHeight)
            .animateBounds(this, boundsTransform = boundsTransform),
        contentAlignment = contentAlignment,
    ) {
        content()
    }
}

/** Splits the introduction above and actions below a horizontal separating or occluding fold. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LookaheadScope.TabletopSetupLayout(
    metrics: SetupPaneMetrics,
    boundsTransform: BoundsTransform,
    purposeSlot: @Composable () -> Unit,
    workSlot: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        SetupScrollablePane(boundsTransform, minHeight = metrics.topFoldHeight, fixedHeight = metrics.topFoldHeight) {
            purposeSlot()
        }
        Spacer(Modifier.height(metrics.foldGapHeight))
        SetupScrollablePane(
            boundsTransform,
            minHeight = metrics.bottomFoldHeight,
            fixedHeight = metrics.bottomFoldHeight,
        ) {
            workSlot()
        }
    }
}

/** Places introduction and work panes side by side via [SupportingPaneScaffold], respecting vertical hinges. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun LookaheadScope.PairedSetupLayout(
    windowInfo: WindowAdaptiveInfo,
    maxWidth: Dp,
    maxHeight: Dp,
    boundsTransform: BoundsTransform,
    centered: Boolean,
    purposeSlot: @Composable () -> Unit,
    workSlot: @Composable () -> Unit,
) {
    val paneAlignment = Alignment.CenterStart.takeIf { centered } ?: Alignment.TopStart
    SupportingPaneScaffold(
        directive =
            calculatePaneScaffoldDirective(windowInfo, HingePolicy.AlwaysAvoid).copy(
                maxHorizontalPartitions = 2,
                defaultPanePreferredWidth = maxWidth / 2,
            ),
        value = ThreePaneScaffoldValue(PaneAdaptedValue.Expanded, PaneAdaptedValue.Expanded, PaneAdaptedValue.Hidden),
        mainPane = {
            AnimatedPane {
                SetupScrollablePane(boundsTransform, maxHeight, contentAlignment = paneAlignment) { purposeSlot() }
            }
        },
        supportingPane = {
            AnimatedPane {
                SetupScrollablePane(boundsTransform, maxHeight, contentAlignment = paneAlignment) { workSlot() }
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/** Stacks introduction above actions in one vertically scrollable column filling at least [viewport]. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LookaheadScope.StackedSetupLayout(
    viewport: Dp,
    boundsTransform: BoundsTransform,
    centered: Boolean,
    purposeSlot: @Composable () -> Unit,
    workSlot: @Composable () -> Unit,
) {
    Layout(
        content = {
            Box(Modifier.fillMaxWidth().animateBounds(this, boundsTransform = boundsTransform)) { purposeSlot() }
            Box(Modifier.fillMaxWidth().animateBounds(this, boundsTransform = boundsTransform)) { workSlot() }
        },
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState(LocalTaskInitialScroll.current)),
    ) { children, constraints ->
        val work = children[1].measure(constraints.copy(minHeight = 0))
        val purpose = children[0].measure(constraints.copy(minHeight = 0))
        val height = maxOf(viewport.roundToPx(), purpose.height + work.height)
        layout(constraints.maxWidth, height) {
            val top = ((height - purpose.height - work.height) / 2).takeIf { centered } ?: 0
            purpose.placeRelative(0, top)
            work.placeRelative(0, top + purpose.height)
        }
    }
}

/**
 * Hero icon tile, headline, and optional explanatory paragraph introducing a setup or settings task.
 */
@Composable
internal fun SetupIntroduction(
    icon: Int,
    title: String,
    body: String?,
) {
    if (!LocalSetupArtShown.current) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(
                painterResource(icon),
                null,
                modifier = Modifier.padding(CurfewSpacing.PaneGap).size(CurfewControls.FeatureIconSize),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
    Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.sectionHeading())
    if (body !=
        null
    ) {
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
