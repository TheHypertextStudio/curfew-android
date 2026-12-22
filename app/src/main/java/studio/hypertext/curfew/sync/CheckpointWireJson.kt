package studio.hypertext.curfew.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** Wire schema version of both checkpoint payloads. */
internal const val CHECKPOINT_SCHEMA_VERSION = 1

/** Lenient reader: unknown wire fields from newer producers do not break decoding. */
internal val checkpointWireJson: Json = Json { ignoreUnknownKeys = true }

/** Reads a required string field or throws [IllegalArgumentException] when absent or not a string. */
internal fun JsonObject.requiredString(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull
        ?: throw IllegalArgumentException("missing string field: $key")

/** Reads a required integer field or throws [IllegalArgumentException] when absent or not an integer. */
internal fun JsonObject.requiredInt(key: String): Int =
    this[key]?.jsonPrimitive?.intOrNull
        ?: throw IllegalArgumentException("missing integer field: $key")

/** Reads an optional string field, returning null when absent or not a string. */
internal fun JsonObject.stringOrNull(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

/** Reads a required array field or throws [IllegalArgumentException] when absent or not an array. */
internal fun JsonObject.requiredArray(key: String): JsonArray =
    this[key]?.jsonArray ?: throw IllegalArgumentException("missing array field: $key")
