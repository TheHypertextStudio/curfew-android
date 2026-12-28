package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZoneContext
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.CheckpointScheduler
import studio.hypertext.curfew.checkpoint.QuestionDraft
import studio.hypertext.curfew.checkpoint.from
import studio.hypertext.curfew.ui.CurfewAlpha
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewPaneRatios
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.FoldableOverviewVariant
import studio.hypertext.curfew.ui.LocalCurfewPosture
import studio.hypertext.curfew.ui.LocalFoldableOverviewVariant
import studio.hypertext.curfew.ui.circularBadge
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.currentInstant
import studio.hypertext.curfew.ui.describeCue
import studio.hypertext.curfew.ui.describeHeroSchedule
import studio.hypertext.curfew.ui.describeQuestionMeta
import studio.hypertext.curfew.ui.describeWeekdays
import studio.hypertext.curfew.ui.safeBottomInsetPadding

/** Width above which [FoldableOverviewVariant.HERO_LEFT_QUESTIONS_RIGHT] splits hero and questions horizontally. */
private val SplitDetailMinWidth = 640.dp

/** Height ceiling marking unfolded landscape foldables that need side-by-side or compact hero density. */
private val FoldableLandscapeHeightCeiling = 620.dp

/** Minimum height indicating tall portrait tablets where the hero stage expands to anchor the page. */
private val TallPortraitMinHeight = 760.dp

/** Expanded width ratio assigned to the hero card in side-by-side foldable Variant A layout. */
private const val HERO_LEFT_SPLIT_WEIGHT = 0.46f

/** Remaining width ratio assigned to the questions list in side-by-side foldable Variant A layout. */
private const val QUESTIONS_RIGHT_SPLIT_WEIGHT = 0.54f

/** Tall dot-matrix height giving visual weight to the expanded portrait tablet hero stage. */
private val TallPortraitDotHeight = 84.dp

/** Compact dot-matrix height keeping 1 full + 1 partial question visible on short foldable panes. */
private val CompactFoldableDotHeight = 40.dp

/** Standard dot-matrix height on expanded desktop/tablet landscape overview cards. */
private val StandardDetailDotHeight = 60.dp

/**
 * Primary-pane detail view adapting across expanded tablets, tall portrait tablets, unfolded
 * foldable landscape Variant A / Variant B, and tabletop hinge postures.
 */
@Composable
internal fun SelectedCheckpointDetailPane(
    selected: CheckpointDefinition?,
    allDefinitions: List<CheckpointDefinition>,
    actions: CheckpointsOverviewActions,
) {
    val effectsFloat = curfewEffectsSpec<Float>()
    val spatialDp = curfewSpatialSpec<Dp>()
    val foldableVariant = LocalFoldableOverviewVariant.current
    val posture = LocalCurfewPosture.current ?: currentWindowAdaptiveInfoV2().windowPosture
    val hasHorizontalHinge = posture.hingeList.any { !it.isVertical && (it.isSeparating || it.isOccluding) }
    val hasVerticalHinge = posture.hingeList.any { it.isVertical && (it.isSeparating || it.isOccluding) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isShortFoldableSheet = !hasHorizontalHinge && maxHeight < FoldableLandscapeHeightCeiling
        val useSideBySideHeroAndQuestions =
            isShortFoldableSheet &&
                maxWidth >= SplitDetailMinWidth &&
                foldableVariant == FoldableOverviewVariant.HERO_LEFT_QUESTIONS_RIGHT
        val isCompactHeroAndListRight =
            isShortFoldableSheet &&
                (foldableVariant == FoldableOverviewVariant.TWO_PANE_LIST_RIGHT || hasVerticalHinge)
        val isTallPortrait = !hasHorizontalHinge && maxHeight >= TallPortraitMinHeight && maxHeight > maxWidth
        val compactSpacing = isCompactHeroAndListRight || hasHorizontalHinge
        val horizontalPad by animateDpAsState(
            when {
                useSideBySideHeroAndQuestions -> CurfewSpacing.ScreenMargin
                compactSpacing -> CurfewSpacing.ScreenMargin
                else -> CurfewSpacing.SheetPadding
            },
            spatialDp,
            label = "detail_pad_x",
        )
        val verticalPad by animateDpAsState(
            when {
                compactSpacing -> CurfewSpacing.Compact
                isTallPortrait -> CurfewSpacing.SectionPadding
                else -> CurfewSpacing.SheetPadding
            },
            spatialDp,
            label = "detail_pad_y",
        )
        val dotHeight by animateDpAsState(
            when {
                hasHorizontalHinge -> 0.dp
                isCompactHeroAndListRight || useSideBySideHeroAndQuestions -> CompactFoldableDotHeight
                isTallPortrait -> TallPortraitDotHeight
                else -> StandardDetailDotHeight
            },
            spatialDp,
            label = "detail_dot_height",
        )

        AnimatedContent(
            targetState = selected,
            contentKey = { it?.id },
            transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
            label = "selected_checkpoint_detail",
        ) { definition ->
            if (definition == null) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .safeBottomInsetPadding()
                        .padding(CurfewSpacing.ScreenMargin),
                ) {
                    NextUpHeroStage(allDefinitions, actions)
                }
            } else if (useSideBySideHeroAndQuestions) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(CurfewSpacing.Compact),
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                ) {
                    DetailHeroStage(
                        selected = definition,
                        actions = actions,
                        horizontalPadding = horizontalPad,
                        verticalPadding = CurfewSpacing.Compact,
                        dotHeight = dotHeight,
                        isTallHero = false,
                        isCompactHero = true,
                        scrollable = true,
                        compactActionsRow = true,
                        modifier = Modifier.weight(HERO_LEFT_SPLIT_WEIGHT).fillMaxHeight(),
                    )
                    Column(
                        modifier =
                            Modifier
                                .weight(QUESTIONS_RIGHT_SPLIT_WEIGHT)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = CurfewSpacing.Tiny, vertical = CurfewSpacing.Tiny),
                        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap),
                    ) {
                        QuestionsDetailSection(definition, compactSpacing = false)
                    }
                }
            } else {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = CurfewSpacing.ScreenMargin),
                    verticalArrangement =
                        Arrangement.spacedBy(if (compactSpacing) CurfewSpacing.Compact else CurfewSpacing.PaneGap),
                ) {
                    if (hasHorizontalHinge) {
                        TabletopHeroBar(
                            selected = definition,
                            actions = actions,
                            horizontalPadding = horizontalPad,
                        )
                    } else {
                        DetailHeroStage(
                            selected = definition,
                            actions = actions,
                            horizontalPadding = horizontalPad,
                            verticalPadding = verticalPad,
                            dotHeight = dotHeight,
                            isTallHero = isTallPortrait,
                            isCompactHero = isCompactHeroAndListRight,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
                        verticalArrangement =
                            Arrangement.spacedBy(if (compactSpacing) CurfewSpacing.Tight else CurfewSpacing.ListRowGap),
                    ) {
                        QuestionsDetailSection(definition, compactSpacing = compactSpacing)
                    }
                }
            }
        }
    }
}

/** Questions heading and card list shared across stacked and side-by-side foldable detail layouts. */
@Composable
private fun QuestionsDetailSection(
    selected: CheckpointDefinition,
    compactSpacing: Boolean,
) {
    Text(
        pluralStringResource(R.plurals.checkpoint_question_count, selected.questions.size, selected.questions.size),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    selected.questions.forEachIndexed { idx, question ->
        DetailQuestionRow(idx + 1, QuestionDraft.from(question), compactSpacing = compactSpacing)
    }
}

/** Tinted gradient hero card showing rhythm strip, emphasized typography, metadata, and actions. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DetailHeroStage(
    selected: CheckpointDefinition,
    actions: CheckpointsOverviewActions,
    horizontalPadding: Dp,
    verticalPadding: Dp,
    dotHeight: Dp,
    isTallHero: Boolean,
    isCompactHero: Boolean,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    compactActionsRow: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val scheduler = CheckpointScheduler()
    val zone = TimeZoneContext.System.currentTimeZone()
    val nextInstant = if (selected.enabled) scheduler.next(selected, currentInstant(), zone) else null
    val dayLabel = nextInstant?.let { describeNextDayLabel(it, zone) }
    val timeLabel = describeHeroSchedule(selected.schedule)
    val timeStyle =
        when {
            isCompactHero -> {
                MaterialTheme.typography.headlineLargeEmphasized
            }

            isTallHero && selected.schedule is CheckpointSchedule.Fixed -> {
                MaterialTheme.typography.displayLargeEmphasized
            }

            isTallHero -> {
                MaterialTheme.typography.displayMediumEmphasized
            }

            selected.schedule is CheckpointSchedule.Fixed -> {
                MaterialTheme.typography.displayMediumEmphasized
            }

            else -> {
                MaterialTheme.typography.displaySmallEmphasized
            }
        }.copy(fontFeatureSettings = "tnum")
    val stageBrush =
        Brush.verticalGradient(
            0f to scheme.primaryContainer,
            1f to scheme.secondaryContainer.copy(alpha = CurfewAlpha.ELEVATED_SCRIM),
        )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(CurfewRadii.Sheet),
        color = Color.Transparent,
    ) {
        val baseColumnModifier = Modifier.fillMaxWidth().background(stageBrush)
        val scrolledModifier =
            if (scrollable) {
                baseColumnModifier.verticalScroll(rememberScrollState())
            } else {
                baseColumnModifier
            }
        Column(
            modifier = scrolledModifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalArrangement =
                Arrangement
                    .spacedBy(if (isCompactHero) CurfewSpacing.Compact else CurfewSpacing.PaneGap),
        ) {
            if (dotHeight > 0.dp) {
                DayRhythmDotMatrix(definitions = listOf(selected), canvasHeight = dotHeight)
            }
            val separator = stringResource(R.string.checkpoint_detail_separator)
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
                if (dayLabel != null) {
                    Text(
                        "${stringResource(R.string.checkpoint_next_up_label)}$separator$dayLabel",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                    )
                }
                Text(
                    timeLabel,
                    style = timeStyle,
                    color = scheme.onPrimaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${selected.name}$separator${describeWeekdays(selected.weekdays)}$separator${describeCue(
                        selected.cue,
                    )}",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onPrimaryContainer.copy(alpha = CurfewAlpha.SUPPORTING_TEXT_STRONG),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BoxWithConstraints {
                val fullLabels =
                    maxWidth / LocalDensity.current.fontScale >= CurfewPaneRatios.HeroFullActionLabelsMinWidth
                DetailHeroActions(
                    selected,
                    actions,
                    isCompactHero = isCompactHero,
                    shortEditLabel = isCompactHero || !fullLabels,
                    compactActionsRow = compactActionsRow,
                )
            }
        }
    }
}

/** Flow-wrapped Edit, New checkpoint, and History actions inside [DetailHeroStage]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHeroActions(
    selected: CheckpointDefinition,
    actions: CheckpointsOverviewActions,
    isCompactHero: Boolean,
    shortEditLabel: Boolean,
    compactActionsRow: Boolean,
) {
    val actionHeight = if (isCompactHero) CurfewControls.MinTouchTarget else CheckpointMetrics.CompactHeroActionHeight
    val editLabel =
        stringResource(if (shortEditLabel) R.string.checkpoint_action_edit else R.string.checkpoint_editor_edit_title)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = { actions.onEdit(selected) },
            modifier = Modifier.heightIn(min = actionHeight),
        ) {
            Icon(
                painterResource(R.drawable.ic_edit_24),
                contentDescription = null,
                modifier = Modifier.size(CurfewControls.SmallIconSize),
            )
            Spacer(Modifier.width(CurfewSpacing.Tight))
            Text(editLabel)
        }
        if (compactActionsRow) {
            FilledTonalIconButton(
                onClick = actions.onNew,
                modifier = Modifier.size(actionHeight),
            ) {
                Icon(
                    painterResource(R.drawable.ic_add_24),
                    contentDescription = stringResource(R.string.checkpoint_action_new),
                    modifier = Modifier.size(CurfewControls.MediumIconSize),
                )
            }
        } else {
            FilledTonalButton(
                onClick = actions.onNew,
                modifier = Modifier.heightIn(min = actionHeight),
            ) {
                Icon(
                    painterResource(R.drawable.ic_add_24),
                    contentDescription = null,
                    modifier = Modifier.size(CurfewControls.SmallIconSize),
                )
                Spacer(Modifier.width(CurfewSpacing.Tight))
                Text(stringResource(R.string.checkpoint_action_new))
            }
        }
        FilledTonalIconButton(
            onClick = actions.onOpenHistory,
            modifier = Modifier.size(actionHeight),
        ) {
            Icon(
                painterResource(R.drawable.ic_history_24),
                contentDescription = stringResource(R.string.checkpoint_action_view_history),
                modifier = Modifier.size(CurfewControls.MediumIconSize),
            )
        }
    }
}

/** Single numbered question card inside [SelectedCheckpointDetailPane]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DetailQuestionRow(
    number: Int,
    question: QuestionDraft,
    compactSpacing: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CurfewRadii.Tile),
        color = scheme.surfaceContainerLow,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = CurfewSpacing.ScreenMargin,
                        vertical = if (compactSpacing) CurfewSpacing.ListRowGap else CurfewSpacing.CardGap,
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
        ) {
            Box(
                Modifier.circularBadge(CheckpointMetrics.QuestionIndexBadgeSize, scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number.toString(),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = scheme.onPrimaryContainer,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
                Text(
                    question.prompt,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    describeQuestionMeta(question),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
