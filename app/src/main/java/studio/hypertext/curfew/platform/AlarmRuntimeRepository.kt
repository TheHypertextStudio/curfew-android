package studio.hypertext.curfew.platform

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import studio.hypertext.curfew.alarm.AlarmCampaignEngine
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.AlarmRecoveryPlanner
import studio.hypertext.curfew.alarm.AlarmRecurrencePolicy
import studio.hypertext.curfew.alarm.AlarmRuntimeClock
import studio.hypertext.curfew.alarm.AlarmRuntimeSnapshot
import studio.hypertext.curfew.persistence.AlarmCampaignDao
import studio.hypertext.curfew.persistence.AlarmCampaignEntity
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.toEntity
import studio.hypertext.curfew.protocols.UnlockRecordV1
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * Persists alarm campaign states and their clock checkpoints in Room. It exposes a live
 * snapshot flow for presentation and prevents older writes from undoing a terminal result.
 */
@Singleton
class AlarmRuntimeRepository
    @Inject
    constructor(
        private val database: CurfewDatabase,
        private val dao: AlarmCampaignDao,
        private val bootIdProvider: BootIdProvider,
    ) {
        constructor(context: Context) : this(
            database = CurfewDatabase.open(context),
            dao = CurfewDatabase.open(context).alarmCampaignDao(),
            bootIdProvider = {
                "boot-${Settings.Global.getInt(
                    context.applicationContext.contentResolver,
                    Settings.Global.BOOT_COUNT,
                    0,
                )}"
            },
        )

        suspend fun create(
            campaignId: String,
            startsAt: Instant,
            policy: AlarmRecurrencePolicy,
            selectedDeviceIds: Set<String>,
            callbackId: String? = null,
        ): AlarmCampaignState.Scheduled {
            val state =
                AlarmCampaignState.Scheduled(
                    campaignId = campaignId,
                    startsAt = startsAt,
                    policy = policy,
                    selectedDeviceIds = selectedDeviceIds,
                )
            save(state, callbackId = callbackId)
            return state
        }

        suspend fun load(campaignId: String): AlarmCampaignState? =
            withContext(Dispatchers.IO) {
                dao.find(campaignId)?.let(::decode)
            }

        fun observeSnapshot(campaignId: String): Flow<AlarmRuntimeSnapshot?> =
            dao.observe(campaignId).map { it?.let(::snapshotOf) }.distinctUntilChanged()

        fun observe(campaignId: String): Flow<AlarmCampaignState?> =
            dao.observe(campaignId).map { it?.let(::decode) }.distinctUntilChanged()

        /**
         * Ends an alarm because of a remote override and keeps [unlock] in history, both or neither.
         * Nothing is kept when the alarm had already ended another way.
         */
        internal suspend fun saveOverride(
            overridden: AlarmCampaignState.Overridden,
            writerCounter: Long,
            unlock: UnlockRecordV1?,
        ): AlarmCampaignState =
            withContext(Dispatchers.IO) {
                database.withTransaction {
                    save(overridden, writerCounter).also { committed ->
                        if (committed == overridden && unlock != null) {
                            database.unlockDao().insertNew(listOf(unlock.toEntity(madeHere = true)))
                        }
                    }
                }
            }

        suspend fun save(
            state: AlarmCampaignState,
            writerCounter: Long? = null,
            callbackId: String? = null,
            clearCallbackId: Boolean = false,
        ): AlarmCampaignState =
            withContext(Dispatchers.IO) {
                database.withTransaction {
                    val existing = dao.find(state.campaignId)
                    val stored = existing?.let(::decode)
                    // Late network and lifecycle writes must not undo release or replay an earlier interval.
                    if (stored is AlarmCampaignState.Satisfied || stored is AlarmCampaignState.Overridden ||
                        (stored != null && state.progress() < stored.progress())
                    ) {
                        if (writerCounter != null && writerCounter > requireNotNull(existing).writerCounter) {
                            dao.upsert(existing.copy(writerCounter = writerCounter))
                        }
                        return@withTransaction stored
                    }
                    val checkpoint =
                        AlarmRuntimeClock.checkpoint(
                            existing?.let {
                                AlarmRuntimeSnapshot(
                                    requireNotNull(stored),
                                    Instant.fromEpochMilliseconds(it.persistedAtWall),
                                    it.persistedAtElapsed,
                                    it.bootId,
                                )
                            },
                            state,
                            Clock.System.now(),
                            SystemClock.elapsedRealtime(),
                            bootId(),
                        )
                    dao.upsert(
                        AlarmCampaignEntity(
                            campaignId = state.campaignId,
                            protocolJson = encode(state).toString(),
                            state = state.storageName(),
                            // This legacy column has no release-deadline authority in persistent campaigns.
                            finalDeadlineAt = Long.MAX_VALUE,
                            // An active interval keeps its elapsed-time anchor across wall-clock changes.
                            persistedAtWall = checkpoint.persistedAtWall.toEpochMilliseconds(),
                            persistedAtElapsed = checkpoint.persistedAtElapsedMillis,
                            bootId = checkpoint.bootId,
                            writerCounter = maxOf(writerCounter ?: 0, existing?.writerCounter ?: 0),
                            callbackId = if (clearCallbackId) null else (callbackId ?: existing?.callbackId),
                        ),
                    )
                    state
                }
            }

        suspend fun pending(): List<AlarmCampaignState> =
            withContext(Dispatchers.IO) {
                dao.pending().map(::decode)
            }

        suspend fun pendingSnapshots(): List<AlarmRuntimeSnapshot> =
            withContext(Dispatchers.IO) {
                dao.pending().map(::snapshotOf)
            }

        suspend fun snapshot(campaignId: String): AlarmRuntimeSnapshot? =
            withContext(Dispatchers.IO) {
                dao.find(campaignId)?.let(::snapshotOf)
            }

        private fun snapshotOf(entity: AlarmCampaignEntity) =
            AlarmRuntimeSnapshot(
                decode(entity),
                Instant.fromEpochMilliseconds(entity.persistedAtWall),
                entity.persistedAtElapsed,
                entity.bootId,
            )

        suspend fun recover(campaignId: String): AlarmCampaignState? =
            updateExisting(campaignId) {
                AlarmRecoveryPlanner(AlarmCampaignEngine()).recover(
                    it,
                    Clock.System.now(),
                    SystemClock.elapsedRealtime(),
                    bootId(),
                )
            }

        internal suspend fun updateExisting(
            campaignId: String,
            update: suspend (AlarmRuntimeSnapshot) -> AlarmCampaignState,
        ): AlarmCampaignState? =
            withContext(Dispatchers.IO) {
                // Recovery must not write a snapshot after an edit or deletion committed.
                database.withTransaction {
                    val current = dao.find(campaignId) ?: return@withTransaction null
                    save(update(snapshotOf(current)))
                }
            }

        suspend fun nextTransitionAt(campaignId: String): Instant? =
            snapshot(campaignId)?.let {
                AlarmRuntimeClock.nextTransitionAt(it, Clock.System.now(), SystemClock.elapsedRealtime(), bootId())
            }

        fun currentBootId(): String = bootId()

        suspend fun callbackId(campaignId: String): String? =
            withContext(Dispatchers.IO) {
                dao.find(campaignId)?.callbackId
            }

        suspend fun statusVersion(campaignId: String): Long =
            withContext(Dispatchers.IO) {
                dao.find(campaignId)?.writerCounter ?: 0L
            }

        private fun encode(state: AlarmCampaignState): JSONObject =
            JSONObject().apply {
                put("campaignId", state.campaignId)
                put("kind", state.storageName())
                put("ringMillis", state.policy.ringDuration.inWholeMilliseconds)
                put("quietMillis", state.policy.quietDuration.inWholeMilliseconds)
                put("devices", JSONArray(state.selectedDeviceIds.toList()))
                when (state) {
                    is AlarmCampaignState.Scheduled -> {
                        put("startsAt", state.startsAt.toString())
                    }

                    is AlarmCampaignState.Ringing -> {
                        put("attempt", state.attempt)
                        put("ringStartedAt", state.ringStartedAt.toString())
                        put("ringEndsAt", state.ringEndsAt.toString())
                    }

                    is AlarmCampaignState.Quiet -> {
                        put("completedAttempt", state.completedAttempt)
                        put("nextAttemptAt", state.nextAttemptAt.toString())
                    }

                    is AlarmCampaignState.Satisfied -> {
                        put("satisfiedAt", state.satisfiedAt.toString())
                        put("conditionLabel", state.conditionLabel)
                    }

                    is AlarmCampaignState.Overridden -> {
                        put("overriddenAt", state.overriddenAt.toString())
                        put("overrideId", state.overrideId)
                        put("validUntil", state.validUntil.toString())
                    }
                }
            }

        private fun decode(entity: AlarmCampaignEntity): AlarmCampaignState {
            val json = JSONObject(entity.protocolJson)
            val policy =
                AlarmRecurrencePolicy(
                    ringDuration = (json.getLong("ringMillis")).milliseconds,
                    quietDuration = (json.getLong("quietMillis")).milliseconds,
                )
            val devices =
                json.getJSONArray("devices").let { array ->
                    buildSet { repeat(array.length()) { add(array.getString(it)) } }
                }
            val id = json.getString("campaignId")
            return when (val kind = json.getString("kind")) {
                "scheduled", "ringing", "quiet" -> decodePending(kind, json, id, policy, devices)
                "satisfied", "overridden" -> decodeTerminal(kind, json, id, policy, devices)
                else -> error("unsupported persisted alarm state")
            }
        }

        private fun decodePending(
            kind: String,
            json: JSONObject,
            id: String,
            policy: AlarmRecurrencePolicy,
            devices: Set<String>,
        ): AlarmCampaignState =
            when (kind) {
                "scheduled" -> {
                    AlarmCampaignState.Scheduled(
                        id,
                        Instant.parse(json.getString("startsAt")),
                        policy,
                        devices,
                    )
                }

                "ringing" -> {
                    AlarmCampaignState.Ringing(
                        id,
                        json.getInt("attempt"),
                        Instant.parse(json.getString("ringStartedAt")),
                        Instant.parse(json.getString("ringEndsAt")),
                        policy,
                        devices,
                    )
                }

                "quiet" -> {
                    AlarmCampaignState.Quiet(
                        id,
                        json.getInt("completedAttempt"),
                        Instant.parse(json.getString("nextAttemptAt")),
                        policy,
                        devices,
                    )
                }

                else -> {
                    error("unsupported persisted alarm state")
                }
            }

        private fun decodeTerminal(
            kind: String,
            json: JSONObject,
            id: String,
            policy: AlarmRecurrencePolicy,
            devices: Set<String>,
        ): AlarmCampaignState =
            when (kind) {
                "satisfied" -> {
                    AlarmCampaignState.Satisfied(
                        id,
                        Instant.parse(json.getString("satisfiedAt")),
                        json.getString("conditionLabel"),
                        devicesToRelease = devices,
                        policy = policy,
                        selectedDeviceIds = devices,
                    )
                }

                "overridden" -> {
                    AlarmCampaignState.Overridden(
                        id,
                        Instant.parse(json.getString("overriddenAt")),
                        json.getString("overrideId"),
                        Instant.parse(json.getString("validUntil")),
                        policy = policy,
                        selectedDeviceIds = devices,
                    )
                }

                else -> {
                    error("unsupported persisted alarm state")
                }
            }

        private fun AlarmCampaignState.storageName(): String =
            when (this) {
                is AlarmCampaignState.Scheduled -> "scheduled"
                is AlarmCampaignState.Ringing -> "ringing"
                is AlarmCampaignState.Quiet -> "quiet"
                is AlarmCampaignState.Satisfied -> "satisfied"
                is AlarmCampaignState.Overridden -> "overridden"
            }

        private fun AlarmCampaignState.progress(): Long =
            when (this) {
                is AlarmCampaignState.Scheduled -> 0L
                is AlarmCampaignState.Ringing -> attempt.toLong() * 2 - 1
                is AlarmCampaignState.Quiet -> completedAttempt.toLong() * 2
                is AlarmCampaignState.Satisfied, is AlarmCampaignState.Overridden -> Long.MAX_VALUE
            }

        private fun bootId(): String = bootIdProvider.currentBootId()
    }
