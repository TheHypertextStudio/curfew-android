package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.DraftError
import studio.hypertext.curfew.ui.CurfewAlpha
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.sectionHeading

/** Diameter of the circular number/completion indicator in each accordion section header. */
private val AccordionBadgeSize = 26.dp

/** Minimum interactive height of each collapsible accordion header row. */
private val AccordionHeaderMinHeight = 56.dp

/** Rotation angles for the trailing accordion expand/collapse chevron. */
private const val CHEVRON_COLLAPSED_DEGREES = 0f
private const val CHEVRON_EXPANDED_DEGREES = 90f

/**
 * Top app bar dedicated to the Checkpoint editor with neutral circular Back navigation and,
 * when editing an existing checkpoint, a top-right Delete utility action.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EditorTopBar(
    isNew: Boolean,
    onBack: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val neutralShapes =
        IconButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(CurfewRadii.TopBarPressed))
    val neutralColors =
        IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
        )
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        navigationIcon = {
            FilledTonalIconButton(
                onClick = onBack,
                shapes = neutralShapes,
                colors = neutralColors,
                modifier = Modifier.padding(start = CurfewSpacing.Compact),
            ) {
                Icon(painterResource(R.drawable.ic_arrow_back_rounded), stringResource(R.string.nav_back))
            }
        },
        title = {
            Text(
                text =
                    stringResource(
                        if (isNew) R.string.checkpoint_action_new else R.string.checkpoint_editor_edit_title,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.sectionHeading(),
            )
        },
        actions = {
            if (!isNew) {
                FilledTonalIconButton(
                    onClick = onRequestDelete,
                    shapes = neutralShapes,
                    colors = neutralColors,
                    modifier = Modifier.padding(end = CurfewSpacing.Compact),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_delete_24),
                        contentDescription = stringResource(R.string.checkpoint_action_delete_cd),
                        tint = scheme.error,
                    )
                }
            }
        },
    )
}

/**
 * Collapsible and expandable section card used vertically across editor screens. When collapsed,
 * shows a live [summary] directly beneath [title] alongside a smooth rotating chevron.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EditorAccordionSection(
    stepIndex: Int,
    title: String,
    summary: String,
    expanded: Boolean,
    completed: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val effectsColor = curfewEffectsSpec<Color>()
    val effectsFloat = curfewEffectsSpec<Float>()
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val spatialFloat = curfewSpatialSpec<Float>()
    val cardBg by animateColorAsState(
        targetValue = if (expanded) scheme.surfaceContainerLow else scheme.surfaceContainer,
        animationSpec = effectsColor,
        label = "accordion_bg_$stepIndex",
    )
    val badgeBg by animateColorAsState(
        targetValue = if (expanded || completed) scheme.primary else scheme.surfaceContainerHighest,
        animationSpec = effectsColor,
        label = "accordion_badge_bg_$stepIndex",
    )
    val badgeFg by animateColorAsState(
        targetValue = if (expanded || completed) scheme.onPrimary else scheme.onSurfaceVariant,
        animationSpec = effectsColor,
        label = "accordion_badge_fg_$stepIndex",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) CHEVRON_EXPANDED_DEGREES else CHEVRON_COLLAPSED_DEGREES,
        animationSpec = spatialFloat,
        label = "accordion_chevron_$stepIndex",
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CurfewRadii.Card),
        color = cardBg,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = AccordionHeaderMinHeight)
                        .clickable(role = Role.Tab, onClick = onToggle)
                        .padding(horizontal = CurfewSpacing.ScreenMargin, vertical = CurfewSpacing.Compact),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            ) {
                Surface(
                    modifier = Modifier.size(AccordionBadgeSize),
                    shape = CircleShape,
                    color = badgeBg,
                    border = if (!expanded && !completed) BorderStroke(1.dp, scheme.outlineVariant) else null,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (completed && !expanded) {
                            Icon(
                                painterResource(R.drawable.ic_check_circle_rounded),
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(CurfewControls.CompactIconSize),
                            )
                        } else {
                            Text(
                                text = (stepIndex + 1).toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = badgeFg,
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = if (expanded) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    AnimatedVisibility(visible = !expanded && summary.isNotBlank()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    painterResource(R.drawable.ic_chevron_right_rounded),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = CurfewSpacing.ScreenMargin,
                                end = CurfewSpacing.ScreenMargin,
                                bottom = CurfewSpacing.ScreenMargin,
                            ),
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * Error-colored banner listing each validation problem in [errors]; emits nothing when the list is empty.
 */
@Composable
internal fun EditorErrorsBanner(errors: List<DraftError>) {
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    AnimatedVisibility(
        visible = errors.isNotEmpty(),
        enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
        exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
    ) {
        val scheme = MaterialTheme.colorScheme
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CurfewRadii.Banner),
            color = scheme.errorContainer,
        ) {
            Column(
                Modifier.padding(horizontal = CurfewSpacing.ScreenMargin, vertical = CurfewSpacing.Compact),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
            ) {
                errors.forEach {
                    Text(
                        draftErrorMessage(it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

/** Localized message for [error]. Question-specific errors carry a zero-based index, shown one-based. */
@Composable
private fun draftErrorMessage(error: DraftError): String =
    when (error) {
        DraftError.NameBlank -> stringResource(R.string.checkpoint_error_name_blank)
        DraftError.NoQuestions -> stringResource(R.string.checkpoint_error_no_questions)
        DraftError.NoWeekdays -> stringResource(R.string.checkpoint_error_no_weekdays)
        DraftError.WindowOrder -> stringResource(R.string.checkpoint_error_window_order)
        DraftError.IntervalOrder -> stringResource(R.string.checkpoint_error_interval_order)
        DraftError.IntervalTooShort -> stringResource(R.string.checkpoint_error_interval_short)
        is DraftError.PromptBlank -> stringResource(R.string.checkpoint_error_prompt_blank, error.index + 1)
        is DraftError.TooFewOptions -> stringResource(R.string.checkpoint_error_too_few_options, error.index + 1)
        is DraftError.TooManyOptions -> stringResource(R.string.checkpoint_error_too_many_options, error.index + 1)
        is DraftError.DuplicateOptions -> stringResource(R.string.checkpoint_error_duplicate_options, error.index + 1)
    }

/**
 * True on tablets and unfolded screens, where a button as wide as the window would be far wider
 * than its label. A phone on its side is wide too, but short, and keeps its phone layout.
 */
@Composable
internal fun isRoomyEditorWindow(): Boolean =
    with(currentWindowAdaptiveInfoV2().windowSizeClass) {
        isAtLeastBreakpoint(
            WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND,
            WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND,
        )
    }

/** Sizes an editor button to its label in a roomy window and to its column everywhere else. */
@Composable
internal fun Modifier.editorAction(): Modifier =
    (if (isRoomyEditorWindow()) this else fillMaxWidth()).heightIn(min = CurfewControls.PrimaryActionHeight)

/** Slim single-action primary bar at the bottom of the editor (`Next`, `Create checkpoint`, or `Save changes`). */
@Composable
internal fun EditorActionButtons(
    state: CheckpointEditorUiState,
    actions: CheckpointEditorActions,
    modifier: Modifier = Modifier,
) {
    val isLastStep = state.step >= 2
    Button(
        onClick = { if (isLastStep || !state.isNew) actions.onSave() else actions.onNextStep() },
        enabled = !state.isSaving,
        modifier = modifier.editorAction(),
    ) {
        Text(
            stringResource(
                when {
                    !state.isNew -> R.string.checkpoint_action_save_changes
                    isLastStep -> R.string.checkpoint_action_create
                    else -> R.string.checkpoint_action_next_step
                },
            ),
        )
    }
}

/**
 * Tappable tile showing [label], [timeText], and optional [supportingText]; [onClick] opens the picker.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TimeStageTile(
    label: String,
    timeText: String,
    prominent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CurfewRadii.Sheet),
        color = scheme.primaryContainer.copy(alpha = CurfewAlpha.ELEVATED_SCRIM),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onClick)
                    .padding(
                        horizontal = CurfewSpacing.ScreenMargin,
                        vertical = if (prominent) CurfewSpacing.SheetPadding else CurfewSpacing.CardGap,
                    ),
            horizontalAlignment = if (prominent) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.primary)
            val typography = MaterialTheme.typography
            Text(
                timeText,
                style = if (prominent) typography.displayMediumEmphasized else typography.headlineMediumEmphasized,
                color = scheme.onPrimaryContainer,
                maxLines = 1,
                softWrap = false,
            )
            if (supportingText != null) {
                Text(
                    supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onPrimaryContainer.copy(alpha = CurfewAlpha.SUPPORTING_TEXT_STRONG),
                )
            }
        }
    }
}
