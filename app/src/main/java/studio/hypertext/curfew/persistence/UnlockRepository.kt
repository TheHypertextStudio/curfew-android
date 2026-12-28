package studio.hypertext.curfew.persistence

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.enforcement.EnforcementPreferences
import studio.hypertext.curfew.enforcement.WorkBlockExitRecord
import studio.hypertext.curfew.protocols.UnlockRecordV1
import studio.hypertext.curfew.unlock.EarlyUnlocks
import kotlin.time.Instant

/** One early unlock. [madeHere] is false for a record that came from the account. */
@Entity(tableName = "unlocks", primaryKeys = ["unlockId"])
data class UnlockEntity(
    val unlockId: String,
    val startsAt: Long,
    val recordJson: String,
    val madeHere: Boolean,
)

/** Early unlocks are written once, so a second copy of the same ID is always ignored. */
@Dao
interface UnlockDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNew(unlocks: List<UnlockEntity>)

    @Query("SELECT * FROM unlocks ORDER BY startsAt DESC")
    suspend fun all(): List<UnlockEntity>
}

/** An early unlock with whether this phone is the one that writes it to the account. */
internal data class StoredUnlock(
    val record: UnlockRecordV1,
    val madeHere: Boolean,
)

/**
 * Every early unlock this phone knows about: its own and the ones synced from other devices.
 *
 * Work blocks and alarms keep their own logs, which are written in the same step that ends the
 * block or the alarm. Each read first copies whatever those logs hold that is not here yet. That
 * brings over history from older versions, and an unlock made just before the app was killed.
 */
internal class UnlockRepository(
    private val dao: UnlockDao,
    private val workBlockExits: suspend () -> List<WorkBlockExitRecord>,
    private val alarmRecoveries: suspend () -> List<AlarmRecoveryAuditEntity>,
) {
    constructor(database: CurfewDatabase, enforcement: EnforcementPreferences) : this(
        dao = database.unlockDao(),
        workBlockExits = { enforcement.exitHistoryFlow.first() },
        alarmRecoveries = database.alarmRecoveryAuditDao()::all,
    )

    constructor(context: Context) : this(CurfewDatabase.open(context), EnforcementPreferences(context))

    /** Every known early unlock, newest first. */
    suspend fun all(): List<StoredUnlock> {
        val local =
            workBlockExits().map(EarlyUnlocks::fromWorkBlockExit) +
                alarmRecoveries().map(EarlyUnlocks::fromAlarmRecovery)
        if (local.isNotEmpty()) dao.insertNew(local.map { it.toEntity(madeHere = true) })
        return dao.all().map { StoredUnlock(Json.decodeFromString(it.recordJson), it.madeHere) }
    }

    /** Keeps verified records that other devices wrote. */
    suspend fun keepFromAccount(records: List<UnlockRecordV1>) {
        if (records.isNotEmpty()) dao.insertNew(records.map { it.toEntity(madeHere = false) })
    }
}

/** The stored form of this record. */
internal fun UnlockRecordV1.toEntity(madeHere: Boolean): UnlockEntity =
    UnlockEntity(
        unlockId = id,
        startsAt = Instant.parse(startsAt).toEpochMilliseconds(),
        recordJson = Json.encodeToString(UnlockRecordV1.serializer(), this),
        madeHere = madeHere,
    )
