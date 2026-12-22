package studio.hypertext.curfew.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseSchedule
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** Warm amber fill used for the rising sun semicircle in [CurfewHorizonMark]. */
private val HorizonSunColor = Color(0xFFE98243)

/** Default width of [CurfewHorizonMark] matching the 4:3 horizon aspect ratio. */
private val HorizonMarkDefaultWidth = 28.dp

/** Default height of [CurfewHorizonMark] matching the 4:3 horizon aspect ratio. */
private val HorizonMarkDefaultHeight = 24.dp

/** Logical coordinate-space width of the horizon vector mark. */
private const val HORIZON_VIEWPORT_WIDTH = 48f

/** Logical coordinate-space height of the horizon vector mark. */
private const val HORIZON_VIEWPORT_HEIGHT = 36f

/** Sun arc bounding-box left offset inside the logical horizon viewport. */
private const val SUN_ARC_LEFT = 7f

/** Sun arc bounding-box top offset inside the logical horizon viewport. */
private const val SUN_ARC_TOP = 6f

/** Sun arc diameter inside the logical horizon viewport. */
private const val SUN_ARC_DIAMETER = 34f

/** Starting sweep angle (left horizon) for the half-circle sun arc. */
private const val SUN_ARC_START_ANGLE = 180f

/** Half-circle sweep angle drawing the upper half of the rising sun. */
private const val SUN_ARC_SWEEP_ANGLE = 180f

/** Horizontal bar left offset in the logical horizon viewport. */
private const val HORIZON_BAR_LEFT = 2f

/** Horizontal bar top offset placing it just beneath the sun semicircle. */
private const val HORIZON_BAR_TOP = 29f

/** Horizontal bar width spanning nearly the full logical horizon viewport. */
private const val HORIZON_BAR_WIDTH = 44f

/** Horizontal bar stroke height inside the logical horizon viewport. */
private const val HORIZON_BAR_HEIGHT = 5f

/** Minimum row width per font scale before [SettingRow] hides leading icons to protect label room. */
private const val SETTING_ROW_LEADING_ICON_MIN_WIDTH_DP = 180f

/** Upper font-size ceiling in sp when auto-fitting the hero wake time inside [DailyAlarmTime]. */
private const val ALARM_TIME_MAX_FONT_SP = 100f

/** Lower font-size floor in sp when binary-searching the largest single-line wake time fit. */
private const val ALARM_TIME_MIN_FONT_SP = 8f

/** Binary search iteration count for fitting [DailyAlarmTime] to container width. */
private const val ALARM_TIME_FIT_ITERATIONS = 10

/** Extra pixel safety buffer prevented right-edge glyph clipping during wake-time measurement. */
private const val MEASURED_TEXT_PADDING_PX = 2

/** Tight display tracking keeping multi-digit wake times visually cohesive. */
private val AlarmTimeLetterSpacing = (-1).sp

/** Minimum numeric-to-AM/PM font ratio before moving the period marker onto its own line. */
private const val PERIOD_INLINE_MIN_SCALE = 2.5f

/** Days in a standard Monday–Friday workweek used to summarize repeating weekday schedules. */
private const val WORKWEEK_DAY_COUNT = 5

/** Days in a full calendar week used to detect daily repeating alarms. */
private const val FULL_WEEK_DAY_COUNT = 7

/**
 * Curfew's reusable brand mark for navigation and welcome surfaces. Size is supplied by the
 * caller when it differs from the default.
 */
@Composable
internal fun CurfewHorizonMark(modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val sizedModifier =
        if (modifier == Modifier) {
            Modifier.size(HorizonMarkDefaultWidth, HorizonMarkDefaultHeight)
        } else {
            modifier
        }
    Canvas(sizedModifier) {
        val scale = minOf(size.width / HORIZON_VIEWPORT_WIDTH, size.height / HORIZON_VIEWPORT_HEIGHT)
        val left = (size.width - HORIZON_VIEWPORT_WIDTH * scale) / 2f
        val top = (size.height - HORIZON_VIEWPORT_HEIGHT * scale) / 2f
        drawArc(
            HorizonSunColor,
            SUN_ARC_START_ANGLE,
            SUN_ARC_SWEEP_ANGLE,
            true,
            Offset(left + SUN_ARC_LEFT * scale, top + SUN_ARC_TOP * scale),
            Size(SUN_ARC_DIAMETER * scale, SUN_ARC_DIAMETER * scale),
        )
        drawRect(
            ink,
            Offset(left + HORIZON_BAR_LEFT * scale, top + HORIZON_BAR_TOP * scale),
            Size(HORIZON_BAR_WIDTH * scale, HORIZON_BAR_HEIGHT * scale),
        )
    }
}

/**
 * Reusable scrollable layout for a task screen. It applies shared content width, spacing, and
 * padding without owning task state.
 */
private fun Modifier.taskContentBounds(inDetailPane: Boolean): Modifier =
    if (inDetailPane) {
        fillMaxSize().imePadding()
    } else {
        widthIn(max = CurfewPaneRatios.MaxTaskColumnWidth).fillMaxSize().imePadding()
    }

@Composable
internal fun TaskContent(
    spacing: Dp = CurfewSpacing.Comfortable,
    verticalPadding: Dp = CurfewSpacing.SheetPadding,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inDetailPane = LocalInSettingsDetailPane.current
    // The screen scaffold owns top/horizontal safe areas while children pad for the bottom bar.
    val spatialDp = curfewSpatialSpec<Dp>()
    BoxWithConstraints(Modifier.taskContentBounds(inDetailPane)) {
        val targetGutter =
            when {
                inDetailPane -> CurfewSpacing.Comfortable
                maxWidth < CurfewBreakpoints.MediumWindow -> CurfewSpacing.ScreenMargin
                else -> CurfewSpacing.Comfortable
            }
        val gutter by animateDpAsState(targetGutter, spatialDp, label = "task_gutter")
        val topPadding = if (inDetailPane) CurfewSpacing.Compact else verticalPadding
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(LocalTaskInitialScroll.current))
                .safeBottomInsetPadding()
                .padding(start = gutter, end = gutter, top = topPadding, bottom = verticalPadding),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/** Displays a task status or error with the matching color and semantics. */
@Composable
internal fun TaskMessage(
    message: String,
    error: Boolean = false,
) {
    Text(
        message,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * A clickable settings row with a title, optional supporting detail, and optional icon. The
 * caller owns what the action does.
 */
@Composable
internal fun SettingRow(
    title: String,
    detail: String? = null,
    @DrawableRes icon: Int? = null,
    onClick: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showLeadingIcon =
            maxWidth.value / LocalDensity.current.fontScale.coerceAtLeast(1f) >= SETTING_ROW_LEADING_ICON_MIN_WIDTH_DP
        ListItem(
            modifier = Modifier.fullWidthHeroAction().clickable(role = Role.Button, onClick = onClick),
            supportingContent = detail?.let { { SettingsRowDetail(it) } },
            leadingContent =
                icon?.takeIf { showLeadingIcon }?.let {
                    {
                        Icon(
                            painterResource(it),
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
            trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right_rounded), null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            SettingsRowTitle(title)
        }
    }
}

/**
 * Formats a wake time using an explicit 12- or 24-hour preference and [locale] conventions via
 * `DateFormat.getBestDateTimePattern`.
 */
internal fun timeLabel(
    time: LocalTime,
    use24Hour: Boolean,
    locale: Locale,
): String = formatTimeFor(time, use24Hour, locale)

/**
 * Formats a wake time inside Compose using the ambient [rememberUse24HourFormat] and [rememberAppLocale].
 */
@Composable
internal fun timeLabel(time: LocalTime): String = formatTime(time)

/**
 * Builds the localized display label for a one-time or repeating Sunrise schedule using [rememberAppLocale].
 */
@Composable
internal fun recurrenceLabel(schedule: SunriseSchedule): String {
    val locale = rememberAppLocale()
    schedule.onceDate?.let {
        return it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }
    if (schedule.weekdays.size == FULL_WEEK_DAY_COUNT) return stringResource(R.string.daily_recurrence_every_day)
    if (schedule.weekdays == DayOfWeek.entries.take(WORKWEEK_DAY_COUNT).toSet()) {
        return stringResource(R.string.daily_recurrence_weekdays)
    }
    return DayOfWeek.entries
        .filter {
            it in schedule.weekdays
        }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
}

/**
 * Displays the saved Sunrise alarm and setup state with `LookaheadScope` reflow between stacked
 * phone and two-column tablet arrangements. The caller supplies edit, check-in, readiness, and
 * toggle actions.
 */
@Composable
internal fun SunriseDailyScreen(
    alarm: SavedSunriseAlarm?,
    conditionLabel: String?,
    conditionVerified: Boolean,
    canArm: Boolean,
    busy: Boolean,
    error: String?,
    onEdit: () -> Unit,
    onCheckIn: () -> Unit,
    onSetup: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val hasRail = LocalCurfewHasNavigationRail.current
    val motion = LocalCurfewMotion.current
    val fade = curfewEffectsSpec<Float>()
    AnimatedContent(
        targetState = hasRail,
        transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
        label = "daily_rail_layout",
    ) { besideRail ->
        // Only the incoming layout may own the shared wake time while the two cross-fade.
        CompositionLocalProvider(LocalCurfewMotion provides motion.takeIf { besideRail == hasRail }) {
            if (besideRail) {
                // Beside the navigation rail the alarm is the whole page, so it takes the whole pane.
                DailyAlarmStage(
                    alarm,
                    conditionLabel,
                    conditionVerified,
                    canArm,
                    busy,
                    error,
                    onEdit,
                    onCheckIn,
                    onSetup,
                    onToggle,
                )
            } else {
                DailyAlarmCards(
                    alarm,
                    conditionLabel,
                    conditionVerified,
                    canArm,
                    busy,
                    error,
                    onEdit,
                    onCheckIn,
                    onSetup,
                    onToggle,
                )
            }
        }
    }
}

/** The compact alarm and check-in cards used when no navigation rail is showing. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
@Composable
private fun DailyAlarmCards(
    alarm: SavedSunriseAlarm?,
    conditionLabel: String?,
    conditionVerified: Boolean,
    canArm: Boolean,
    busy: Boolean,
    error: String?,
    onEdit: () -> Unit,
    onCheckIn: () -> Unit,
    onSetup: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val scrollState = rememberScrollState(LocalTaskInitialScroll.current)
    val boundsTransform = curfewBoundsTransform()

    val currentAlarm by rememberUpdatedState(alarm)
    val currentLabel by rememberUpdatedState(conditionLabel)
    val currentVerified by rememberUpdatedState(conditionVerified)
    val currentCanArm by rememberUpdatedState(canArm)
    val currentBusy by rememberUpdatedState(busy)
    val currentError by rememberUpdatedState(error)

    LookaheadScope {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val metrics = rememberDailyLayoutMetrics(maxWidth, maxHeight)
            val alarmCardSlot =
                remember {
                    movableContentOf<DailyLayoutMetrics> { liveMetrics ->
                        DailyAlarmCard(currentAlarm, currentCanArm, currentBusy, liveMetrics, onEdit, onToggle)
                    }
                }
            val secondarySlot =
                remember {
                    movableContentOf<DailyLayoutMetrics> { liveMetrics ->
                        DailySecondarySection(
                            currentLabel,
                            currentVerified,
                            currentCanArm,
                            currentError,
                            liveMetrics,
                            onCheckIn,
                            onSetup,
                        )
                    }
                }
            val scrollModifier =
                Modifier
                    .verticalScroll(scrollState)
                    .safeBottomInsetPadding()
                    .padding(
                        start = metrics.startPad,
                        end = metrics.endPad,
                        top = metrics.verticalPad,
                        bottom = metrics.verticalPad,
                    ).imePadding()

            if (metrics.isTablet) {
                Row(
                    modifier = Modifier.fillMaxSize().then(scrollModifier),
                    horizontalArrangement = Arrangement.spacedBy(metrics.columnGap),
                    verticalAlignment = androidx.compose.ui.Alignment.Top,
                ) {
                    Box(
                        Modifier
                            .weight(
                                CurfewPaneRatios.DAILY_PRIMARY_WEIGHT,
                            ).animateBounds(this@LookaheadScope, boundsTransform = boundsTransform),
                    ) {
                        alarmCardSlot(metrics)
                    }
                    Box(
                        Modifier
                            .weight(
                                CurfewPaneRatios.DAILY_SECONDARY_WEIGHT,
                            ).animateBounds(this@LookaheadScope, boundsTransform = boundsTransform),
                    ) {
                        secondarySlot(metrics)
                    }
                }
            } else {
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = CurfewPaneRatios.MaxTaskColumnWidth)
                            .fillMaxSize()
                            .then(scrollModifier),
                    verticalArrangement = Arrangement.spacedBy(metrics.columnGap),
                ) {
                    Box(Modifier.fillMaxWidth().animateBounds(this@LookaheadScope, boundsTransform = boundsTransform)) {
                        alarmCardSlot(metrics)
                    }
                    Box(Modifier.fillMaxWidth().animateBounds(this@LookaheadScope, boundsTransform = boundsTransform)) {
                        secondarySlot(metrics)
                    }
                }
            }
        }
    }
}

/**
 * Renders the main wake time using the supplied clock format and font-size limit. It changes
 * presentation without changing the schedule.
 */
@Composable
internal fun DailyAlarmTime(
    time: LocalTime,
    modifier: Modifier = Modifier,
    maxFontSize: Float = ALARM_TIME_MAX_FONT_SP,
) {
    val use24Hour = rememberUse24HourFormat()
    val locale = rememberAppLocale()
    val numeric = time.format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm", locale))
    val period = if (use24Hour) null else time.format(DateTimeFormatter.ofPattern("a", locale))
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val numericStyle =
        MaterialTheme.typography.displayLarge.copy(
            fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
            letterSpacing = AlarmTimeLetterSpacing,
            fontFeatureSettings = "tnum",
        )
    val periodStyle = MaterialTheme.typography.titleMedium
    BoxWithConstraints(modifier) {
        val periodWidth = period?.let { measurer.measure(it, periodStyle).size.width + MEASURED_TEXT_PADDING_PX }
        // Keep the time dominant before choosing a shared AM/PM baseline.
        val minimumInlineTime =
            measurer
                .measure(
                    numeric,
                    numericStyle.copy(fontSize = (periodStyle.fontSize.value * PERIOD_INLINE_MIN_SCALE).sp),
                    maxLines = 1,
                ).size.width + MEASURED_TEXT_PADDING_PX
        val inlineGapPx = with(density) { CurfewSpacing.Tight.toPx() }
        val inlinePeriod = periodWidth != null && minimumInlineTime + periodWidth + inlineGapPx <= constraints.maxWidth
        val available =
            constraints.maxWidth - MEASURED_TEXT_PADDING_PX.toFloat() -
                if (inlinePeriod) {
                    requireNotNull(periodWidth) + inlineGapPx
                } else {
                    0f
                }
        var low = ALARM_TIME_MIN_FONT_SP
        var high = maxFontSize
        repeat(ALARM_TIME_FIT_ITERATIONS) {
            val candidate = (low + high) / 2f
            val width = measurer.measure(numeric, numericStyle.copy(fontSize = candidate.sp), maxLines = 1).size.width
            if (width <= available) low = candidate else high = candidate
        }
        val fittedStyle = numericStyle.copy(fontSize = low.sp, lineHeight = low.sp)
        if (inlinePeriod) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                verticalAlignment = androidx.compose.ui.Alignment.Bottom,
            ) {
                val numericWidth =
                    measurer.measure(numeric, fittedStyle, maxLines = 1).size.width + MEASURED_TEXT_PADDING_PX
                Text(
                    numeric,
                    style = fittedStyle,
                    maxLines = 1,
                    modifier = Modifier.width(with(density) { numericWidth.toDp() }).alignByBaseline(),
                )
                Text(
                    requireNotNull(period),
                    style = periodStyle,
                    modifier =
                        Modifier
                            .width(
                                with(density) {
                                    requireNotNull(periodWidth).toDp()
                                },
                            ).alignByBaseline(),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
                Text(numeric, style = fittedStyle, maxLines = 1, modifier = Modifier.fillMaxWidth())
                if (period != null) Text(period, style = periodStyle, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
