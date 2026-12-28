package studio.hypertext.curfew.sync

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import kotlin.time.Instant

/** Encodes and decodes finished checkpoint history as `CheckpointEntryV1` JSON. It performs no I/O. */
object CheckpointEntryCodec {
    /**
     * Encodes a resolved [HistoryRecord] as `CheckpointEntryV1` JSON.
     *
     * Returns null while the response is still `OPEN`, because only resolved
     * entries belong in sync history. Otherwise writes `schemaVersion` 1, the
     * lowercased response and checkpoint ids, the checkpoint name snapshot,
     * `askedAt` as a UTC ISO-8601 instant, `askedOn` as the `YYYY-MM-DD` date in
     * [zoneId], the lowercase status (`answered`, `skipped`, or `missed`), and
     * `resolvedAt` when it is non-null. Each answer becomes an object keyed by
     * `questionId` with the snapshot `prompt` and a `value`, plus `scaleMax` for
     * ratings; blank text answers are omitted.
     */
    fun encodeEntry(
        record: HistoryRecord,
        zoneId: TimeZone,
    ): String? {
        val response = record.response
        val status =
            when (response.status) {
                ResponseStatus.OPEN -> return null
                ResponseStatus.ANSWERED -> "answered"
                ResponseStatus.SKIPPED -> "skipped"
                ResponseStatus.MISSED -> "missed"
            }
        val payload =
            buildJsonObject {
                put("schemaVersion", CHECKPOINT_SCHEMA_VERSION)
                put("id", response.id.lowercase())
                put("checkpointId", response.checkpointId.lowercase())
                put("checkpointName", response.checkpointName)
                put("askedAt", response.firedAt.toString())
                put(
                    "askedOn",
                    response.firedAt
                        .toLocalDateTime(zoneId)
                        .date
                        .toString(),
                )
                put("status", status)
                response.resolvedAt?.let { put("resolvedAt", it.toString()) }
                put("answers", encodeEntryAnswers(record))
            }
        return checkpointWireJson.encodeToString(JsonObject.serializer(), payload)
    }

    /**
     * Decodes one `CheckpointEntryV1` payload into a finished [HistoryRecord].
     *
     * A choice arrives as its label without the other options, so the record keeps that one label
     * at index 0. Throws [IllegalArgumentException] for malformed JSON or missing fields.
     */
    fun decodeEntry(rawJson: String): HistoryRecord {
        val root =
            runCatching { checkpointWireJson.parseToJsonElement(rawJson).jsonObject }.getOrElse { error ->
                throw IllegalArgumentException("invalid checkpoint entry JSON", error)
            }
        require(root.requiredInt("schemaVersion") == CHECKPOINT_SCHEMA_VERSION) {
            "unsupported checkpoint entry schemaVersion"
        }
        val answers =
            root
                .requiredArray("answers")
                .map { it.jsonObject }
                .associateBy { it.requiredString("questionId") }
        return HistoryRecord(
            response =
                CheckpointResponse(
                    id = root.requiredString("id"),
                    checkpointId = root.requiredString("checkpointId"),
                    checkpointName = root.requiredString("checkpointName"),
                    firedAt = parseInstant(root.requiredString("askedAt")),
                    resolvedAt = root.stringOrNull("resolvedAt")?.let(::parseInstant),
                    status = decodeStatus(root.requiredString("status")),
                    answers = answers.mapValues { (_, answer) -> decodeAnswer(answer) },
                ),
            prompts = answers.mapValues { (_, answer) -> answer.requiredString("prompt") },
            optionLabels =
                answers
                    .filterValues { it.requiredString("kind") == "choice" }
                    .mapValues { (_, answer) -> listOf(answer.requiredString("value")) },
            scaleMax =
                answers
                    .mapNotNull { (id, answer) -> answer["scaleMax"]?.jsonPrimitive?.intOrNull?.let { id to it } }
                    .toMap(),
        )
    }

    private fun decodeAnswer(answer: JsonObject): Answer =
        when (val kind = answer.requiredString("kind")) {
            "rating" -> {
                Answer.Rating(answer.requiredInt("value"))
            }

            "yes_no" -> {
                Answer.YesNo(
                    answer["value"]?.jsonPrimitive?.booleanOrNull
                        ?: throw IllegalArgumentException("missing yes or no value"),
                )
            }

            "choice" -> {
                Answer.Choice(0)
            }

            "text" -> {
                Answer.Text(answer.requiredString("value"))
            }

            else -> {
                throw IllegalArgumentException("unsupported checkpoint answer kind: $kind")
            }
        }

    private fun decodeStatus(raw: String): ResponseStatus =
        when (raw) {
            "answered" -> ResponseStatus.ANSWERED
            "skipped" -> ResponseStatus.SKIPPED
            "missed" -> ResponseStatus.MISSED
            else -> throw IllegalArgumentException("unknown checkpoint entry status: $raw")
        }

    private fun parseInstant(raw: String): Instant =
        runCatching { Instant.parse(raw) }.getOrElse { error ->
            throw IllegalArgumentException("invalid instant: $raw", error)
        }

    /** Builds the entry `answers` array from the record, skipping blank text answers. */
    private fun encodeEntryAnswers(record: HistoryRecord): JsonArray =
        buildJsonArray {
            for ((questionId, answer) in record.response.answers) {
                encodeEntryAnswer(this, questionId, answer, record)
            }
        }

    /** Writes one answer into the entry `answers` array, skipping blank text answers. */
    private fun encodeEntryAnswer(
        builder: JsonArrayBuilder,
        questionId: String,
        answer: Answer,
        record: HistoryRecord,
    ) {
        if (answer is Answer.Text && answer.value.isBlank()) return
        builder.add(
            buildJsonObject {
                when (answer) {
                    is Answer.Rating -> {
                        put("kind", "rating")
                        put("questionId", questionId)
                        put("prompt", promptFor(record, questionId))
                        put("value", answer.value)
                        record.scaleMax[questionId]?.let { put("scaleMax", it) }
                    }

                    is Answer.YesNo -> {
                        put("kind", "yes_no")
                        put("questionId", questionId)
                        put("prompt", promptFor(record, questionId))
                        put("value", answer.value)
                    }

                    is Answer.Choice -> {
                        val label = record.optionLabels[questionId]?.getOrNull(answer.index)
                        require(!label.isNullOrBlank()) {
                            "missing choice option label for $questionId[${answer.index}]"
                        }
                        put("kind", "choice")
                        put("questionId", questionId)
                        put("prompt", promptFor(record, questionId))
                        put("value", label)
                    }

                    is Answer.Text -> {
                        put("kind", "text")
                        put("questionId", questionId)
                        put("prompt", promptFor(record, questionId))
                        put("value", answer.value)
                    }
                }
            },
        )
    }

    /** Returns the prompt snapshot for [questionId], falling back to the id when history has none. */
    private fun promptFor(
        record: HistoryRecord,
        questionId: String,
    ): String = record.prompts[questionId] ?: questionId
}
