package studio.hypertext.curfew.ui.checkpoints

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.QuestionDraft
import studio.hypertext.curfew.checkpoint.QuestionKind
import studio.hypertext.curfew.checkpoint.ScheduleKind
import studio.hypertext.curfew.ui.CurfewAlpha
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.MorphingMark
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.describeCue
import studio.hypertext.curfew.ui.describeMinutes
import studio.hypertext.curfew.ui.describeWeekdays
import studio.hypertext.curfew.ui.formatTime
import studio.hypertext.curfew.ui.rememberAppLocale
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle

/** Outer corner radius of the live phone-preview frame matching a handheld bezel contour. */
private val PreviewStageRadius = 36.dp

/** Emblem diameter inside the live prompt preview header. */
private val PreviewMarkSize = 36.dp

/** Icon size inside the live preview's animated morph emblem. */
private val PreviewMarkIconSize = 18.dp

/** Fixed tile height of miniature rating cells in the live preview sketch. */
private val PreviewRatingTileHeight = 42.dp

/** Fixed tile height of miniature Yes/No pills in the live preview sketch. */
private val PreviewYesNoPillHeight = 44.dp

/** Translucent metadata summary card opacity layered over the preview gradient backdrop. */
private const val PREVIEW_META_CONTAINER_ALPHA = 0.68f

/** Maximum rating options displayed inside the compact miniature preview row. */
private const val PREVIEW_RATING_MAX_ITEMS = 5

/** Maximum multiple-choice options sketched inside the live prompt preview card. */
private const val PREVIEW_CHOICE_MAX_ITEMS = 3

/**
 * Drawable resource for the icon representing [cue].
 */
@DrawableRes
internal fun cueIconRes(cue: CheckpointCue): Int =
    when (cue) {
        CheckpointCue.CHIME -> R.drawable.ic_notifications_24
        CheckpointCue.VIBRATE -> R.drawable.ic_vibration_24
        CheckpointCue.SILENT -> R.drawable.ic_notifications_off_24
    }

/** Miniature live prompt stage shared between tablet overview and checkpoint editor. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun CheckpointPromptPreviewStage(
    draft: CheckpointDraft,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val firstQuestion = draft.questions.firstOrNull()
    val displayTitle = draft.name.ifBlank { stringResource(R.string.checkpoint_default_name) }
    val questionCountLabel =
        pluralStringResource(
            R.plurals.checkpoint_question_count,
            draft.questions.size,
            draft.questions.size,
        )
    val scheduleLabel = formatDraftScheduleBadge(draft)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(PreviewStageRadius),
        color = Color.Transparent,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(0f to scheme.primaryContainer, 1f to scheme.surfaceContainerHigh),
                    ).padding(CurfewSpacing.Comfortable),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.CardInset)) {
                PreviewStageHeader(displayTitle, draft.questions.size)
                if (firstQuestion != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                        Text(
                            text =
                                firstQuestion.prompt.ifBlank {
                                    stringResource(R.string.checkpoint_question_untitled)
                                },
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        PreviewAnswerVisual(question = firstQuestion)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(CurfewRadii.RowCard),
                    color = scheme.surface.copy(alpha = PREVIEW_META_CONTAINER_ALPHA),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(CurfewSpacing.ScreenMargin),
                        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap),
                            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster),
                        ) {
                            PreviewMetaChip(icon = R.drawable.ic_schedule_24, text = scheduleLabel)
                            PreviewMetaChip(icon = cueIconRes(draft.cue), text = describeCue(draft.cue))
                            PreviewMetaChip(icon = null, text = questionCountLabel)
                        }
                        Text(
                            text = describeWeekdays(draft.weekdays),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                action?.invoke()
            }
        }
    }
}

/**
 * Header of the preview stage: the animated mark, a "live preview" label, and [displayTitle].
 * A "1 of n" chip appears only when [questionCount] is greater than 1.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PreviewStageHeader(
    displayTitle: String,
    questionCount: Int,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            MorphingMark(Modifier.size(PreviewMarkSize), scheme.primary, iconSize = PreviewMarkIconSize)
            Column {
                Text(
                    stringResource(R.string.checkpoint_live_preview_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                )
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = scheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (questionCount > 1) {
            Surface(shape = CircleShape, color = scheme.surface.copy(alpha = CurfewAlpha.ELEVATED_SCRIM)) {
                Text(
                    text = stringResource(R.string.checkpoint_header_step_compact, 1, questionCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurface,
                    modifier =
                        Modifier
                            .padding(horizontal = CurfewSpacing.Compact, vertical = CurfewSpacing.ActionCluster),
                )
            }
        }
    }
}

/**
 * Small pill showing [text] with an optional leading [icon]. The icon is decorative.
 */
@Composable
private fun PreviewMetaChip(
    @DrawableRes icon: Int?,
    text: String,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = scheme.secondaryContainer) {
        Row(
            modifier = Modifier.padding(horizontal = CurfewSpacing.Compact, vertical = CurfewSpacing.ActionCluster),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster),
        ) {
            if (icon != null) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.size(CurfewControls.CompactIconSize),
                )
            }
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Non-interactive sketch of the answer control for [question]. The first option appears selected;
 * ratings show at most five values, and choice questions show their first three options.
 */
@Composable
private fun PreviewAnswerVisual(question: QuestionDraft) {
    val scheme = MaterialTheme.colorScheme
    val effectsFloat = curfewEffectsSpec<Float>()
    val effectsColor = curfewEffectsSpec<Color>()
    val spatialDp = curfewSpatialSpec<androidx.compose.ui.unit.Dp>()
    AnimatedContent(
        targetState = question.kind,
        transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
        modifier = Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
        label = "preview_answer_visual",
    ) { kind ->
        when (kind) {
            QuestionKind.RATING -> {
                val shown = question.scaleMax.coerceAtMost(PREVIEW_RATING_MAX_ITEMS)
                Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
                        (1..shown).forEach { value ->
                            val highlighted = value == shown - 1
                            val corner by animateDpAsState(
                                if (highlighted) PreviewRatingTileHeight / 2 else CurfewRadii.Chip,
                                spatialDp,
                                label = "preview_rating_shape",
                            )
                            val tileColor by animateColorAsState(
                                if (highlighted) {
                                    scheme.primary
                                } else {
                                    scheme.surface
                                        .copy(alpha = CurfewAlpha.TRANSLUCENT_SURFACE)
                                },
                                effectsColor,
                                label = "preview_rating_bg",
                            )
                            val labelColor by animateColorAsState(
                                if (highlighted) scheme.onPrimary else scheme.onSurface,
                                effectsColor,
                                label = "preview_rating_fg",
                            )
                            Surface(
                                modifier = Modifier.weight(1f).height(PreviewRatingTileHeight),
                                shape = RoundedCornerShape(corner),
                                color = tileColor,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        value.toString(),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = labelColor,
                                    )
                                }
                            }
                        }
                    }
                    if (question.lowLabel.isNotBlank() || question.highLabel.isNotBlank()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                question.lowLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                            Text(
                                question.highLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            QuestionKind.YES_NO -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster)) {
                    listOf(R.string.checkpoint_answer_yes, R.string.checkpoint_answer_no).forEachIndexed { idx, resId ->
                        Surface(
                            modifier = Modifier.weight(1f).height(PreviewYesNoPillHeight),
                            shape = RoundedCornerShape(CurfewRadii.RowCard),
                            color =
                                if (idx ==
                                    0
                                ) {
                                    scheme.primary
                                } else {
                                    scheme.surface.copy(alpha = CurfewAlpha.TRANSLUCENT_SURFACE)
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    stringResource(resId),
                                    style = MaterialTheme.typography.titleSmall,
                                    color =
                                        if (idx ==
                                            0
                                        ) {
                                            scheme.onPrimary
                                        } else {
                                            scheme.onSurface
                                        },
                                )
                            }
                        }
                    }
                }
            }

            QuestionKind.CHOICE -> {
                Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
                    question.optionsText
                        .lines()
                        .map(String::trim)
                        .filter(String::isNotEmpty)
                        .take(PREVIEW_CHOICE_MAX_ITEMS)
                        .forEachIndexed { index, option ->
                            Surface(
                                Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(CurfewRadii.TopBarPrimary),
                                color =
                                    if (index ==
                                        0
                                    ) {
                                        scheme.primary
                                    } else {
                                        scheme.surface.copy(alpha = CurfewAlpha.TRANSLUCENT_SURFACE)
                                    },
                            ) {
                                Text(
                                    option,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color =
                                        if (index ==
                                            0
                                        ) {
                                            scheme.onPrimary
                                        } else {
                                            scheme.onSurface
                                        },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier =
                                        Modifier
                                            .padding(
                                                horizontal = CurfewSpacing.CardGap,
                                                vertical = CurfewSpacing.ListRowGap,
                                            ),
                                )
                            }
                        }
                }
            }

            QuestionKind.TEXT -> {
                Surface(
                    Modifier.fillMaxWidth().height(CheckpointMetrics.CompactHeroActionHeight),
                    shape = RoundedCornerShape(CurfewRadii.NestedCard),
                    color = scheme.surface.copy(alpha = CurfewAlpha.TRANSLUCENT_SURFACE),
                ) {
                    Box(
                        Modifier.padding(horizontal = CurfewSpacing.ScreenMargin),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            stringResource(R.string.checkpoint_text_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Label for the day of [instant] in [zone]: "today", "tomorrow", or the full weekday name in the
 * ambient [rememberAppLocale].
 */
@Composable
internal fun describeNextDayLabel(
    instant: Instant,
    zone: ZoneId,
): String {
    val locale = rememberAppLocale()
    val today = LocalDate.now(zone)
    val date = instant.atZone(zone).toLocalDate()
    return when (date) {
        today -> stringResource(R.string.checkpoint_next_up_today)
        today.plusDays(1) -> stringResource(R.string.checkpoint_next_up_tomorrow)
        else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    }
}

/**
 * Short schedule text for the preview badge of an unsaved [draft]: a time, a range, or a repeat cadence.
 */
@Composable
internal fun formatDraftScheduleBadge(draft: CheckpointDraft): String =
    when (draft.kind) {
        ScheduleKind.FIXED -> {
            formatTime(draft.fixedTime)
        }

        ScheduleKind.WINDOW -> {
            stringResource(
                R.string.checkpoint_schedule_range,
                formatTime(draft.windowStart),
                formatTime(draft.windowEnd),
            )
        }

        ScheduleKind.INTERVAL -> {
            stringResource(R.string.checkpoint_schedule_hero_interval, describeMinutes(draft.everyMinutes))
        }
    }

/**
 * Modal dialog with a time picker that starts at [initialTime]. [onConfirm] receives the chosen time;
 * [onDismiss] runs on cancel or outside tap. Picker state is local and is discarded when the dialog leaves composition.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimePickerDialogModal(
    initialTime: LocalTime,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
    val pickerState = rememberTimePickerState(initialHour = initialTime.hour, initialMinute = initialTime.minute)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onConfirm(LocalTime.of(pickerState.hour, pickerState.minute))
            }) { Text(stringResource(R.string.checkpoint_dialog_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.checkpoint_dialog_cancel)) } },
        text = { TimePicker(state = pickerState) },
    )
}
