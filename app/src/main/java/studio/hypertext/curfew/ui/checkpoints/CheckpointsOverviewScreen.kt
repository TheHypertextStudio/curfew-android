package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.ui.CurfewBreakpoints
import studio.hypertext.curfew.ui.CurfewPaneRatios
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.CurfewSupportingPaneLayout
import studio.hypertext.curfew.ui.FoldableOverviewVariant
import studio.hypertext.curfew.ui.LocalCurfewContentStartPadding
import studio.hypertext.curfew.ui.LocalFoldableOverviewVariant
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec

/** Height threshold identifying wide unfolded landscape windows eligible for two-pane overview layouts. */
private val LandscapeFoldableMaxHeight = 760.dp

/**
 * The Checkpoints overview. Places any notification readiness prompt once in a compact top banner,
 * eliminates duplicate pane headings, and adapts between single-column compact phones, tall portrait
 * tablet hero sheets, book/tabletop hinge postures, and unfolded foldable landscape layouts.
 */
@Composable
internal fun CheckpointsOverviewScreen(
    state: CheckpointsOverviewUiState,
    actions: CheckpointsOverviewActions,
) {
    var selectedId by rememberSaveable { mutableStateOf(state.definitions.firstOrNull()?.id) }
    LaunchedEffect(state.definitions) {
        if (state.definitions.none { it.id == selectedId }) selectedId = state.definitions.firstOrNull()?.id
    }
    val selected = state.definitions.firstOrNull { it.id == selectedId }
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    val startPad = LocalCurfewContentStartPadding.current
    val foldableVariant = LocalFoldableOverviewVariant.current

    Column(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = state.alertSetupNeeded,
            enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
            exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = startPad,
                        end = CurfewSpacing.ScreenMargin,
                        top = CurfewSpacing.Tiny,
                        bottom = CurfewSpacing.Tight,
                    ),
            ) {
                ReadinessStatusBanner(actions.onOpenAlertSetup)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val isLandscapeFoldable = maxWidth > maxHeight && maxHeight < LandscapeFoldableMaxHeight
            val forceTwoPane =
                foldableVariant == FoldableOverviewVariant.TWO_PANE_LIST_RIGHT &&
                    isLandscapeFoldable &&
                    maxWidth >= CurfewBreakpoints.MediumWindow
            CurfewSupportingPaneLayout(
                compactContent = { CompactOverview(state, actions) },
                primaryPane = { SelectedCheckpointDetailPane(selected, state.definitions, actions) },
                supportingTitle = null,
                supportingPane = {
                    SupportingCheckpointList(
                        state = state,
                        selectedId = selected?.id,
                        onSelect = { selectedId = it.id },
                        actions = actions,
                    )
                },
                mediumSupportingStrip = {
                    MediumCheckpointStrip(
                        definitions = state.definitions,
                        selectedId = selected?.id,
                        onSelect = { selectedId = it.id },
                        onToggle = actions.onToggle,
                    )
                },
                forceTwoPaneAtMediumWidth = forceTwoPane,
            )
        }
    }
}

/** Single-column phone layout: next-up hero stage followed by adaptive checkpoint cards. */
@Composable
private fun CompactOverview(
    state: CheckpointsOverviewUiState,
    actions: CheckpointsOverviewActions,
) {
    val bottomInset =
        WindowInsets.safeDrawing
            .only(WindowInsetsSides.Bottom)
            .asPaddingValues()
            .calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = LocalCurfewContentStartPadding.current,
                end = CurfewSpacing.ScreenMargin,
                top = CurfewSpacing.Tight,
                bottom = CurfewSpacing.ListBottomBreath + bottomInset,
            ),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.CardGap),
    ) {
        item(key = "hero") { NextUpHeroStage(state.definitions, actions) }
        items(state.definitions, key = { it.id }) { definition ->
            Box(Modifier.animateItem()) {
                CheckpointSummaryCard(
                    definition = definition,
                    selected = false,
                    onClick = { actions.onEdit(definition) },
                    onToggle = { enabled -> actions.onToggle(definition, enabled) },
                )
            }
        }
    }
}

/** Vertical supporting-pane list for expanded widths: selectable checkpoint cards without duplicate header. */
@Composable
private fun SupportingCheckpointList(
    state: CheckpointsOverviewUiState,
    selectedId: String?,
    onSelect: (CheckpointDefinition) -> Unit,
    actions: CheckpointsOverviewActions,
) {
    val bottomInset =
        WindowInsets.safeDrawing
            .only(WindowInsetsSides.Bottom)
            .asPaddingValues()
            .calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = CurfewSpacing.SectionPadding + bottomInset),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
    ) {
        items(state.definitions, key = { it.id }) { definition ->
            Box(Modifier.animateItem()) {
                CheckpointSummaryCard(
                    definition = definition,
                    selected = definition.id == selectedId,
                    onClick = { onSelect(definition) },
                    onToggle = { enabled -> actions.onToggle(definition, enabled) },
                )
            }
        }
    }
}

/** Horizontal supporting strip for medium and tabletop windows. */
@Composable
private fun MediumCheckpointStrip(
    definitions: List<CheckpointDefinition>,
    selectedId: String?,
    onSelect: (CheckpointDefinition) -> Unit,
    onToggle: (CheckpointDefinition, Boolean) -> Unit,
) {
    if (definitions.isEmpty()) return
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
        contentPadding = PaddingValues(bottom = CurfewSpacing.Tight),
    ) {
        items(definitions, key = { it.id }) { definition ->
            CheckpointSummaryCard(
                definition = definition,
                selected = definition.id == selectedId,
                onClick = { onSelect(definition) },
                onToggle = { enabled -> onToggle(definition, enabled) },
                modifier = Modifier.width(CurfewPaneRatios.MediumStripCardWidth),
            )
        }
    }
}
