package studio.hypertext.curfew.unlock

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import studio.hypertext.curfew.protocols.UnlockRecordV1
import studio.hypertext.curfew.security.canonicalJsonElement
import kotlin.time.Instant

/**
 * Reads and writes the plaintext of one `unlocks` record. A record outside the shared format is
 * refused in both directions, never altered to fit.
 */
internal object UnlockRecordCodec {
    private const val MAX_TARGETS = 32
    private const val MAX_DURATION_MINUTES = 1_440L

    // Newer apps may add fields that this version does not know.
    private val json = Json { ignoreUnknownKeys = true }

    /** The canonical JSON to encrypt, or null when [record] does not fit the shared format. */
    fun encode(record: UnlockRecordV1): String? =
        record.takeIf(::fitsSharedFormat)?.let { canonicalJsonElement(json.encodeToJsonElement(it)) }

    /** The record in [text], or null when it is malformed or outside the shared format. */
    fun decode(text: String): UnlockRecordV1? =
        runCatching { json.decodeFromString<UnlockRecordV1>(text) }.getOrNull()?.takeIf(::fitsSharedFormat)

    private fun fitsSharedFormat(record: UnlockRecordV1): Boolean =
        record.schemaVersion == EarlyUnlocks.SCHEMA_VERSION &&
            EarlyUnlocks.isCanonicalId(record.id) &&
            hasValidTargets(record.targetDeviceIds) &&
            record.reason.isNotBlank() &&
            record.reason.characterCount() <= UnlockReason.MAX_LENGTH &&
            record.label.let { it == null || it.characterCount() in 1..EarlyUnlocks.MAX_LABEL_LENGTH } &&
            record.durationMinutes.let { it == null || it in 1..MAX_DURATION_MINUTES } &&
            record.startsAt.endsWith("Z") &&
            runCatching { Instant.parse(record.startsAt) }.isSuccess

    private fun hasValidTargets(targets: List<String>): Boolean =
        targets.size in 1..MAX_TARGETS &&
            targets.distinct().size == targets.size &&
            targets.all(EarlyUnlocks::isCanonicalId)
}
