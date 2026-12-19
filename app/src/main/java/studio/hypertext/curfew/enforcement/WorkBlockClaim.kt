package studio.hypertext.curfew.enforcement

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The automatic or manual origin of a work block. The serial names are persisted inside the
 * session's claim list, so renaming one would orphan claims written by an older build.
 */
@Serializable
enum class WorkBlockSource {
    @SerialName("schedule")
    SCHEDULE,

    @SerialName("calendar")
    CALENDAR,

    @SerialName("docket")
    DOCKET,

    @SerialName("manual")
    MANUAL,
}

/**
 * One source's request that a work block run now. [key] identifies a single occurrence (one
 * schedule window on one date, one calendar event instance, one Docket time record, one manual
 * start), so a cancelled occurrence can be suppressed without suppressing the next one.
 *
 * A null [endEpochMs] means the claim is open-ended: it lasts only while its source keeps
 * confirming it, which is how a running Docket task holds a block. Fixed claims last until
 * their end even if the source later reports an earlier end or stops reporting them.
 *
 * [details] carries what the source says about the work, such as calendar event notes, for the
 * work-block judge. Claims written before it existed decode with an empty value.
 */
@Serializable
data class WorkBlockClaim(
    val key: String,
    val source: WorkBlockSource,
    val label: String,
    val startEpochMs: Long,
    val endEpochMs: Long?,
    val allowedPackages: Set<String>,
    val details: String = "",
) {
    /** True when this claim no longer holds the block at [nowEpochMs]. */
    fun isOverAt(nowEpochMs: Long): Boolean = endEpochMs != null && endEpochMs <= nowEpochMs

    /** Limits shared with `WorkBlockContext` in curfew-protocols. */
    companion object {
        /** The protocol's longest `details`; longer notes are cut before they are stored. */
        const val DETAILS_LIMIT = 4000
    }
}

/**
 * The latest fixed end among [claims], or null when none has a fixed end. The block screen uses
 * it for the "until" time; an open-ended claim can keep the block running past it.
 */
fun List<WorkBlockClaim>.latestFixedEnd(): Long? = mapNotNull { it.endEpochMs }.maxOrNull()

/** The label of the first open-ended claim, which names the Docket task holding the block. */
fun List<WorkBlockClaim>.openEndedLabel(): String? = firstOrNull { it.endEpochMs == null }?.label
