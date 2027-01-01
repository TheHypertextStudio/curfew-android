package studio.hypertext.curfew.persistence

import android.content.Context
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointExpiry
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The checkpoint storage API for the UI, receiver, and planner. It maps between domain types and Room entities and stamps sync metadata using [clock]. Methods are `suspend` and must run off the main thread. The [Context] constructor opens the process-wide database.
 */
class CheckpointRepository(
    private val dao: CheckpointDao,
    private val clock: () -> Instant = Clock.System::now,
) {
    constructor(context: Context) : this(CurfewDatabase.open(context).checkpointDao())

    suspend fun definitions(): List<CheckpointDefinition> =
        dao.definitions().map { CheckpointMapper.toDefinition(it, dao.questions(it.checkpointId)) }

    suspend fun definition(id: String): CheckpointDefinition? =
        dao.definition(id)?.let { CheckpointMapper.toDefinition(it, dao.questions(id)) }

    suspend fun save(definition: CheckpointDefinition) {
        val existing = dao.rawDefinition(definition.id)
        val now = changeTimeAfter(existing)
        val createdAt = existing?.createdAt ?: now
        val syncVersion = (existing?.syncVersion ?: 0L) + 1L
        val (entity, questions) =
            CheckpointMapper.toEntities(
                definition = definition,
                createdAt = createdAt,
                updatedAt = now,
                syncVersion = syncVersion,
            )
        dao.replaceDefinition(entity, questions)
    }

    suspend fun delete(id: String) = dao.softDeleteDefinition(id, changeTimeAfter(dao.rawDefinition(id)))

    // Sync keeps the newest change, so an edit here must be newer than the copy it replaces even
    // when that copy came from a device whose clock runs ahead.
    private fun changeTimeAfter(existing: CheckpointDefinitionEntity?): Long =
        maxOf(clock().toEpochMilliseconds(), (existing?.updatedAt ?: 0L) + 1L)

    /**
     * Starts a prompt. Closes any stale open prompts and any earlier open prompt for the
     * same checkpoint as missed first.
     */
    suspend fun open(
        checkpointId: String,
        checkpointName: String,
        firedAt: Instant,
    ): String {
        expireStale()
        dao.closeOpenForCheckpoint(checkpointId, clock().toEpochMilliseconds())
        val id = Uuid.random().toString()
        dao.upsertResponse(
            CheckpointMapper.toResponseEntity(
                response =
                    CheckpointResponse(
                        id = id,
                        checkpointId = checkpointId,
                        firedAt = firedAt,
                        status = ResponseStatus.OPEN,
                        answers = emptyMap(),
                        checkpointName = checkpointName,
                    ),
                updatedAt = clock().toEpochMilliseconds(),
                syncVersion = 1L,
            ),
        )
        return id
    }

    suspend fun recordMissed(
        checkpointId: String,
        checkpointName: String,
        firedAt: Instant,
    ) {
        expireStale()
        val now = clock().toEpochMilliseconds()
        dao.upsertResponse(
            CheckpointMapper.toResponseEntity(
                response =
                    CheckpointResponse(
                        id = Uuid.random().toString(),
                        checkpointId = checkpointId,
                        firedAt = firedAt,
                        status = ResponseStatus.MISSED,
                        answers = emptyMap(),
                        resolvedAt = firedAt,
                        checkpointName = checkpointName,
                    ),
                updatedAt = now,
                syncVersion = 1L,
            ),
        )
    }

    suspend fun response(responseId: String): CheckpointResponse? =
        dao.response(responseId)?.let { entity ->
            CheckpointMapper.toRecord(entity, dao.answersFor(listOf(responseId))).response
        }

    suspend fun resolve(
        responseId: String,
        status: ResponseStatus,
        questions: List<CheckpointQuestion>,
        answers: Map<String, Answer>,
    ): Boolean {
        require(status != ResponseStatus.OPEN) { "a resolved response cannot be open" }
        val existing = dao.response(responseId) ?: return false
        if (existing.status != ResponseStatus.OPEN.name) return false
        val now = clock()
        val nowMillis = now.toEpochMilliseconds()
        // Reject late taps once the prompt has crossed the 30-minute timeout.
        if (CheckpointExpiry.isExpired((now - Instant.fromEpochMilliseconds(existing.firedAt)))) {
            dao.upsertResponse(
                existing.copy(
                    status = ResponseStatus.MISSED.name,
                    resolvedAt = nowMillis,
                    updatedAt = nowMillis,
                    syncVersion = existing.syncVersion + 1L,
                ),
            )
            return false
        }
        val resolved =
            existing.copy(
                status = status.name,
                resolvedAt = nowMillis,
                updatedAt = nowMillis,
                syncVersion = existing.syncVersion + 1L,
            )
        dao.resolveResponse(resolved, CheckpointMapper.toAnswerEntities(responseId, questions, answers))
        return true
    }

    suspend fun expireStale() {
        val now = clock()
        dao.closeStale(now.minus(CheckpointExpiry.TIMEOUT).toEpochMilliseconds(), now.toEpochMilliseconds())
    }

    suspend fun history(since: Instant): List<HistoryRecord> {
        expireStale()
        return loadRecords(dao.responsesSince(since.toEpochMilliseconds()))
    }

    suspend fun historyBetween(
        start: Instant,
        endExclusive: Instant,
    ): List<HistoryRecord> {
        expireStale()
        return loadRecords(dao.responsesBetween(start.toEpochMilliseconds(), endExclusive.toEpochMilliseconds()))
    }

    suspend fun earliestResponseInstant(): Instant? = dao.earliestFiredAt()?.let(Instant::fromEpochMilliseconds)

    suspend fun allHistory(): List<HistoryRecord> {
        expireStale()
        return loadRecords(dao.allResponses())
    }

    /** Every definition, tombstones included, with the time of its last change. */
    suspend fun syncableDefinitions(): List<SyncableCheckpoint> =
        dao.definitionsWithTombstones().map { entity ->
            SyncableCheckpoint(
                definition = CheckpointMapper.toDefinition(entity, dao.questions(entity.checkpointId)),
                deleted = entity.deletedAt != null,
                updatedAt = Instant.fromEpochMilliseconds(entity.updatedAt),
            )
        }

    /** Every finished answer, skip, and miss, with the time of its last change. */
    suspend fun syncableEntries(): List<SyncableEntry> {
        expireStale()
        val rows = dao.allResponses().filter { it.status != ResponseStatus.OPEN.name }
        val updatedAt = rows.associate { it.responseId to Instant.fromEpochMilliseconds(it.updatedAt) }
        return loadRecords(rows).map { SyncableEntry(it, updatedAt.getValue(it.response.id)) }
    }

    /**
     * Stores a definition from another device. It keeps that device's [SyncableCheckpoint.updatedAt], so the
     * next sync sees both copies as equal and does not send it back. Returns false when this device has
     * changed the checkpoint since the sync read it.
     */
    suspend fun applyRemote(checkpoint: SyncableCheckpoint): Boolean {
        val existing = dao.rawDefinition(checkpoint.definition.id)
        val updatedAt = checkpoint.updatedAt.toEpochMilliseconds()
        if (existing != null && existing.updatedAt >= updatedAt) return false
        val (entity, questions) =
            CheckpointMapper.toEntities(
                definition = checkpoint.definition,
                createdAt = existing?.createdAt ?: updatedAt,
                updatedAt = updatedAt,
                syncVersion = (existing?.syncVersion ?: 0L) + 1L,
            )
        dao.replaceDefinition(
            entity.copy(
                enabled = entity.enabled && !checkpoint.deleted,
                deletedAt = updatedAt.takeIf { checkpoint.deleted },
            ),
            questions,
        )
        return true
    }

    /** Stores a finished entry from another device, keeping its change time for the same reason. */
    suspend fun applyRemote(entry: SyncableEntry) =
        dao.resolveResponse(
            CheckpointMapper.toResponseEntity(
                response = entry.record.response,
                updatedAt = entry.updatedAt.toEpochMilliseconds(),
            ),
            CheckpointMapper.toAnswerEntities(entry.record),
        )

    private suspend fun loadRecords(rows: List<CheckpointResponseEntity>): List<HistoryRecord> {
        if (rows.isEmpty()) return emptyList()
        val answers =
            rows
                .chunked(SQLITE_VARIABLE_LIMIT)
                .flatMap { chunk ->
                    dao.answersFor(chunk.map { it.responseId })
                }.groupBy { it.responseId }
        return rows.map { CheckpointMapper.toRecord(it, answers[it.responseId].orEmpty()) }
    }

    suspend fun clearHistory() = dao.clearHistory()

    private companion object {
        // SQLite caps bound parameters at 999 on older builds, and a long history exceeds it.
        const val SQLITE_VARIABLE_LIMIT = 500
    }
}

/** A checkpoint definition as sync sees it. [deleted] marks a tombstone that removes it on other devices. */
data class SyncableCheckpoint(
    val definition: CheckpointDefinition,
    val deleted: Boolean,
    val updatedAt: Instant,
)

/** A finished checkpoint entry as sync sees it. */
data class SyncableEntry(
    val record: HistoryRecord,
    val updatedAt: Instant,
)
