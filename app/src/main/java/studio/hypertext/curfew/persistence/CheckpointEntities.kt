package studio.hypertext.curfew.persistence

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/**
 * Room row for a checkpoint definition, table `checkpoint_definitions`. Column names and the `scheduleKind` and `cue` strings (enum names) are persisted, so changing them needs a migration. Times are minutes of day, [weekdayMask] has one bit per day, and [deletedAt] marks a soft-delete tombstone kept for sync. [syncVersion] increments on every save.
 */
@Entity(tableName = "checkpoint_definitions", primaryKeys = ["checkpointId"])
data class CheckpointDefinitionEntity(
    val checkpointId: String,
    val name: String,
    val scheduleKind: String,
    val startMinute: Int,
    val endMinute: Int,
    val intervalMinutes: Int,
    val weekdayMask: Int,
    val cue: String,
    val enabled: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncVersion: Long = 1L,
)

/**
 * Room row for one question of a definition, table `checkpoint_questions`. [position] orders questions and [options] holds the choice labels as encoded by `CheckpointMapper`. Rows are deleted and rewritten whenever the definition is saved.
 */
@Entity(tableName = "checkpoint_questions", primaryKeys = ["checkpointId", "questionId"])
data class CheckpointQuestionEntity(
    val checkpointId: String,
    val questionId: String,
    val position: Int,
    val prompt: String,
    val kind: String,
    val scaleMax: Int,
    val lowLabel: String,
    val highLabel: String,
    val options: String,
)

/**
 * Room row for one fired prompt, table `checkpoint_responses`. [status] stores a `ResponseStatus` name, [resolvedAt] is null while open, and [checkpointName] is a snapshot. Rows outlive their definition.
 */
@Entity(
    tableName = "checkpoint_responses",
    primaryKeys = ["responseId"],
    // History reads by time, and closing late prompts reads the few still open.
    indices = [Index(value = ["firedAt"]), Index(value = ["status", "firedAt"])],
)
data class CheckpointResponseEntity(
    val responseId: String,
    val checkpointId: String,
    val checkpointName: String,
    val firedAt: Long,
    val resolvedAt: Long?,
    val status: String,
    val updatedAt: Long,
    val syncVersion: Long = 1L,
)

/**
 * Room row for one answer, table `checkpoint_answers`. Exactly one of [intValue] and [textValue] is set according to [kind]. Prompt text, option labels, and scale are copied in so history stays accurate after the definition changes.
 */
@Entity(tableName = "checkpoint_answers", primaryKeys = ["responseId", "questionId"])
data class CheckpointAnswerEntity(
    val responseId: String,
    val questionId: String,
    val position: Int,
    val prompt: String,
    val kind: String,
    val intValue: Int?,
    val textValue: String?,
    val optionLabels: String,
    val scaleMax: Int = 0,
)

/**
 * Room access to the checkpoint tables. The multi-statement `@Transaction` methods must stay transactional so a definition never exists without its questions and a response never without its answers. The status strings in the UPDATE queries must match [studio.hypertext.curfew.checkpoint.ResponseStatus] names.
 */
@Dao
interface CheckpointDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDefinition(definition: CheckpointDefinitionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuestions(questions: List<CheckpointQuestionEntity>)

    @Query("DELETE FROM checkpoint_questions WHERE checkpointId = :checkpointId")
    suspend fun deleteQuestions(checkpointId: String)

    @Query("DELETE FROM checkpoint_definitions WHERE checkpointId = :checkpointId")
    suspend fun deleteDefinition(checkpointId: String)

    @Query(
        "UPDATE checkpoint_definitions SET deletedAt = :now, enabled = 0, updatedAt = :now, " +
            "syncVersion = syncVersion + 1 WHERE checkpointId = :checkpointId",
    )
    suspend fun softDeleteDefinition(
        checkpointId: String,
        now: Long,
    )

    @Query("SELECT * FROM checkpoint_definitions WHERE deletedAt IS NULL ORDER BY createdAt")
    suspend fun definitions(): List<CheckpointDefinitionEntity>

    @Query("SELECT * FROM checkpoint_definitions ORDER BY createdAt")
    suspend fun definitionsWithTombstones(): List<CheckpointDefinitionEntity>

    @Query("SELECT * FROM checkpoint_definitions WHERE checkpointId = :checkpointId AND deletedAt IS NULL LIMIT 1")
    suspend fun definition(checkpointId: String): CheckpointDefinitionEntity?

    @Query("SELECT * FROM checkpoint_definitions WHERE checkpointId = :checkpointId LIMIT 1")
    suspend fun rawDefinition(checkpointId: String): CheckpointDefinitionEntity?

    @Query("SELECT * FROM checkpoint_questions WHERE checkpointId = :checkpointId ORDER BY position")
    suspend fun questions(checkpointId: String): List<CheckpointQuestionEntity>

    @Transaction
    suspend fun replaceDefinition(
        definition: CheckpointDefinitionEntity,
        questions: List<CheckpointQuestionEntity>,
    ) {
        upsertDefinition(definition)
        deleteQuestions(definition.checkpointId)
        upsertQuestions(questions)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertResponse(response: CheckpointResponseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnswers(answers: List<CheckpointAnswerEntity>)

    @Transaction
    suspend fun resolveResponse(
        response: CheckpointResponseEntity,
        answers: List<CheckpointAnswerEntity>,
    ) {
        upsertResponse(response)
        if (answers.isNotEmpty()) upsertAnswers(answers)
    }

    @Query("SELECT * FROM checkpoint_responses WHERE responseId = :responseId LIMIT 1")
    suspend fun response(responseId: String): CheckpointResponseEntity?

    @Query("SELECT * FROM checkpoint_responses WHERE firedAt >= :since ORDER BY firedAt DESC")
    suspend fun responsesSince(since: Long): List<CheckpointResponseEntity>

    @Query(
        "SELECT * FROM checkpoint_responses WHERE firedAt >= :startMillis AND firedAt < :endMillis " +
            "ORDER BY firedAt DESC",
    )
    suspend fun responsesBetween(
        startMillis: Long,
        endMillis: Long,
    ): List<CheckpointResponseEntity>

    @Query("SELECT MIN(firedAt) FROM checkpoint_responses")
    suspend fun earliestFiredAt(): Long?

    @Query("SELECT * FROM checkpoint_responses ORDER BY firedAt DESC")
    suspend fun allResponses(): List<CheckpointResponseEntity>

    @Query("SELECT * FROM checkpoint_answers WHERE responseId IN (:responseIds) ORDER BY responseId, position")
    suspend fun answersFor(responseIds: List<String>): List<CheckpointAnswerEntity>

    @Query(
        "UPDATE checkpoint_responses SET status = 'MISSED', resolvedAt = :now, updatedAt = :now, " +
            "syncVersion = syncVersion + 1 WHERE checkpointId = :checkpointId AND status = 'OPEN'",
    )
    suspend fun closeOpenForCheckpoint(
        checkpointId: String,
        now: Long,
    )

    @Query(
        "UPDATE checkpoint_responses SET status = 'MISSED', resolvedAt = :now, updatedAt = :now, " +
            "syncVersion = syncVersion + 1 WHERE status = 'OPEN' AND firedAt <= :firedBefore",
    )
    suspend fun closeStale(
        firedBefore: Long,
        now: Long,
    ): Int

    @Query("DELETE FROM checkpoint_answers")
    suspend fun deleteAllAnswers()

    @Query("DELETE FROM checkpoint_responses")
    suspend fun deleteAllResponses()

    @Transaction
    suspend fun clearHistory() {
        deleteAllAnswers()
        deleteAllResponses()
    }
}
