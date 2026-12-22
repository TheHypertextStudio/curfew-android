package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.HingeInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.ThemePalette

/** Minimum left-pane fraction when splitting across a foldable vertical hinge. */
private const val HINGE_MIN_LIST_FRACTION = 0.34f

/** Maximum left-pane fraction when splitting across a foldable vertical hinge. */
private const val HINGE_MAX_LIST_FRACTION = 0.48f

/**
 * Categories selectable inside the Settings List-Detail master pane.
 */
internal enum class SettingsCategory {
    CHECK_IN,
    ALARM_SETUP,
    BEDTIME_PROTECTION,
    APPEARANCE,
    ACCOUNT,
}

/**
 * Immutable summary values rendered by [CurfewSettingsListDetailScreen].
 */
internal data class SettingsScreenState(
    val conditionLabel: String?,
    val conditionVerified: Boolean,
    val readinessComplete: Boolean,
    val signedIn: Boolean,
    val accountLabel: String? = null,
    val accountSyncPaused: Boolean = false,
    val enforcementSummary: String?,
    val appearance: AppearanceSettings,
    val supportsWallpaperColors: Boolean,
)

/**
 * Grouped navigation and preference callbacks owned by the Settings route host.
 */
internal data class SettingsScreenActions(
    val onAppearance: () -> Unit,
    val onCheckIn: () -> Unit,
    val onReadiness: () -> Unit,
    val onBedtimeProtection: () -> Unit,
    val onCheckpoints: () -> Unit,
    val onAccount: () -> Unit,
    val onThemePaletteChange: (ThemePalette) -> Unit,
)

/** Derived List-Detail layout metrics computed from live container bounds and vertical fold hinge. */
private data class SettingsPaneMetrics(
    val showListDetail: Boolean,
    val backdrop: Color,
    val startPad: Dp,
    val paneGap: Dp,
    val listWidth: Dp,
    val hingeLeftFraction: Float?,
)

/** The separating vertical fold Settings splits along, if the window has one. */
@Composable
private fun settingsVerticalHinge(): HingeInfo? {
    val posture = LocalCurfewPosture.current ?: currentWindowAdaptiveInfoV2().windowPosture
    return posture.hingeList.firstOrNull { it.isVertical && (it.isSeparating || it.isOccluding) }
}

/**
 * Whether a Settings section with its own destination opens beside the Settings list in content
 * [contentWidth] wide. It needs the navigation rail, which first-run setup hides: Account can open
 * during setup, before there are any settings to list.
 */
@Composable
internal fun settingsSectionOpensBesideList(contentWidth: Dp): Boolean =
    LocalCurfewHasNavigationRail.current &&
        (settingsVerticalHinge() != null || contentWidth >= CurfewBreakpoints.SettingsListDetailMinWidth)

/**
 * A Settings section with its own destination, such as Appearance or Account. Where the Settings
 * list fits beside it, [besideList] draws both; anywhere narrower, [page] draws the section alone.
 */
@Composable
internal fun SettingsSectionPage(
    besideList: @Composable () -> Unit,
    page: @Composable () -> Unit,
) {
    val effectsFloat = curfewEffectsSpec<Float>()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = settingsSectionOpensBesideList(maxWidth),
            transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
            label = "settings_section_page",
        ) { beside ->
            if (beside) besideList() else page()
        }
    }
}

/**
 * Canonical Material 3 Preferences screen with List-Detail adaptation.
 *
 * - Compact/Medium (`< 660 dp` content width with no vertical hinge): aligns grouped preference
 *   cards flush with [LocalCurfewContentStartPadding] so row icons line up under the `"Settings"`
 *   top bar title, pushing sub-screens (including [CurfewDestination.Appearance]) on tap.
 * - Expanded / Book Posture (`>= 660 dp` content width or separating vertical hinge): renders a
 *   selectable left preference list beside a rounded right detail sheet inside a [LookaheadScope],
 *   opened on [initialCategory] when the caller names one.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun CurfewSettingsListDetailScreen(
    state: SettingsScreenState,
    actions: SettingsScreenActions,
    initialCategory: SettingsCategory? = null,
    detailContent: (@Composable (SettingsCategory) -> Unit)? = null,
) {
    val verticalHinge = settingsVerticalHinge()
    var selectedCategory by rememberSaveable {
        mutableStateOf(
            initialCategory
                ?: if (detailContent != null) SettingsCategory.CHECK_IN else SettingsCategory.APPEARANCE,
        )
    }
    var containerLeftPx by remember { mutableFloatStateOf(0f) }

    val (primaryItems, accountItem) = rememberSettingsPreferenceItems(state, actions)
    val currentState by rememberUpdatedState(state)
    val currentActions by rememberUpdatedState(actions)
    val currentDetailContent by rememberUpdatedState(detailContent)
    val detailSlot =
        remember {
            movableContentOf { category: SettingsCategory ->
                SettingsDetailPane(
                    category = category,
                    state = currentState,
                    onThemePaletteChange = currentActions.onThemePaletteChange,
                    externalDetail = currentDetailContent,
                )
            }
        }

    val effectsFloat = curfewEffectsSpec<Float>()
    val boundsTransform = curfewBoundsTransform()

    LookaheadScope {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { coordinates ->
                    val left = coordinates.positionInWindow().x
                    if (containerLeftPx != left) containerLeftPx = left
                },
        ) {
            val metrics = rememberSettingsPaneMetrics(maxWidth, containerLeftPx, verticalHinge)
            AnimatedContent(
                targetState = metrics.showListDetail,
                transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
                modifier = Modifier.fillMaxSize(),
                label = "settings_pane_mode",
            ) { twoPane ->
                if (!twoPane) {
                    SinglePaneSettingsList(primaryItems, accountItem, metrics.startPad)
                } else {
                    ExpandedSettingsListDetail(
                        metrics = metrics,
                        boundsTransform = boundsTransform,
                        primaryItems = primaryItems,
                        accountItem = accountItem,
                        selectedCategory = selectedCategory,
                        hasExternalDetail = currentDetailContent != null,
                        onSelectCategory = { selectedCategory = it },
                        detailSlot = detailSlot,
                    )
                }
            }
        }
    }
}

/** Computes responsive List-Detail mode, animated backdrop, gutter, and hinge split metrics. */
@Composable
private fun rememberSettingsPaneMetrics(
    maxWidth: Dp,
    containerLeftPx: Float,
    verticalHinge: HingeInfo?,
): SettingsPaneMetrics {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val spatialDp = curfewSpatialSpec<Dp>()
    val startPad = LocalCurfewContentStartPadding.current
    val backdrop by animateColorAsState(scheme.surfaceContainer, curfewEffectsSpec(), label = "settings_backdrop")
    val hingeWidthDp = with(density) { (verticalHinge?.bounds?.width ?: 0f).toDp() }
    val paneGap by animateDpAsState(
        targetValue = if (hingeWidthDp > CurfewSpacing.PaneGap) hingeWidthDp else CurfewSpacing.PaneGap,
        animationSpec = spatialDp,
        label = "settings_pane_gap",
    )
    val availableWidthPx = with(density) { maxWidth.toPx() }
    val hingeLeftFraction =
        if (verticalHinge != null && availableWidthPx > 0f) {
            ((verticalHinge.bounds.left - containerLeftPx) / availableWidthPx)
                .coerceIn(HINGE_MIN_LIST_FRACTION, HINGE_MAX_LIST_FRACTION)
        } else {
            null
        }
    val listWidth =
        (maxWidth * CurfewPaneRatios.SETTINGS_LIST_WEIGHT)
            .coerceIn(CurfewPaneRatios.SettingsListMinWidth, CurfewPaneRatios.SettingsListMaxWidth)
    return SettingsPaneMetrics(
        showListDetail = verticalHinge != null || maxWidth >= CurfewBreakpoints.SettingsListDetailMinWidth,
        backdrop = backdrop,
        startPad = startPad,
        paneGap = paneGap,
        listWidth = listWidth,
        hingeLeftFraction = hingeLeftFraction,
    )
}

/** Two-pane Material 3 List-Detail Settings layout with a left category rail and right rounded sheet. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LookaheadScope.ExpandedSettingsListDetail(
    metrics: SettingsPaneMetrics,
    boundsTransform: BoundsTransform,
    primaryItems: List<SettingsPreferenceItem>,
    accountItem: SettingsPreferenceItem,
    selectedCategory: SettingsCategory,
    hasExternalDetail: Boolean,
    onSelectCategory: (SettingsCategory) -> Unit,
    detailSlot: @Composable (SettingsCategory) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxSize()
                .background(metrics.backdrop)
                .padding(start = metrics.startPad, end = CurfewSpacing.ScreenMargin, top = CurfewSpacing.Tiny),
        horizontalArrangement = Arrangement.spacedBy(metrics.paneGap),
    ) {
        SettingsListPane(
            modifier =
                Modifier
                    .settingsListPaneWidth(this, metrics)
                    .fillMaxHeight()
                    .animateBounds(this@ExpandedSettingsListDetail, boundsTransform = boundsTransform),
            primaryItems = primaryItems,
            accountItem = accountItem,
            selectedCategory = selectedCategory,
            hasExternalDetail = hasExternalDetail,
            onSelectCategory = onSelectCategory,
        )
        Surface(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .safeBottomInsetPadding()
                    .padding(bottom = CurfewSpacing.Compact)
                    .animateBounds(this@ExpandedSettingsListDetail, boundsTransform = boundsTransform),
            shape = RoundedCornerShape(CurfewRadii.Sheet),
            color = scheme.surface,
        ) {
            detailSlot(selectedCategory)
        }
    }
}

/** Applies either hinge-aligned weight or clamped canonical list width to the Settings master pane. */
private fun Modifier.settingsListPaneWidth(
    rowScope: RowScope,
    metrics: SettingsPaneMetrics,
): Modifier =
    with(rowScope) {
        metrics.hingeLeftFraction?.let { weight(it) } ?: width(metrics.listWidth)
    }

/** Scrollable left preference list inside [ExpandedSettingsListDetail]. */
@Composable
private fun SettingsListPane(
    modifier: Modifier,
    primaryItems: List<SettingsPreferenceItem>,
    accountItem: SettingsPreferenceItem,
    selectedCategory: SettingsCategory,
    hasExternalDetail: Boolean,
    onSelectCategory: (SettingsCategory) -> Unit,
) {
    Column(
        modifier =
            modifier
                .verticalScroll(rememberScrollState())
                .safeBottomInsetPadding()
                .padding(bottom = CurfewSpacing.Comfortable),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
    ) {
        primaryItems.forEach { item ->
            SettingsListDetailRow(
                item = item,
                selected = item.category != null && item.category == selectedCategory,
                onClick = { activateSettingsItem(item, hasExternalDetail, onSelectCategory) },
            )
        }
        Spacer(Modifier.height(CurfewSpacing.Compact))
        SettingsListDetailRow(
            item = accountItem,
            selected = accountItem.category == selectedCategory,
            onClick = { activateSettingsItem(accountItem, hasExternalDetail, onSelectCategory) },
        )
    }
}

/** Selects the item in the right detail pane when supported, or pushes its standalone route. */
private fun activateSettingsItem(
    item: SettingsPreferenceItem,
    hasExternalDetail: Boolean,
    onSelectCategory: (SettingsCategory) -> Unit,
) {
    val category = item.category
    when {
        category == null -> item.onNavigate()
        category == SettingsCategory.APPEARANCE || hasExternalDetail -> onSelectCategory(category)
        else -> item.onNavigate()
    }
}

/** Scrollable single-column Settings list flush-aligned to [startPad] on phones and medium widths. */
@Composable
private fun SinglePaneSettingsList(
    primaryItems: List<SettingsPreferenceItem>,
    accountItem: SettingsPreferenceItem,
    startPad: Dp,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(LocalTaskInitialScroll.current))
                .safeBottomInsetPadding()
                .padding(
                    start = startPad,
                    end = CurfewSpacing.ScreenMargin,
                    top = CurfewSpacing.Compact,
                    bottom = CurfewSpacing.Comfortable,
                ),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Comfortable),
    ) {
        Surface(shape = MaterialTheme.shapes.large, color = scheme.surfaceContainerLow) {
            Column {
                primaryItems.forEach { item ->
                    SettingRow(item.title, item.detail, item.icon, item.onNavigate)
                }
            }
        }
        Surface(shape = MaterialTheme.shapes.large, color = scheme.surfaceContainerLow) {
            SettingRow(accountItem.title, accountItem.detail, accountItem.icon, accountItem.onNavigate)
        }
    }
}
