package studio.hypertext.curfew.persistence

import android.content.Context
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointExpiry
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * The checkpoint storage API for the UI, receiver, and planner. It maps between domain types and Room entities and stamps sync metadata using [clock]. Methods are `suspend` and must run off the main thread. The [Context] constructor opens the process-wide database.
 */
class CheckpointRepository(
    private val dao: CheckpointDao,
    private val clock: () -> Instant = Instant::now,
) {
    constructor(context: Context) : this(CurfewDatabase.open(context).checkpointDao())

    suspend fun definitions(): List<CheckpointDefinition> =
        dao.definitions().map { CheckpointMapper.toDefinition(it, dao.questions(it.checkpointId)) }

    suspend fun definition(id: String): CheckpointDefinition? =
        dao.definition(id)?.let { CheckpointMapper.toDefinition(it, dao.questions(id)) }

    suspend fun save(definition: CheckpointDefinition) {
        val existing = dao.rawDefinition(definition.id)
        val now = clock().toEpochMilli()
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

    suspend fun delete(id: String) = dao.softDeleteDefinition(id, clock().toEpochMilli())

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
        dao.closeOpenForCheckpoint(checkpointId, clock().toEpochMilli())
        val id = UUID.randomUUID().toString()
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
                updatedAt = clock().toEpochMilli(),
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
        val now = clock().toEpochMilli()
        dao.upsertResponse(
            CheckpointMapper.toResponseEntity(
                response =
                    CheckpointResponse(
                        id = UUID.randomUUID().toString(),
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
        val nowMillis = now.toEpochMilli()
        // Reject late taps once the prompt has crossed the 30-minute timeout.
        if (CheckpointExpiry.isExpired(Duration.between(Instant.ofEpochMilli(existing.firedAt), now))) {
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
        dao.closeStale(now.minus(CheckpointExpiry.TIMEOUT).toEpochMilli(), now.toEpochMilli())
    }

    suspend fun history(since: Instant): List<HistoryRecord> {
        expireStale()
        return loadRecords(dao.responsesSince(since.toEpochMilli()))
    }

    suspend fun historyBetween(
        start: Instant,
        endExclusive: Instant,
    ): List<HistoryRecord> {
        expireStale()
        return loadRecords(dao.responsesBetween(start.toEpochMilli(), endExclusive.toEpochMilli()))
    }

    suspend fun earliestResponseInstant(): Instant? = dao.earliestFiredAt()?.let(Instant::ofEpochMilli)

    suspend fun allHistory(): List<HistoryRecord> {
        expireStale()
        return loadRecords(dao.allResponses())
    }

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
