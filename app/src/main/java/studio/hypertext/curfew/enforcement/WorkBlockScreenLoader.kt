package studio.hypertext.curfew.enforcement

import android.content.Context
import android.content.pm.PackageManager
import android.text.format.DateFormat
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import studio.hypertext.curfew.ui.AllowedAppEntry
import studio.hypertext.curfew.ui.BlockTimeLeft
import studio.hypertext.curfew.ui.WorkBlockCopy
import studio.hypertext.curfew.ui.WorkBlockScreenState
import kotlin.time.Instant

/**
 * Builds [WorkBlockScreenState] from the stored block. It calls PackageManager and decodes
 * icons, so callers run it off the main thread.
 */
internal class WorkBlockScreenLoader(
    private val context: Context,
) {
    private val pm: PackageManager = context.packageManager

    /**
     * The screen state for [block] at [nowMs], naming [blockedPackage] when Curfew knows it and
     * carrying the judge's [blockReason].
     */
    fun load(
        block: EnforcementSession,
        blockedPackage: String?,
        blockReason: String?,
        alwaysAllowed: Set<String>,
        nowMs: Long,
    ): WorkBlockScreenState {
        val end = block.claims.latestFixedEnd()
        val task = block.claims.openEndedLabel()
        val start =
            block.claims
                .filter { it.endEpochMs != null }
                .minOfOrNull { it.startEpochMs } ?: block.startEpochMs
        return WorkBlockScreenState(
            label = block.label.ifBlank { "Work block" },
            taskTitle = task,
            timeLeft =
                end?.let {
                    BlockTimeLeft(
                        fraction = WorkBlockCopy.fractionLeft(start, it, nowMs),
                        text =
                            WorkBlockCopy
                                .timeLeftText(it - nowMs, DateFormat.getTimeFormat(context).format(it)),
                    )
                },
            // Curfew's own stop button opens this screen with nothing blocked, so it names no app.
            blockedLine =
                blockedPackage?.let { WorkBlockCopy.blockedLine(nameOf(it), end?.let(::shortTime), task) },
            blockReason = blockReason,
            allowedApps =
                launchable(block.allowedAppPackages + alwaysAllowed)
                    .mapNotNull { pkg -> nameOf(pkg)?.let { AllowedAppEntry(pkg, it, iconOf(pkg)) } }
                    .sortedBy { it.name.lowercase() },
        )
    }

    /**
     * The allowed app the owner had open most recently, so "Back to work" returns there. Null
     * when Usage access is off or none of them ran in the last [LOOKBACK_MS].
     */
    fun recentAllowedPackage(
        block: EnforcementSession,
        alwaysAllowed: Set<String>,
        nowMs: Long,
    ): String? {
        val allowed = launchable(block.allowedAppPackages + alwaysAllowed).toSet()
        val events = UsageStatsResumedEventSource(context).resumedBetween(nowMs - LOOKBACK_MS, nowMs)
        return mostRecentAllowed(events, allowed)
    }

    private fun launchable(packages: Set<String>): List<String> =
        packages.filter { it != context.packageName && pm.getLaunchIntentForPackage(it) != null }

    private fun nameOf(pkg: String): String? =
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()

    private fun iconOf(pkg: String): ImageBitmap? {
        icons.get(pkg)?.let { return it }
        val bitmap =
            runCatching { pm.getApplicationIcon(pkg).toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull()
                ?: return null
        icons.put(pkg, bitmap)
        return bitmap
    }

    private fun shortTime(epochMs: Long): String {
        val localTime =
            Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZoneContext.System.currentTimeZone()).time
        val format = if (DateFormat.is24HourFormat(context)) SHORT_24H_FORMAT else SHORT_12H_FORMAT
        return format.format(localTime)
    }

    /** Process-wide icon cache, so reopening the block screen decodes nothing. */
    private companion object {
        const val ICON_PX = 144
        const val LOOKBACK_MS = 12 * 60 * 60 * 1000L
        val icons = LruCache<String, ImageBitmap>(48)
        val SHORT_24H_FORMAT =
            LocalTime.Format {
                hour(Padding.NONE)
                char(':')
                minute()
            }
        val SHORT_12H_FORMAT =
            LocalTime.Format {
                amPmHour(Padding.NONE)
                char(':')
                minute()
            }
    }
}

/** The newest event among [allowed] packages, or null. */
internal fun mostRecentAllowed(
    events: List<ResumedEvent>,
    allowed: Set<String>,
): String? = events.filter { it.packageName in allowed }.maxByOrNull { it.timestampMs }?.packageName
