package studio.hypertext.curfew.sync

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.format.char
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import kotlin.time.Duration.Companion.minutes

/**
 * Result of decoding one `CheckpointDefinitionV1` payload.
 *
 * [definition] is null when the payload carries a trigger this client cannot observe
 * (see [unsupportedTriggerKind]) or when a tombstone omits the definition body.
 * [deleted] mirrors the wire `deleted` flag and is true for tombstones.
 * [unsupportedTriggerKind] holds the unrecognized trigger `kind` (for example
 * `day_start` or `bedtime`) when [definition] was skipped for that reason, and is
 * null when the payload decoded normally.
 */
data class DecodedCheckpointDefinition(
    val definition: CheckpointDefinition?,
    val deleted: Boolean,
    val unsupportedTriggerKind: String?,
)

/**
 * Encodes and decodes the Curfew Protocols 0.1.0 checkpoint wire format.
 *
 * Definitions travel in the [CHECKPOINTS_NAMESPACE] namespace as
 * `CheckpointDefinitionV1` JSON. [CheckpointEntryCodec] handles the
 * [CHECKPOINT_ENTRIES_NAMESPACE] namespace. This codec
 * is pure: it owns only the wire mapping and performs no I/O, so callers decide
 * where encoded payloads are stored or sent. All times are local `HH:mm` values
 * unless a field is an ISO-8601 UTC instant, and ids are lowercased on the wire.
 */
object CheckpointSyncCodec {
    /** Sync namespace that carries `CheckpointDefinitionV1` payloads. */
    const val CHECKPOINTS_NAMESPACE = "checkpoints"

    /** Sync namespace that carries `CheckpointEntryV1` payloads. */
    const val CHECKPOINT_ENTRIES_NAMESPACE = "checkpoint_entries"

    /** Formats local wall-clock times as zero-padded `HH:mm` regardless of locale. */
    private val TIME_FORMAT =
        LocalTime.Format {
            hour()
            char(':')
            minute()
        }

    /**
     * Encodes [definition] as `CheckpointDefinitionV1` JSON.
     *
     * Sets `schemaVersion` to 1, lowercases the definition id, and writes the
     * schedule as a `trigger` object (`at`, `window`, or `every`), weekdays as
     * lowercase day names sorted Monday through Sunday, and each question with its
     * `kind`. Rating labels are omitted when blank. When [deleted] is true a
     * `deleted: true` tombstone flag is added; the definition body is still
     * encoded so the receiving client can identify the id to remove.
     */
    fun encodeDefinition(
        definition: CheckpointDefinition,
        deleted: Boolean = false,
    ): String {
        val payload =
            buildJsonObject {
                put("schemaVersion", CHECKPOINT_SCHEMA_VERSION)
                put("id", definition.id.lowercase())
                put("name", definition.name)
                put("enabled", definition.enabled)
                put("trigger", encodeTrigger(definition.schedule))
                put(
                    "weekdays",
                    JsonArray(
                        definition.weekdays.sortedBy { it.isoDayNumber }.map { JsonPrimitive(it.name.lowercase()) },
                    ),
                )
                put("questions", JsonArray(definition.questions.map(::encodeQuestion)))
                put("cue", encodeCue(definition.cue))
                if (deleted) {
                    put("deleted", true)
                }
            }
        return checkpointWireJson.encodeToString(JsonObject.serializer(), payload)
    }

    /**
     * Decodes one `CheckpointDefinitionV1` payload.
     *
     * Returns the rebuilt [CheckpointDefinition] together with the wire `deleted`
     * flag. A trigger kind this client cannot observe (for example `day_start` or
     * `bedtime`) is skipped cleanly: the result has a null definition and
     * [DecodedCheckpointDefinition.unsupportedTriggerKind] set to that kind, rather
     * than guessing a wall-clock time. A tombstone that omits the definition body
     * (only `schemaVersion`, `id`, and `deleted`) also yields a null definition
     * with `deleted` set.
     *
     * Throws [IllegalArgumentException] for malformed JSON, a schema version other
     * than 1, or missing or invalid fields on a supported trigger.
     */
    fun decodeDefinition(rawJson: String): DecodedCheckpointDefinition {
        val root =
            runCatching { checkpointWireJson.parseToJsonElement(rawJson) }.getOrElse { error ->
                throw IllegalArgumentException("invalid checkpoint definition JSON", error)
            }
        require(root is JsonObject) { "checkpoint definition must be a JSON object" }
        require(root.requiredInt("schemaVersion") == CHECKPOINT_SCHEMA_VERSION) {
            "unsupported checkpoint definition schemaVersion"
        }
        val deleted = root["deleted"]?.jsonPrimitive?.booleanOrNull ?: false
        val trigger =
            root["trigger"]?.jsonObject
                ?: return if (deleted) {
                    DecodedCheckpointDefinition(definition = null, deleted = true, unsupportedTriggerKind = null)
                } else {
                    throw IllegalArgumentException("checkpoint definition is missing trigger")
                }
        val triggerKind = trigger.requiredString("kind")
        if (triggerKind !in SUPPORTED_TRIGGER_KINDS) {
            return DecodedCheckpointDefinition(
                definition = null,
                deleted = deleted,
                unsupportedTriggerKind = triggerKind,
            )
        }
        val definition =
            CheckpointDefinition(
                id = root.requiredString("id"),
                name = root.requiredString("name"),
                questions = root.requiredArray("questions").map(::decodeQuestion),
                schedule = decodeTrigger(triggerKind, trigger),
                weekdays = decodeWeekdays(root.requiredArray("weekdays")),
                cue = decodeCue(root.requiredString("cue")),
                enabled =
                    root["enabled"]?.jsonPrimitive?.booleanOrNull
                        ?: throw IllegalArgumentException("checkpoint definition is missing enabled"),
            )
        return DecodedCheckpointDefinition(definition = definition, deleted = deleted, unsupportedTriggerKind = null)
    }

    /** Trigger kinds this client can observe and rebuild as a [CheckpointSchedule]. */
    private val SUPPORTED_TRIGGER_KINDS: Set<String> = setOf("at", "window", "every")

    /** Encodes a schedule as the wire `trigger` object for [CheckpointDefinition]. */
    private fun encodeTrigger(schedule: CheckpointSchedule): JsonObject =
        when (schedule) {
            is CheckpointSchedule.Fixed -> {
                buildJsonObject {
                    put("kind", "at")
                    put("time", formatTime(schedule.time))
                }
            }

            is CheckpointSchedule.Window -> {
                buildJsonObject {
                    put("kind", "window")
                    put("start", formatTime(schedule.start))
                    put("end", formatTime(schedule.end))
                }
            }

            is CheckpointSchedule.Interval -> {
                buildJsonObject {
                    put("kind", "every")
                    put("from", formatTime(schedule.from))
                    put("until", formatTime(schedule.until))
                    put("everyMinutes", schedule.every.inWholeMinutes)
                }
            }
        }

    /** Encodes one question with its discriminating `kind` for [CheckpointDefinition]. */
    private fun encodeQuestion(question: CheckpointQuestion): JsonObject =
        when (question) {
            is CheckpointQuestion.Rating -> {
                buildJsonObject {
                    put("kind", "rating")
                    put("id", question.id)
                    put("prompt", question.prompt)
                    put("scaleMax", question.scaleMax)
                    if (question.lowLabel.isNotBlank()) put("lowLabel", question.lowLabel)
                    if (question.highLabel.isNotBlank()) put("highLabel", question.highLabel)
                }
            }

            is CheckpointQuestion.YesNo -> {
                buildJsonObject {
                    put("kind", "yes_no")
                    put("id", question.id)
                    put("prompt", question.prompt)
                }
            }

            is CheckpointQuestion.Choice -> {
                buildJsonObject {
                    put("kind", "choice")
                    put("id", question.id)
                    put("prompt", question.prompt)
                    put("options", JsonArray(question.options.map(::JsonPrimitive)))
                }
            }

            is CheckpointQuestion.Text -> {
                buildJsonObject {
                    put("kind", "text")
                    put("id", question.id)
                    put("prompt", question.prompt)
                }
            }
        }

    /** Encodes a [CheckpointCue] as its lowercase wire token. */
    private fun encodeCue(cue: CheckpointCue): String =
        when (cue) {
            CheckpointCue.CHIME -> "chime"
            CheckpointCue.VIBRATE -> "vibrate"
            CheckpointCue.SILENT -> "silent"
        }

    /** Formats a local time as zero-padded `HH:mm` for the wire. */
    private fun formatTime(time: LocalTime): String = TIME_FORMAT.format(time)

    /** Rebuilds a [CheckpointSchedule] from an already-validated trigger `kind`. */
    private fun decodeTrigger(
        kind: String,
        trigger: JsonObject,
    ): CheckpointSchedule =
        when (kind) {
            "at" -> {
                CheckpointSchedule.Fixed(parseTime(trigger.requiredString("time")))
            }

            "window" -> {
                CheckpointSchedule.Window(
                    start = parseTime(trigger.requiredString("start")),
                    end = parseTime(trigger.requiredString("end")),
                )
            }

            "every" -> {
                CheckpointSchedule.Interval(
                    from = parseTime(trigger.requiredString("from")),
                    until = parseTime(trigger.requiredString("until")),
                    every = trigger.requiredInt("everyMinutes").minutes,
                )
            }

            else -> {
                throw IllegalArgumentException("unsupported checkpoint trigger kind: $kind")
            }
        }

    /** Rebuilds one question from its wire object, dispatching on its `kind`. */
    private fun decodeQuestion(element: JsonElement): CheckpointQuestion {
        val question = element.jsonObject
        return when (question.requiredString("kind")) {
            "rating" -> {
                CheckpointQuestion.Rating(
                    id = question.requiredString("id"),
                    prompt = question.requiredString("prompt"),
                    scaleMax = question.requiredInt("scaleMax"),
                    lowLabel = question.stringOrNull("lowLabel") ?: "",
                    highLabel = question.stringOrNull("highLabel") ?: "",
                )
            }

            "yes_no" -> {
                CheckpointQuestion.YesNo(
                    id = question.requiredString("id"),
                    prompt = question.requiredString("prompt"),
                )
            }

            "choice" -> {
                CheckpointQuestion.Choice(
                    id = question.requiredString("id"),
                    prompt = question.requiredString("prompt"),
                    options = question.requiredArray("options").map { it.jsonPrimitive.content },
                )
            }

            "text" -> {
                CheckpointQuestion.Text(
                    id = question.requiredString("id"),
                    prompt = question.requiredString("prompt"),
                )
            }

            else -> {
                throw IllegalArgumentException("unsupported checkpoint question kind")
            }
        }
    }

    /** Rebuilds the weekday set from lowercase day names, accepting any wire order. */
    private fun decodeWeekdays(element: JsonElement): Set<DayOfWeek> =
        element.jsonArray
            .map { dayElement ->
                val name = dayElement.jsonPrimitive.content
                DayOfWeek.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?: throw IllegalArgumentException("unknown weekday: $name")
            }.toSet()

    /** Rebuilds a [CheckpointCue] from its lowercase wire token. */
    private fun decodeCue(raw: String): CheckpointCue =
        when (raw.lowercase()) {
            "chime" -> CheckpointCue.CHIME
            "vibrate" -> CheckpointCue.VIBRATE
            "silent" -> CheckpointCue.SILENT
            else -> throw IllegalArgumentException("unknown checkpoint cue: $raw")
        }

    /** Parses a `HH:mm` local time, rejecting anything the formatter does not accept. */
    private fun parseTime(raw: String): LocalTime =
        runCatching { LocalTime.parse(raw, TIME_FORMAT) }.getOrElse { error ->
            throw IllegalArgumentException("invalid HH:mm time: $raw", error)
        }
}
