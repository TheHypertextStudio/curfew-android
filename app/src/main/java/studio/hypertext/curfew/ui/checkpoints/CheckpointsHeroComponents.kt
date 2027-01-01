package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import studio.hypertext.curfew.ui.CurfewAlpha
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.currentInstant
import studio.hypertext.curfew.ui.describeCue
import studio.hypertext.curfew.ui.describeHeroSchedule
import studio.hypertext.curfew.ui.describeWeekdays
import studio.hypertext.curfew.ui.fullWidthPrimaryAction
import studio.hypertext.curfew.ui.fullWidthTouchTarget

/** Subhead opacity for descriptive empty-state guidance on the tinted hero container. */
private const val EMPTY_HERO_BODY_ALPHA = 0.80f

/** Subhead opacity for checkpoint details overlaid on the upcoming hero card. */
private const val NEXT_UP_DETAILS_ALPHA = 0.82f

/** Compact rhythm dot-matrix height on the phone/empty overview hero card. */
private val CompactHeroDotHeight = 56.dp

/**
 * The compact/empty overview hero card showing the next checkpoint to arrive (or empty/paused
 * state with the matching action) above the 24-hour rhythm dot matrix.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun NextUpHeroStage(
    definitions: List<CheckpointDefinition>,
    actions: CheckpointsOverviewActions,
) {
    val onEdit = actions.onEdit
    val onOpenHistory = actions.onOpenHistory
    val onNew = actions.onNew
    val scheme = MaterialTheme.colorScheme
    val scheduler = remember { CheckpointScheduler() }
    val zone = remember { TimeZoneContext.System.currentTimeZone() }
    val now = currentInstant()
    val nextEntry =
        remember(definitions, now) {
            definitions
                .filter { it.enabled }
                .mapNotNull { def -> scheduler.next(def, now, zone)?.let { def to it } }
                .minByOrNull { it.second }
        }

    val effectsColor = curfewEffectsSpec<Color>()
    val effectsFloat = curfewEffectsSpec<Float>()
    val stageTop by animateColorAsState(
        targetValue = if (nextEntry != null) scheme.primaryContainer else scheme.surfaceContainerHigh,
        animationSpec = effectsColor,
        label = "hero_stage_top",
    )
    val stageBottom by animateColorAsState(
        targetValue =
            if (nextEntry != null) {
                scheme.secondaryContainer.copy(alpha = CurfewAlpha.ELEVATED_SCRIM)
            } else {
                scheme.surfaceContainerLow
            },
        animationSpec = effectsColor,
        label = "hero_stage_bottom",
    )
    val heroStateKey =
        when {
            definitions.isEmpty() -> "empty"
            nextEntry == null -> "paused"
            else -> "active-${nextEntry.first.id}"
        }

    Surface(
        modifier = Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
        shape = RoundedCornerShape(CurfewRadii.Sheet),
        color = Color.Transparent,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(0f to stageTop, 1f to stageBottom))
                    .padding(horizontal = CurfewSpacing.ScreenMargin, vertical = CurfewSpacing.CardInset),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.CardGap),
        ) {
            DayRhythmDotMatrix(definitions = definitions, canvasHeight = CompactHeroDotHeight)
            AnimatedContent(
                targetState = heroStateKey,
                transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
                label = "hero_stage_content",
            ) { stateKey ->
                Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.CardGap)) {
                    when {
                        stateKey == "empty" -> {
                            Text(
                                stringResource(R.string.checkpoint_empty_title),
                                style = MaterialTheme.typography.headlineSmallEmphasized,
                                color = scheme.onSurface,
                            )
                            Text(
                                stringResource(R.string.checkpoint_empty_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                            Button(onClick = onNew, modifier = Modifier.fullWidthPrimaryAction()) {
                                Icon(
                                    painterResource(R.drawable.ic_add_24),
                                    contentDescription = null,
                                    modifier = Modifier.size(CurfewControls.SmallIconSize),
                                )
                                Spacer(Modifier.width(CurfewSpacing.Tight))
                                Text(stringResource(R.string.checkpoint_action_new))
                            }
                            FilledTonalButton(onClick = onOpenHistory, modifier = Modifier.fullWidthTouchTarget()) {
                                Icon(
                                    painterResource(R.drawable.ic_history_24),
                                    contentDescription = null,
                                    modifier = Modifier.size(CurfewControls.SmallIconSize),
                                )
                                Spacer(Modifier.width(CurfewSpacing.Tight))
                                Text(stringResource(R.string.checkpoint_action_view_history))
                            }
                        }

                        stateKey == "paused" -> {
                            Text(
                                stringResource(R.string.checkpoint_next_up_all_paused),
                                style = MaterialTheme.typography.headlineSmallEmphasized,
                                color = scheme.onPrimaryContainer,
                            )
                            Text(
                                stringResource(R.string.checkpoint_next_up_paused_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onPrimaryContainer.copy(alpha = EMPTY_HERO_BODY_ALPHA),
                            )
                            FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                            ) {
                                Button(
                                    onClick = onNew,
                                    modifier = Modifier.heightIn(min = CurfewControls.MinTouchTarget),
                                ) {
                                    Text(stringResource(R.string.checkpoint_action_new))
                                }
                                FilledTonalButton(
                                    onClick = onOpenHistory,
                                    modifier = Modifier.heightIn(min = CurfewControls.MinTouchTarget),
                                ) {
                                    Text(stringResource(R.string.checkpoint_action_view_history))
                                }
                            }
                        }

                        else -> {
                            val activeEntry = nextEntry ?: return@Column
                            val (definition, nextInstant) = activeEntry
                            val dayLabel = describeNextDayLabel(nextInstant, zone)
                            val timeLabel = describeHeroSchedule(definition.schedule)
                            val questionsCount =
                                pluralStringResource(
                                    R.plurals.checkpoint_question_count,
                                    definition.questions.size,
                                    definition.questions.size,
                                )
                            val timeStyle =
                                if (definition.schedule is CheckpointSchedule.Fixed) {
                                    MaterialTheme.typography.displayMediumEmphasized
                                } else {
                                    MaterialTheme.typography.displaySmallEmphasized
                                }.copy(fontFeatureSettings = "tnum")
                            val separator = stringResource(R.string.checkpoint_detail_separator)
                            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
                                Text(
                                    "${stringResource(R.string.checkpoint_next_up_label)}$separator$dayLabel",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.primary,
                                )
                                Text(
                                    timeLabel,
                                    style = timeStyle,
                                    color = scheme.onPrimaryContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${definition.name}$separator${describeCue(definition.cue)}$separator$questionsCount",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = scheme.onPrimaryContainer.copy(alpha = NEXT_UP_DETAILS_ALPHA),
                                )
                            }
                            FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap),
                                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = onNew,
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .heightIn(min = CheckpointMetrics.CompactHeroActionHeight),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_add_24),
                                        contentDescription = null,
                                        modifier = Modifier.size(CurfewControls.InlineIconSize),
                                    )
                                    Spacer(Modifier.width(CurfewSpacing.Tight))
                                    Text(stringResource(R.string.checkpoint_action_new))
                                }
                                FilledTonalIconButton(
                                    onClick = { onEdit(definition) },
                                    modifier = Modifier.size(CheckpointMetrics.CompactHeroActionHeight),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_edit_24),
                                        contentDescription = stringResource(R.string.checkpoint_action_edit),
                                        modifier = Modifier.size(CurfewControls.MediumIconSize),
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = onOpenHistory,
                                    modifier = Modifier.size(CheckpointMetrics.CompactHeroActionHeight),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_history_24),
                                        contentDescription = stringResource(R.string.checkpoint_action_view_history),
                                        modifier = Modifier.size(CurfewControls.MediumIconSize),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Compact single-row header keeping hero actions and top questions above horizontal tabletop hinges. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TabletopHeroBar(
    selected: CheckpointDefinition,
    actions: CheckpointsOverviewActions,
    horizontalPadding: Dp,
) {
    val scheme = MaterialTheme.colorScheme
    val separator = stringResource(R.string.checkpoint_detail_separator)
    val stageBrush =
        Brush.horizontalGradient(
            0f to scheme.primaryContainer,
            1f to scheme.secondaryContainer.copy(alpha = CurfewAlpha.ELEVATED_SCRIM),
        )
    Surface(shape = RoundedCornerShape(CurfewRadii.Sheet), color = Color.Transparent) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(stageBrush)
                    .padding(horizontal = horizontalPadding, vertical = CurfewSpacing.Compact),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
                Text(
                    describeHeroSchedule(selected.schedule),
                    style = MaterialTheme.typography.headlineMediumEmphasized.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onPrimaryContainer,
                    maxLines = 1,
                )
                Text(
                    "${selected.name}$separator${describeWeekdays(selected.weekdays)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimaryContainer.copy(alpha = CurfewAlpha.SUPPORTING_TEXT_STRONG),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = { actions.onEdit(selected) },
                modifier = Modifier.heightIn(min = CurfewControls.MinTouchTarget),
            ) {
                Text(stringResource(R.string.checkpoint_action_edit))
            }
            FilledTonalIconButton(
                onClick = actions.onNew,
                modifier = Modifier.size(CurfewControls.MinTouchTarget),
            ) {
                Icon(
                    painterResource(R.drawable.ic_add_24),
                    contentDescription = stringResource(R.string.checkpoint_action_new),
                    modifier = Modifier.size(CurfewControls.MediumIconSize),
                )
            }
            FilledTonalIconButton(
                onClick = actions.onOpenHistory,
                modifier = Modifier.size(CurfewControls.MinTouchTarget),
            ) {
                Icon(
                    painterResource(R.drawable.ic_history_24),
                    contentDescription = stringResource(R.string.checkpoint_action_view_history),
                    modifier = Modifier.size(CurfewControls.MediumIconSize),
                )
            }
        }
    }
}
