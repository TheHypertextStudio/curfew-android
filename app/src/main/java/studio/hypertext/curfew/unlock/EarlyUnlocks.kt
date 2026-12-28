package studio.hypertext.curfew.unlock

import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.WorkBlockExitRecord
import studio.hypertext.curfew.persistence.AlarmRecoveryAuditEntity
import studio.hypertext.curfew.protocols.AuthorizedBy
import studio.hypertext.curfew.protocols.RemoteOverride
import studio.hypertext.curfew.protocols.UnlockAuthority
import studio.hypertext.curfew.protocols.UnlockRecordV1
import studio.hypertext.curfew.protocols.UnlockSubject
import java.util.UUID
import kotlin.time.Instant

/**
 * Turns each kind of early unlock on this phone into the record every Curfew app shares.
 *
 * An ID always comes from the entry itself, so describing the same entry again gives the same
 * record. A record made on this phone has no target devices until it is sent, because the phone
 * may not have joined an account yet.
 */
internal object EarlyUnlocks {
    const val SCHEMA_VERSION = 1L
    const val MAX_LABEL_LENGTH = 200

    private val canonicalId = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

    /** A work block or a bedtime the owner ended before its planned end. */
    fun fromWorkBlockExit(exit: WorkBlockExitRecord): UnlockRecordV1 {
        val kind =
            when (exit.purpose) {
                EnforcementPurpose.BEDTIME -> UnlockSubject.Lock
                EnforcementPurpose.PROTECTED_WORK -> UnlockSubject.WorkBlock
            }
        return madeHere(
            id = derivedId("${kind.value}:${exit.sessionId}:${exit.endedEpochMs}"),
            kind = kind,
            reason = exit.reason,
            at = exit.endedEpochMs,
            label = exit.label,
        )
    }

    /** An alarm the owner stopped on this phone without finishing its check-in. */
    fun fromAlarmRecovery(entry: AlarmRecoveryAuditEntity): UnlockRecordV1 =
        madeHere(
            id = entry.requestId.takeIf(::isCanonicalId) ?: derivedId("alarm:${entry.requestId}"),
            kind = UnlockSubject.Alarm,
            reason = entry.reason,
            at = entry.confirmedAt,
            label = null,
        )

    /**
     * An alarm stopped by [override], or null when another device writes the record. One override
     * can release several devices, and only the first of them records it.
     */
    fun fromRemoteOverride(
        override: RemoteOverride,
        deviceId: String,
    ): UnlockRecordV1? {
        if (override.targetDeviceIds.firstOrNull() != deviceId) return null
        return UnlockRecordV1(
            authorizedBy =
                when (override.authorizedBy) {
                    AuthorizedBy.FreshWebAal2 -> UnlockAuthority.FreshWebAal2
                    AuthorizedBy.MCPPreauthorizedClient -> UnlockAuthority.MCPPreauthorizedClient
                    AuthorizedBy.MCPUserApproval -> UnlockAuthority.MCPUserApproval
                },
            durationMinutes = override.durationMinutes,
            id = override.overrideId,
            kind = UnlockSubject.Alarm,
            reason = override.reason.trim(),
            schemaVersion = SCHEMA_VERSION,
            startsAt = Instant.parse(override.startsAt).toString(),
            targetDeviceIds = override.targetDeviceIds,
        )
    }

    fun isCanonicalId(id: String): Boolean = canonicalId.matches(id)

    private fun madeHere(
        id: String,
        kind: UnlockSubject,
        reason: String,
        at: Long,
        label: String?,
    ) = UnlockRecordV1(
        authorizedBy = UnlockAuthority.Device,
        id = id,
        kind = kind,
        label = label?.trim()?.takeCharacters(MAX_LABEL_LENGTH)?.takeIf(String::isNotBlank),
        reason = reason.trim(),
        schemaVersion = SCHEMA_VERSION,
        startsAt = Instant.fromEpochMilliseconds(at).toString(),
        targetDeviceIds = emptyList(),
    )

    // Changing this text would give entries that are already on the account a second ID.
    private fun derivedId(entry: String): String =
        UUID.nameUUIDFromBytes("curfew.unlock.$entry".toByteArray(Charsets.UTF_8)).toString()
}
