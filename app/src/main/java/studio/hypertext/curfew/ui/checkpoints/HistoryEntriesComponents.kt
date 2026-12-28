package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.toJavaLocalDate
import studio.hypertext.curfew.R
import studio.hypertext.curfew.platform.formatLocalizedYearMonth
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.rememberAppLocale
import studio.hypertext.curfew.ui.rememberToday
import studio.hypertext.curfew.ui.sectionHeading
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Section label for a day's entries in the history list. Shows "Today" or "Yesterday" relative
 * to the device zone's date when the composable first composes, otherwise a localized medium date.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DayGroupHeader(date: LocalDate) {
    val today = rememberToday()
    val label =
        when (date) {
            today -> stringResource(R.string.checkpoint_history_day_today)
            today.minus(1, DateTimeUnit.DAY) -> stringResource(R.string.checkpoint_history_day_yesterday)
            else -> formatShortDate(date)
        }
    Text(
        label,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier =
            Modifier
                .padding(top = CurfewSpacing.ActionCluster, start = CurfewSpacing.Tiny)
                .sectionHeading(),
    )
}

/** Maximum character length treated as an inline trailing value next to a prompt label. */
private const val SHORT_INLINE_ANSWER_MAX_CHARS = 14

/** Divider opacity separating the card header from structured answer rows in History cards. */
private const val ANSWER_DIVIDER_ALPHA = 0.35f

/**
 * One history row: header with checkpoint title, tabular timestamp, and outcome pill badge,
 * followed by separated prompt-and-answer rows so short answers never dangle mid-line.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HistoryEntryRowCard(entry: HistoryEntry) {
    val scheme = MaterialTheme.colorScheme
    val (badgeContainer, badgeText) =
        when (entry.tone) {
            HistoryBadgeTone.RATING -> scheme.primaryContainer to scheme.onPrimaryContainer
            HistoryBadgeTone.ANSWERED -> scheme.secondaryContainer to scheme.onSecondaryContainer
            HistoryBadgeTone.WAITING -> scheme.tertiaryContainer to scheme.onTertiaryContainer
            HistoryBadgeTone.MUTED -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        }
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CurfewRadii.RowCard),
        color = scheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = CurfewSpacing.ScreenMargin, vertical = CurfewSpacing.Compact),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
                    Text(
                        entry.title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        entry.timeLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Surface(shape = CircleShape, color = badgeContainer) {
                    Text(
                        entry.badge,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = badgeText,
                        maxLines = 1,
                        softWrap = false,
                        modifier =
                            Modifier.padding(
                                horizontal = CurfewSpacing.Compact,
                                vertical = CheckpointMetrics.PillBadgeVerticalPadding,
                            ),
                    )
                }
            }
            if (entry.answers.isNotEmpty()) {
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = ANSWER_DIVIDER_ALPHA))
                Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster)) {
                    entry.answers.forEach { item -> HistoryAnswerRow(item) }
                }
            }
        }
    }
}

/** Structured prompt-and-answer row keeping short answers right-aligned and unwrapped. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryAnswerRow(item: HistoryAnswerPreview) {
    val scheme = MaterialTheme.colorScheme
    if (item.prompt != null && item.value.length <= SHORT_INLINE_ANSWER_MAX_CHARS) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                item.prompt,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                item.value,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = scheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
            item.prompt?.let { prompt ->
                Text(
                    prompt,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                item.value,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Message card shown when the history list has no rows, choosing copy by cause.
 */
@Composable
internal fun HistoryEmptyStateCard(
    hasAnyHistory: Boolean,
    isSearching: Boolean,
    monthLabel: String,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(CurfewRadii.Card), color = scheme.surfaceContainerLow) {
        Text(
            text =
                when {
                    !hasAnyHistory -> stringResource(R.string.checkpoint_history_empty)
                    isSearching -> stringResource(R.string.checkpoint_history_search_empty)
                    else -> stringResource(R.string.checkpoint_history_month_empty, monthLabel)
                },
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(CurfewSpacing.Comfortable),
        )
    }
}

/** Formats [month] with localized month and year order in the ambient [rememberAppLocale]. */
@Composable
internal fun formatYearMonthLabel(month: YearMonth): String = formatLocalizedYearMonth(month, rememberAppLocale())

/** Formats [date] with the locale's medium date style (for example "Mar 4, 2026") in the ambient [rememberAppLocale]. */
@Composable
internal fun formatShortDate(date: LocalDate): String {
    val locale = rememberAppLocale()
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date.toJavaLocalDate())
}
