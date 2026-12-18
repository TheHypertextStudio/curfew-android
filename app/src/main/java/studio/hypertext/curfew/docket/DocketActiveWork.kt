package studio.hypertext.curfew.docket

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Docket's time-tracking state for the signed-in owner, as `docket://hub/active-work` reports
 * it. The serial names are Docket's wire values.
 */
@Serializable
enum class DocketTrackingState {
    @SerialName("running")
    RUNNING,

    @SerialName("paused")
    PAUSED,

    @SerialName("idle")
    IDLE,
}

/**
 * The subset of the Docket task that Curfew needs to name and end a work block. Unknown wire
 * fields are ignored so Docket can add context without breaking Android.
 */
@Serializable
data class DocketActiveWorkTask(
    val id: String,
    @SerialName("organizationId") val organizationId: String,
    val title: String,
    val stateType: String,
) {
    /** True once Docket reports the task done, cancelled, or archived. */
    val isTerminal: Boolean get() = isTerminal(stateType)

    /** Terminal-state rule shared with the macOS client. */
    companion object {
        /** Normalizes `snake_case` and case so every Docket spelling of done matches. */
        fun isTerminal(stateType: String): Boolean =
            stateType.lowercase().replace('_', '-') in
                setOf("complete", "completed", "canceled", "cancelled", "archived")
    }
}

/**
 * One `active-work/1` document. [recordId] identifies the running time record, so a stopped and
 * restarted timer on the same task becomes a new block occurrence.
 */
@Serializable
data class DocketActiveWork(
    val schemaVersion: String,
    val tracking: DocketTrackingState,
    @SerialName("recordId") val recordId: String? = null,
    val task: DocketActiveWorkTask? = null,
)

/** Decodes Docket's active-work resource text and rejects any other schema version. */
object DocketActiveWorkCodec {
    private val json = Json { ignoreUnknownKeys = true }

    /** The only active-work schema this client understands. */
    const val SCHEMA_VERSION = "active-work/1"

    /** Parses [text] or throws [DocketProtocolException] when it is not `active-work/1`. */
    fun decode(text: String): DocketActiveWork {
        val work =
            runCatching { json.decodeFromString(DocketActiveWork.serializer(), text) }
                .getOrElse { throw DocketProtocolException("Active work is not valid JSON") }
        if (work.schemaVersion != SCHEMA_VERSION) throw DocketProtocolException("Unsupported active work schema")
        return work
    }
}

/** Docket answered with something this client cannot trust, so the poll counts as failed. */
class DocketProtocolException(
    message: String,
) : Exception(message)
