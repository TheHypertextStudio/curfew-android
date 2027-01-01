package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import studio.hypertext.curfew.R
import studio.hypertext.curfew.platform.formatLocalizedWeekdayMonthDay
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.rememberAppLocale

/**
 * Card for one rating question's month: the question, the month's average, the picked day's
 * rating (the latest one until a day is picked), and the day-by-day chart.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrendCard(trend: QuestionTrend) {
    val locale = rememberAppLocale()
    val scheme = MaterialTheme.colorScheme
    val days = trend.trend.days
    var picked by remember(days) { mutableStateOf(days.indexOfLast { it.average != null }.takeIf { it >= 0 }) }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(CurfewRadii.Card), color = scheme.surfaceContainerLow) {
        Column(
            Modifier.padding(CurfewSpacing.CardInset),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        ) {
            if (trend.checkpointName.isNotBlank()) {
                Text(
                    trend.checkpointName,
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                trend.prompt,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val average = trend.trend.overallAverage
            if (average == null) {
                Text(
                    stringResource(R.string.checkpoint_trend_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text(
                        String.format(locale, "%.1f", average),
                        style = MaterialTheme.typography.displaySmallEmphasized,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Text(
                        stringResource(R.string.checkpoint_trend_average_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = CurfewSpacing.Tight).alignByBaseline(),
                    )
                    val day = picked?.let(days::getOrNull)
                    val rating = day?.average
                    if (day != null && rating != null) {
                        val value =
                            if (rating % 1.0 ==
                                0.0
                            ) {
                                rating.toInt().toString()
                            } else {
                                "%.1f".format(locale, rating)
                            }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(
                                stringResource(R.string.checkpoint_trend_day_rating, value, trend.scaleMax),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                textAlign = TextAlign.End,
                            )
                            Text(
                                formatLocalizedWeekdayMonthDay(day.date, locale),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
                TrendChart(days, trend.scaleMax, average, picked, onPick = { picked = it })
            }
        }
    }
}
