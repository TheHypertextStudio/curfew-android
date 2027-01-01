package studio.hypertext.curfew.ui

import androidx.compose.material3.adaptive.Posture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Provides the device or test override for 24-hour vs. 12-hour clock formatting so composables
 * read formatting preferences idiomatically instead of threading `Context` down the UI tree.
 */
internal val LocalUse24HourFormat = compositionLocalOf<Boolean?> { null }

/**
 * Provides the active UI [Locale] so composables and previews can override formatting without
 * reading configuration globals or injecting `Context`.
 */
internal val LocalAppLocale = compositionLocalOf<Locale?> { null }

/**
 * Allows roots, previews, and instrumentation tests to override system Reduce Motion without
 * bypassing Compose's tree-scoped configuration model.
 */
internal val LocalMotionEnabled = compositionLocalOf<Boolean?> { null }

/**
 * Holds the interface at one instant so previews and release captures can draw "today" and
 * "tomorrow" for a chosen day. The app never provides it, so screens follow the device clock.
 */
internal val LocalFixedInstant = compositionLocalOf<Instant?> { null }

/**
 * True when [CurfewNavigationRail] occupies the leading edge of the app shell so child top bars
 * and supporting panes avoid adding redundant start padding beside the rail.
 */
internal val LocalCurfewHasNavigationRail = compositionLocalOf { false }

/**
 * Start horizontal margin for destinations and supporting panes: `0.dp` when the navigation rail
 * already frames the leading edge, and [CurfewSpacing.ScreenMargin] otherwise.
 */
internal val LocalCurfewContentStartPadding = compositionLocalOf { CurfewSpacing.ScreenMargin }

/**
 * Optional fold posture override injected by instrumentation tests and previews so hinge-aware
 * layouts can be exercised deterministically alongside live device postures.
 */
internal val LocalCurfewPosture = compositionLocalOf<Posture?> { null }

/**
 * True when a settings sub-screen renders inside the right-hand Settings List-Detail sheet so
 * [TaskContent] and [SetupTaskContent] align flush to the sheet edges instead of applying full-screen
 * horizontal centering and duplicate outer safe-drawing insets.
 */
internal val LocalInSettingsDetailPane = compositionLocalOf { false }

/**
 * Layout variants evaluated on unfolded foldable landscape screens for the Checkpoints overview.
 */
internal enum class FoldableOverviewVariant {
    /** Keeps hero details on the left and active checkpoint questions on the right above a bottom strip. */
    HERO_LEFT_QUESTIONS_RIGHT,

    /** Keeps a compact hero plus visible questions in the left sheet beside a vertical checkpoint list. */
    TWO_PANE_LIST_RIGHT,
}

/**
 * Ambient variant selector controlling how wide unfolded foldable screens arrange Checkpoints overview.
 */
internal val LocalFoldableOverviewVariant = compositionLocalOf { FoldableOverviewVariant.TWO_PANE_LIST_RIGHT }

/**
 * Returns whether times should format using a 24-hour clock, reading [LocalUse24HourFormat]
 * provided at the theme root.
 */
@Composable
internal fun rememberUse24HourFormat(): Boolean = LocalUse24HourFormat.current ?: false

/**
 * Returns the active formatting [Locale], reading [LocalAppLocale] before falling back to the
 * active window configuration.
 */
@Composable
internal fun rememberAppLocale(): Locale = LocalAppLocale.current ?: LocalConfiguration.current.locales[0]

/** True unless disabled via [LocalMotionEnabled] provided at the theme root. */
@Composable
fun rememberMotionEnabled(): Boolean = LocalMotionEnabled.current ?: true

/** The instant screens compare against: [LocalFixedInstant] when provided, else the device clock. */
@Composable
internal fun currentInstant(): Instant = LocalFixedInstant.current ?: Clock.System.now()

/** The device zone's date when the caller first composes, so one screen never mixes two days. */
@Composable
internal fun rememberToday(): LocalDate {
    val fixed = LocalFixedInstant.current
    return remember(fixed) {
        (fixed ?: Clock.System.now()).toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date
    }
}
