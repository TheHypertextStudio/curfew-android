package studio.hypertext.curfew.ui

import androidx.compose.ui.graphics.ImageBitmap

/** An app the owner can still open during the block, with its launcher icon once loaded. */
internal data class AllowedAppEntry(
    val packageName: String,
    val name: String,
    val icon: ImageBitmap? = null,
)

/** How much of a timed block is left: [fraction] runs from 1 at the start to 0 at the end. */
internal data class BlockTimeLeft(
    val fraction: Float,
    val text: String,
)

/**
 * Everything the block screen shows. The activity builds it off the main thread from the stored
 * block, so the composable makes no PackageManager or clock calls. [blockReason] is the
 * work-block judge's sentence for why the app was blocked; the screen does not show it yet.
 * [asking] is true while the owner is typing why they want to stop, and [exitWait] is set while
 * an early exit counts down.
 */
internal data class WorkBlockScreenState(
    val label: String,
    val taskTitle: String?,
    val timeLeft: BlockTimeLeft?,
    val blockedLine: String?,
    val allowedApps: List<AllowedAppEntry>,
    val blockReason: String? = null,
    val asking: Boolean = false,
    val exitWait: BlockExitWait? = null,
) {
    /** The panel part to show; a pending exit wins over the question. */
    val panelMode: BlockPanelMode
        get() =
            when {
                exitWait != null -> BlockPanelMode.WAITING
                asking -> BlockPanelMode.ASKING
                else -> BlockPanelMode.MAIN
            }
}

/** Pure text and progress rules for the block screen, kept apart from Android for unit tests. */
internal object WorkBlockCopy {
    /**
     * "47 minutes left · until 1:02 PM". [endLabel] is the end time in the owner's clock format.
     */
    fun timeLeftText(
        remainingMs: Long,
        endLabel: String,
    ): String = "${durationLeft(remainingMs)} · until $endLabel"

    /** "Less than a minute left", "1 minute left", "47 minutes left", "1 hour 5 minutes left". */
    fun durationLeft(remainingMs: Long): String {
        val minutes = ((remainingMs + MINUTE_MS - 1) / MINUTE_MS).coerceAtLeast(0)
        if (remainingMs < MINUTE_MS) return "Less than a minute left"
        val hours = minutes / 60
        val rest = minutes % 60
        val hourPart = if (hours == 1L) "1 hour" else "$hours hours"
        val minutePart = if (rest == 1L) "1 minute" else "$rest minutes"
        return when {
            hours == 0L -> "$minutePart left"
            rest == 0L -> "$hourPart left"
            else -> "$hourPart $minutePart left"
        }
    }

    /** Share of the block still to run, clamped to 0..1; 0 when the block has no length. */
    fun fractionLeft(
        startMs: Long,
        endMs: Long,
        nowMs: Long,
    ): Float {
        val total = endMs - startMs
        if (total <= 0) return 0f
        return ((endMs - nowMs).toFloat() / total).coerceIn(0f, 1f)
    }

    /**
     * The one line about the app Curfew just blocked. [shortEnd] is the end time without AM/PM,
     * and [task] is the open-ended Docket task that keeps the block going.
     */
    fun blockedLine(
        appName: String?,
        shortEnd: String?,
        task: String?,
    ): String {
        val app = appName ?: "That app"
        return when {
            shortEnd != null -> "$app can wait until $shortEnd."
            task != null -> "$app can wait until you finish this task."
            else -> "$app can wait until this block ends."
        }
    }

    /** "Ends in 10 minutes", "Ends in 1 minute", "Ends in less than a minute". */
    fun exitCountdown(remainingMs: Long): String {
        if (remainingMs < MINUTE_MS) return "Ends in less than a minute"
        val minutes = (remainingMs + MINUTE_MS - 1) / MINUTE_MS
        return if (minutes == 1L) "Ends in 1 minute" else "Ends in $minutes minutes"
    }

    private const val MINUTE_MS = 60_000L
}
