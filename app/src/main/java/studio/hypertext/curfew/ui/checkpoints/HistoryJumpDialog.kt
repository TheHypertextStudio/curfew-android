package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import kotlinx.datetime.Month
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toJavaMonth
import kotlinx.datetime.yearMonth
import studio.hypertext.curfew.R
import studio.hypertext.curfew.ui.CurfewAlpha
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.rememberAppLocale
import studio.hypertext.curfew.ui.rememberToday
import java.time.format.TextStyle

/** Number of month tiles per row inside [MonthYearJumpDialog]. */
private const val MONTH_PICKER_COLUMNS = 3

/**
 * Dialog for jumping to any month in [yearRange], with scrollable year chips on top and a 3-column
 * month grid below. Months after the current calendar month are disabled.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MonthYearJumpDialog(
    currentMonth: YearMonth,
    yearRange: IntRange,
    onDismiss: () -> Unit,
    onConfirm: (YearMonth) -> Unit,
) {
    val locale = rememberAppLocale()
    val maxMonth = rememberToday().yearMonth
    var pickedYear by rememberSaveable { mutableIntStateOf(currentMonth.year) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.checkpoint_history_pick_period)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.CardGap)) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                ) {
                    yearRange.reversed().forEach { year ->
                        FilterChip(
                            selected = pickedYear == year,
                            onClick = { pickedYear = year },
                            label = { Text(year.toString()) },
                        )
                    }
                }
                Month.entries.chunked(MONTH_PICKER_COLUMNS).forEach { rowMonths ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                        rowMonths.forEach { month ->
                            val candidate = YearMonth(pickedYear, month)
                            val enabled = candidate <= maxMonth
                            val selected = candidate == currentMonth
                            val tileCorner by animateDpAsState(
                                if (selected) CurfewRadii.Card else CurfewRadii.TopBarPrimary,
                                curfewSpatialSpec(),
                                label = "month_tile_corner",
                            )
                            val tileBg by animateColorAsState(
                                targetValue =
                                    when {
                                        selected -> {
                                            MaterialTheme.colorScheme.primaryContainer
                                        }

                                        enabled -> {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        }

                                        else -> {
                                            MaterialTheme.colorScheme.surfaceContainer
                                                .copy(alpha = CurfewAlpha.MUTED_LABEL)
                                        }
                                    },
                                animationSpec = curfewEffectsSpec(),
                                label = "month_tile_bg",
                            )
                            val tileFg by animateColorAsState(
                                targetValue =
                                    when {
                                        !enabled -> {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                .copy(alpha = CurfewAlpha.MUTED_LABEL)
                                        }

                                        selected -> {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        }

                                        else -> {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    },
                                animationSpec = curfewEffectsSpec(),
                                label = "month_tile_fg",
                            )
                            val tileShape = RoundedCornerShape(tileCorner)
                            Surface(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .heightIn(min = CheckpointMetrics.CalendarMonthMinHeight)
                                        .clip(tileShape)
                                        .clickable(enabled = enabled) { onConfirm(candidate) },
                                shape = tileShape,
                                color = tileBg,
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = CurfewSpacing.ListRowGap),
                                ) {
                                    Text(
                                        month.toJavaMonth().getDisplayName(TextStyle.SHORT, locale),
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        color = tileFg,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.checkpoint_dialog_cancel)) } },
    )
}
