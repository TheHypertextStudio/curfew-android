package studio.hypertext.curfew.ui.checkpoints

import android.content.Context
import androidx.annotation.DrawableRes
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.QuestionDraft
import studio.hypertext.curfew.checkpoint.QuestionKind
import studio.hypertext.curfew.checkpoint.ScheduleKind
import studio.hypertext.curfew.ui.MorphingMark
import studio.hypertext.curfew.ui.describeCue
import studio.hypertext.curfew.ui.describeMinutes
import studio.hypertext.curfew.ui.describeWeekdays
import studio.hypertext.curfew.ui.formatTime

/**
 * Drawable resource for the icon representing [cue].
 */
@DrawableRes
internal fun cueIconRes(cue: CheckpointCue): Int = when (cue) {
    CheckpointCue.CHIME -> R.drawable.ic_notifications_24
    CheckpointCue.VIBRATE -> R.drawable.ic_vibration_24
    CheckpointCue.SILENT -> R.drawable.ic_notifications_off_24
}

/** Miniature live prompt stage shared between tablet overview and checkpoint editor. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun CheckpointPromptPreviewStage(
    draft: CheckpointDraft,
    locale: Locale,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val firstQuestion = draft.questions.firstOrNull()
    val displayTitle = draft.name.ifBlank { stringResource(R.string.checkpoint_default_name) }
    val questionCountLabel = pluralStringResource(
        R.plurals.checkpoint_question_count,
        draft.questions.size,
        draft.questions.size,
    )
    val scheduleLabel = formatDraftScheduleBadge(context, draft, locale)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(36.dp),
        color = Color.Transparent,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(0f to scheme.primaryContainer, 1f to scheme.surfaceContainerHigh))
                .padding(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                PreviewStageHeader(displayTitle, draft.questions.size)
                if (firstQuestion != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = firstQuestion.prompt.ifBlank { stringResource(R.string.checkpoint_question_untitled) },
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        PreviewAnswerVisual(question = firstQuestion)
                    }
                }
                Surface(shape = RoundedCornerShape(22.dp), color = scheme.surface.copy(alpha = 0.68f)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PreviewMetaChip(icon = R.drawable.ic_schedule_24, text = scheduleLabel)
                            PreviewMetaChip(icon = cueIconRes(draft.cue), text = describeCue(context, draft.cue))
                            PreviewMetaChip(icon = null, text = questionCountLabel)
                        }
                        Text(
                            text = describeWeekdays(context, draft.weekdays, locale),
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
private fun PreviewStageHeader(displayTitle: String, questionCount: Int) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            MorphingMark(Modifier.size(36.dp), scheme.primary, glyphSize = 16)
            Column {
                Text(stringResource(R.string.checkpoint_live_preview_label), style = MaterialTheme.typography.labelLarge, color = scheme.primary)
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
            Surface(shape = CircleShape, color = scheme.surface.copy(alpha = 0.72f)) {
                Text(
                    text = stringResource(R.string.checkpoint_header_step_compact, 1, questionCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/**
 * Small pill showing [text] with an optional leading [icon]. The icon is decorative.
 */
@Composable
private fun PreviewMetaChip(@DrawableRes icon: Int?, text: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = scheme.secondaryContainer) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(painterResource(icon), contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(16.dp))
            }
            Text(text, style = MaterialTheme.typography.labelMedium, color = scheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    when (question.kind) {
        QuestionKind.RATING -> {
            val shown = question.scaleMax.coerceAtMost(5)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..shown).forEach { value ->
                        val highlighted = value == shown - 1
                        Surface(
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = if (highlighted) CircleShape else RoundedCornerShape(10.dp),
                            color = if (highlighted) scheme.primary else scheme.surface.copy(alpha = 0.78f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(value.toString(), style = MaterialTheme.typography.titleMedium, color = if (highlighted) scheme.onPrimary else scheme.onSurface)
                            }
                        }
                    }
                }
                if (question.lowLabel.isNotBlank() || question.highLabel.isNotBlank()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(question.lowLabel, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        Text(question.highLabel, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
        QuestionKind.YES_NO -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(R.string.checkpoint_answer_yes, R.string.checkpoint_answer_no).forEachIndexed { idx, resId ->
                Surface(
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(22.dp),
                    color = if (idx == 0) scheme.primary else scheme.surface.copy(alpha = 0.78f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(stringResource(resId), style = MaterialTheme.typography.titleSmall, color = if (idx == 0) scheme.onPrimary else scheme.onSurface)
                    }
                }
            }
        }
        QuestionKind.CHOICE -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            question.optionsText.lines().map(String::trim).filter(String::isNotEmpty).take(3).forEachIndexed { index, option ->
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = if (index == 0) scheme.primary else scheme.surface.copy(alpha = 0.78f)) {
                    Text(option, style = MaterialTheme.typography.bodyMedium, color = if (index == 0) scheme.onPrimary else scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
        }
        QuestionKind.TEXT -> Surface(Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp), color = scheme.surface.copy(alpha = 0.78f)) {
            Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(R.string.checkpoint_text_placeholder), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Label for the day of [instant] in [zone]: "today", "tomorrow", or the full weekday name in [locale].
 * Compares against the current date, so the result changes as time passes.
 */
internal fun describeNextDayLabel(context: Context, instant: Instant, zone: ZoneId, locale: Locale): String {
    val today = LocalDate.now(zone)
    val date = instant.atZone(zone).toLocalDate()
    return when (date) {
        today -> context.getString(R.string.checkpoint_next_up_today)
        today.plusDays(1) -> context.getString(R.string.checkpoint_next_up_tomorrow)
        else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    }
}

/**
 * Short schedule text for the preview badge of an unsaved [draft]: a time, a range, or a repeat cadence.
 */
internal fun formatDraftScheduleBadge(context: Context, draft: CheckpointDraft, locale: Locale): String = when (draft.kind) {
    ScheduleKind.FIXED -> formatTime(draft.fixedTime, locale)
    ScheduleKind.WINDOW -> context.getString(R.string.checkpoint_schedule_range, formatTime(draft.windowStart, locale), formatTime(draft.windowEnd, locale))
    ScheduleKind.INTERVAL -> context.getString(R.string.checkpoint_schedule_hero_interval, describeMinutes(context, draft.everyMinutes))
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
        confirmButton = { TextButton(onClick = { onConfirm(LocalTime.of(pickerState.hour, pickerState.minute)) }) { Text(stringResource(R.string.checkpoint_dialog_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.checkpoint_dialog_cancel)) } },
        text = { TimePicker(state = pickerState) },
    )
}
