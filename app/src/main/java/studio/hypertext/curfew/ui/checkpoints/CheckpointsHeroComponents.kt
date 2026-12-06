package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.CheckpointScheduler
import studio.hypertext.curfew.ui.describeCue
import studio.hypertext.curfew.ui.describeHeroSchedule

/**
 * A 24-hour dot matrix. Hours with an enabled checkpoint light up and their neighbors glow, so
 * the day's rhythm reads at a glance. Decorative, so it adds no semantics.
 */
@Composable
internal fun DayRhythmDotMatrix(definitions: List<CheckpointDefinition>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val activeHours = activeHoursSet(definitions)
    val baseDot = scheme.onPrimaryContainer.copy(alpha = 0.16f)
    val activeDot = scheme.primary
    val secondaryDot = scheme.primary.copy(alpha = 0.45f)

    Canvas(modifier = modifier.fillMaxWidth().height(68.dp)) {
        val cols = 24
        val rows = 5
        val stepX = size.width / cols
        val stepY = size.height / rows
        val baseRadius = (minOf(stepX, stepY) * 0.27f).coerceIn(2.2.dp.toPx(), 4.5.dp.toPx())
        for (col in 0 until cols) {
            val isExact = col in activeHours
            val isAdjacent = !isExact && ((col - 1) in activeHours || (col + 1) in activeHours)
            for (row in 0 until rows) {
                val center = Offset(stepX * (col + 0.5f), stepY * (row + 0.5f))
                val color = when {
                    isExact -> activeDot
                    isAdjacent && row in 1..3 -> secondaryDot
                    else -> baseDot
                }
                val radius = if (isExact && row in 1..3) baseRadius * 1.28f else baseRadius
                drawCircle(color = color, radius = radius, center = center)
            }
        }
    }
}

/**
 * Collects the hours of day (0-23) in which any enabled checkpoint can fire, for the hero's 24-hour activity strip.
 * Window schedules mark every hour from start to end hour inclusive and do not wrap past midnight.
 * Interval schedules step by the interval, floored at 30 minutes, from `from` to `until` inclusive.
 * Disabled definitions are ignored. Pure function; safe to call during composition.
 */
private fun activeHoursSet(definitions: List<CheckpointDefinition>): Set<Int> {
    val hours = mutableSetOf<Int>()
    definitions.filter { it.enabled }.forEach { def ->
        when (val schedule = def.schedule) {
            is CheckpointSchedule.Fixed -> hours += schedule.time.hour
            is CheckpointSchedule.Window -> for (h in schedule.start.hour..schedule.end.hour) hours += h
            is CheckpointSchedule.Interval -> {
                var minute = schedule.from.hour * 60 + schedule.from.minute
                val endMin = schedule.until.hour * 60 + schedule.until.minute
                val step = schedule.every.toMinutes().toInt().coerceAtLeast(30)
                while (minute <= endMin) {
                    hours += (minute / 60).coerceIn(0, 23)
                    minute += step
                }
            }
        }
    }
    return hours
}

/**
 * Seven weekday dots. With [onToggle] the dots are 48 dp toggles for the editor; without it
 * they are a compact read-only summary for cards. Each dot announces its day and state.
 */
@Composable
internal fun WeekdayDotStrip(
    selectedDays: Set<DayOfWeek>,
    locale: Locale,
    onToggle: ((DayOfWeek) -> Unit)? = null,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val interactive = onToggle != null
    val circleSize = if (interactive) 40.dp else 22.dp
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (interactive) 6.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DayOfWeek.entries.forEach { day ->
            val on = day in selectedDays
            val cd = stringResource(
                if (on) R.string.checkpoint_weekday_on else R.string.checkpoint_weekday_off,
                day.getDisplayName(TextStyle.FULL, locale),
            )
            val containerColor = when {
                !enabled && on -> scheme.surfaceContainerHighest
                on -> scheme.primary
                interactive -> scheme.surfaceContainerHigh
                else -> scheme.surfaceContainerHigh.copy(alpha = 0.7f)
            }
            val contentColor = when {
                !enabled && on -> scheme.onSurfaceVariant
                on -> scheme.onPrimary
                else -> scheme.onSurfaceVariant
            }
            val baseModifier = Modifier
                .size(circleSize)
                .clip(CircleShape)
                .background(containerColor)
                .semantics { contentDescription = cd }
            val clickableModifier = if (onToggle != null) {
                baseModifier.heightIn(min = 48.dp).clickable(role = Role.Checkbox, onClick = { onToggle(day) })
            } else {
                baseModifier
            }
            Box(modifier = clickableModifier, contentAlignment = Alignment.Center) {
                Text(
                    text = day.getDisplayName(TextStyle.NARROW, locale),
                    style = if (interactive) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelSmall,
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * The overview's top card. It shows the next checkpoint to arrive with its time, or an empty or
 * paused message with the matching action, over the day-rhythm dot matrix.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun NextUpHeroStage(definitions: List<CheckpointDefinition>, actions: CheckpointsOverviewActions) {
    val onEdit = actions.onEdit
    val onOpenHistory = actions.onOpenHistory
    val onNew = actions.onNew
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val scheme = MaterialTheme.colorScheme
    val scheduler = remember { CheckpointScheduler() }
    val zone = remember { ZoneId.systemDefault() }
    val now = Instant.now()
    val nextEntry = remember(definitions, now) {
        definitions.filter { it.enabled }.mapNotNull { def -> scheduler.next(def, now, zone)?.let { def to it } }.minByOrNull { it.second }
    }

    val stageBrush = if (nextEntry != null || definitions.isEmpty()) {
        Brush.verticalGradient(0f to scheme.primaryContainer, 1f to scheme.secondaryContainer.copy(alpha = 0.72f))
    } else {
        Brush.verticalGradient(0f to scheme.surfaceContainerHigh, 1f to scheme.surfaceContainer)
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(40.dp),
        color = Color.Transparent,
    ) {
        Column(
            modifier = Modifier.background(stageBrush).padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            DayRhythmDotMatrix(definitions = definitions)
            when {
                definitions.isEmpty() -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.checkpoint_empty_title), style = MaterialTheme.typography.headlineMediumEmphasized, color = scheme.onPrimaryContainer)
                        Text(stringResource(R.string.checkpoint_empty_body), style = MaterialTheme.typography.bodyLarge, color = scheme.onPrimaryContainer.copy(alpha = 0.8f))
                    }
                    Button(onClick = onNew, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Icon(painterResource(R.drawable.ic_add_24), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.checkpoint_action_new))
                    }
                }
                nextEntry == null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.checkpoint_next_up_all_paused), style = MaterialTheme.typography.headlineSmallEmphasized, color = scheme.onSurface)
                        Text(stringResource(R.string.checkpoint_next_up_paused_body), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onNew, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Icon(painterResource(R.drawable.ic_add_24), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.checkpoint_action_new))
                        }
                        FilledTonalButton(onClick = onOpenHistory, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.checkpoint_action_view_history))
                        }
                    }
                }
                else -> {
                    val (definition, nextInstant) = nextEntry
                    val dayLabel = describeNextDayLabel(context, nextInstant, zone, locale)
                    val timeLabel = describeHeroSchedule(context, definition.schedule, locale)
                    val questionsCount = pluralStringResource(R.plurals.checkpoint_question_count, definition.questions.size, definition.questions.size)
                    val timeStyle = if (definition.schedule is CheckpointSchedule.Fixed) {
                        MaterialTheme.typography.displayMediumEmphasized
                    } else {
                        MaterialTheme.typography.displaySmallEmphasized
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${stringResource(R.string.checkpoint_next_up_label)} · $dayLabel", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                        Text(timeLabel, style = timeStyle, color = scheme.onPrimaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${definition.name} · ${describeCue(context, definition.cue)} · $questionsCount", style = MaterialTheme.typography.titleMedium, color = scheme.onPrimaryContainer.copy(alpha = 0.82f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    // A flow keeps the labelled button whole at large text sizes by moving the icon
                    // buttons to a second line instead of squeezing the label into a column.
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = onNew, modifier = Modifier.weight(1f).heightIn(min = 54.dp)) {
                            Icon(painterResource(R.drawable.ic_add_24), contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.checkpoint_action_new))
                        }
                        FilledTonalIconButton(onClick = { onEdit(definition) }, modifier = Modifier.size(54.dp)) {
                            Icon(painterResource(R.drawable.ic_edit_24), contentDescription = stringResource(R.string.checkpoint_action_edit), modifier = Modifier.size(22.dp))
                        }
                        FilledTonalIconButton(onClick = onOpenHistory, modifier = Modifier.size(54.dp)) {
                            Icon(painterResource(R.drawable.ic_history_24), contentDescription = stringResource(R.string.checkpoint_action_view_history), modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tells the person that alerts are blocked and opens the alarm readiness screen, which owns
 * the permission steps.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AlertSetupCard(onOpenAlertSetup: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = scheme.tertiaryContainer) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_warning_24), contentDescription = null, tint = scheme.onTertiaryContainer, modifier = Modifier.size(22.dp))
                Column {
                    Text(stringResource(R.string.checkpoint_readiness_title), style = MaterialTheme.typography.titleMediumEmphasized, color = scheme.onTertiaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.checkpoint_readiness_subtitle), style = MaterialTheme.typography.bodyMedium, color = scheme.onTertiaryContainer.copy(alpha = 0.85f))
                }
            }
            FilledTonalButton(onClick = onOpenAlertSetup, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.checkpoint_readiness_review))
            }
        }
    }
}

/**
 * One saved checkpoint: name, active weekdays, alert style, question count, schedule time, and
 * an enabled switch. [selected] outlines the card in the expanded layout.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CheckpointSummaryCard(
    definition: CheckpointDefinition,
    selected: Boolean,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val scheme = MaterialTheme.colorScheme
    val toggleLabel = stringResource(R.string.checkpoint_enabled_cd, definition.name)
    val heroTime = describeHeroSchedule(context, definition.schedule, locale)
    val questionCount = pluralStringResource(R.plurals.checkpoint_question_count, definition.questions.size, definition.questions.size)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = when {
            selected -> scheme.secondaryContainer
            definition.enabled -> scheme.surfaceContainerLow
            else -> scheme.surfaceContainer
        },
        border = if (selected) BorderStroke(1.5.dp, scheme.primary) else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(definition.name, style = MaterialTheme.typography.titleLargeEmphasized, color = if (definition.enabled) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                WeekdayDotStrip(selectedDays = definition.weekdays, locale = locale, enabled = definition.enabled)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(painterResource(cueIconRes(definition.cue)), contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Text("${describeCue(context, definition.cue)} · $questionCount", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(heroTime, style = MaterialTheme.typography.titleLargeEmphasized, color = if (definition.enabled) scheme.primary else scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                Switch(checked = definition.enabled, onCheckedChange = onToggle, modifier = Modifier.semantics { contentDescription = toggleLabel })
            }
        }
    }
}
