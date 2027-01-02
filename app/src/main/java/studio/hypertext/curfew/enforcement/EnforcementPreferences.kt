package studio.hypertext.curfew.enforcement

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.alarm.DeviceClock
import studio.hypertext.curfew.platform.currentBootId
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The single DataStore delegate for protection preferences in this process. All readers and
 * writers share it to avoid multiple stores for the same file.
 */
val Context.enforcementDataStore by preferencesDataStore(name = "curfew_enforcement")

/**
 * Stores the protection session, the list of apps selected for future bedtime sessions, the
 * work-block settings, the work-block occurrences the owner ended, a pending request to leave a
 * work block early and the log of early exits. Session state and the
 * next session's configuration are separate keys. The key names are persisted on the phone,
 * so renaming one silently drops what an older build saved.
 */
class EnforcementPreferences(
    private val dataStore: DataStore<Preferences>,
    private val bootId: () -> String = { "" },
) {
    constructor(context: Context) : this(
        context.applicationContext.enforcementDataStore,
        context.applicationContext::currentBootId,
    )

    val sessionFlow: Flow<EnforcementSession?> = dataStore.data.map(::decodeSession)
    val chosenAppsFlow: Flow<Set<String>> = dataStore.data.map { it[CONFIG_CHOSEN_APPS] ?: emptySet() }
    val consentRevisionFlow: Flow<Int> = dataStore.data.map { it[CONFIG_CONSENT_REVISION] ?: 0 }

    val workBlockSettingsFlow: Flow<WorkBlockSettings> =
        dataStore.data.map { prefs -> prefs[WORK_BLOCK_SETTINGS]?.let(::decodeSettings) ?: WorkBlockSettings() }

    suspend fun readSession(): EnforcementSession? = sessionFlow.first()

    /** Reads the owner's schedule, profiles, calendar choice and always-allowed apps. */
    suspend fun readWorkBlockSettings(): WorkBlockSettings = workBlockSettingsFlow.first()

    /** Replaces the work-block settings in one write. */
    suspend fun saveWorkBlockSettings(settings: WorkBlockSettings) {
        dataStore.edit { it[WORK_BLOCK_SETTINGS] = json.encodeToString(WorkBlockSettings.serializer(), settings) }
    }

    /** Applies [transform] to the stored work-block settings atomically. */
    suspend fun updateWorkBlockSettings(transform: (WorkBlockSettings) -> WorkBlockSettings) {
        dataStore.edit { prefs ->
            val current = prefs[WORK_BLOCK_SETTINGS]?.let(::decodeSettings) ?: WorkBlockSettings()
            prefs[WORK_BLOCK_SETTINGS] = json.encodeToString(WorkBlockSettings.serializer(), transform(current))
        }
    }

    /** Occurrence keys the owner ended; the reconciler will not restart them. */
    suspend fun readSuppressedClaimKeys(): Set<String> = dataStore.data.first()[SUPPRESSED_CLAIM_KEYS].orEmpty()

    /**
     * Persists one reconciler result: the session and the pruned suppressed keys in a single
     * write, so a crash cannot keep one without the other.
     */
    suspend fun saveReconciliation(
        session: EnforcementSession?,
        suppressedKeys: Set<String>,
    ) {
        dataStore.edit { prefs ->
            session?.let { writeSession(prefs, it) }
            prefs[SUPPRESSED_CLAIM_KEYS] = suppressedKeys
        }
    }

    /** Writes [session] over the stored one. */
    suspend fun saveSession(session: EnforcementSession) {
        dataStore.edit { prefs -> writeSession(prefs, session) }
    }

    /**
     * Applies a strengthening-only remote lock ending no earlier than [targetExpiryEpochMs].
     * Extends an active non-expired session without shortening it, or starts a new
     * [EnforcementPurpose.BEDTIME] session with the chosen apps. Returns the effective expiry
     * epoch milliseconds, or `null` when no apps are configured to start a new session.
     */
    suspend fun applyRemoteLock(
        targetExpiryEpochMs: Long,
        nowEpochMs: Long,
        nowElapsedMs: Long,
        label: String = "Remote lock",
    ): Long? {
        require(targetExpiryEpochMs > nowEpochMs) { "remote lock expiry must be in the future" }
        var effectiveExpiryMs: Long? = null
        dataStore.edit { prefs ->
            val current = decodeSession(prefs)?.takeUnless { it.isExpired(nowEpochMs, nowElapsedMs) }?.atClock(nowEpochMs, nowElapsedMs)
            if (current != null) {
                val extendedExpiryMs = maxOf(current.wallClockExpiryEpochMs, targetExpiryEpochMs)
                val totalSpanMs = (extendedExpiryMs - current.startEpochMs).coerceAtLeast(MS_PER_MINUTE)
                val extendedMinutes =
                    maxOf(
                        current.durationMinutes,
                        ((totalSpanMs + MS_PER_MINUTE - 1L) / MS_PER_MINUTE).toInt(),
                    )
                writeSession(
                    prefs,
                    current.copy(
                        durationMinutes = extendedMinutes,
                        wallClockExpiryEpochMs = extendedExpiryMs,
                    ),
                )
                effectiveExpiryMs = extendedExpiryMs
            } else {
                val apps = blockedApps(prefs, clock(nowEpochMs, nowElapsedMs))
                if (apps.isEmpty()) return@edit
                val spanMs = targetExpiryEpochMs - nowEpochMs
                val durationMinutes = ((spanMs + MS_PER_MINUTE - 1L) / MS_PER_MINUTE).coerceAtLeast(1L).toInt()
                val consentRevision = (prefs[CONFIG_CONSENT_REVISION] ?: 0).coerceAtLeast(1)
                writeSession(
                    prefs,
                    EnforcementSession(
                        sessionId = Uuid.random().toString(),
                        purpose = EnforcementPurpose.BEDTIME,
                        startEpochMs = nowEpochMs,
                        elapsedRealtimeStartMs = nowElapsedMs,
                        durationMinutes = durationMinutes,
                        wallClockExpiryEpochMs = targetExpiryEpochMs,
                        chosenAppPackages = apps,
                        consentRevision = consentRevision,
                        state = EnforcementSessionState.ACTIVE,
                        label = label,
                    ),
                )
                effectiveExpiryMs = targetExpiryEpochMs
            }
        }
        return effectiveExpiryMs
    }

    /**
     * Starts [session] for the scheduled night that ends on [morning], with the apps chosen for
     * bedtime and the ones removed too recently. Returns false, and writes nothing, when that night already started once, when no
     * app is chosen, or while another session is still running. Ending a night early therefore
     * keeps it ended.
     */
    suspend fun startScheduledBedtime(
        morning: LocalDate,
        session: EnforcementSession,
    ): Boolean {
        var started = false
        dataStore.edit { prefs ->
            val apps = blockedApps(prefs, clock(session.startEpochMs, session.elapsedRealtimeStartMs))
            val running = decodeSession(prefs)?.isExpired(session.startEpochMs, session.elapsedRealtimeStartMs) == false
            if (prefs[BEDTIME_NIGHT] == morning.toString() || apps.isEmpty() || running) return@edit
            writeSession(prefs, session.copy(chosenAppPackages = apps))
            prefs[BEDTIME_NIGHT] = morning.toString()
            started = true
        }
        return started
    }

    /**
     * When to try the night that ends on [morning] again, because the session running at [now] kept
     * it from starting. Returns null when the night has started or nothing else is running.
     */
    suspend fun bedtimeRetryAt(
        morning: LocalDate,
        now: Instant,
    ): Instant? {
        val prefs = dataStore.data.first()
        if (prefs[BEDTIME_NIGHT] == morning.toString()) return null
        val running = decodeSession(prefs)?.takeIf { it.state == EnforcementSessionState.ACTIVE }
        return running?.let { Instant.fromEpochMilliseconds(it.wallClockExpiryEpochMs) }?.takeIf { it > now }
    }

    /** Writes every session field into [prefs] inside the caller's edit transaction. */
    private fun writeSession(
        prefs: MutablePreferences,
        session: EnforcementSession,
    ) {
        prefs[SESSION_ID] = session.sessionId
        prefs[PURPOSE] = session.purpose.name
        prefs[START_EPOCH_MS] = session.startEpochMs
        prefs[ELAPSED_START_MS] = session.elapsedRealtimeStartMs
        prefs[DURATION_MINUTES] = session.durationMinutes
        prefs[WALL_CLOCK_EXPIRY_MS] = session.wallClockExpiryEpochMs
        prefs[CHOSEN_APPS] = session.chosenAppPackages
        prefs[SESSION_CONSENT_REVISION] = session.consentRevision
        prefs[SESSION_STATE] = session.state.name
        prefs[SESSION_LABEL] = session.label
        prefs[ALLOWED_APPS] = session.allowedAppPackages
        prefs[CLAIMS] = json.encodeToString(claimsSerializer, session.claims)
    }

    /**
     * Ends the active session now. For a work block it also suppresses every occurrence that
     * held the block, so the schedule, calendar or Docket cannot restart it on the next tick.
     * Only a session that cannot enforce uses this directly, because it blocks nothing. Bedtime
     * ends through [endBedtime], which keeps the reason. An enforcing work block ends through
     * [requestExit] and [completeExitIfReady], which add the wait.
     */
    suspend fun emergencyStop() {
        dataStore.edit { endActiveSession(it) }
    }

    /**
     * Ends the running bedtime at [nowEpochMs] and logs [reason] in the same write. Returns false,
     * and writes nothing, when no bedtime is active or the reason is too short.
     */
    suspend fun endBedtime(
        reason: String,
        nowEpochMs: Long,
    ): Boolean {
        if (!BedtimeStopPolicy.isValidReason(reason)) return false
        var ended = false
        dataStore.edit { prefs ->
            val bedtime =
                decodeSession(prefs)?.takeIf {
                    it.state == EnforcementSessionState.ACTIVE && it.purpose == EnforcementPurpose.BEDTIME
                } ?: return@edit
            appendExit(
                prefs,
                WorkBlockExitRecord(
                    sessionId = bedtime.sessionId,
                    label = bedtime.label,
                    reason = WorkBlockExitPolicy.normalizeReason(reason),
                    requestedEpochMs = nowEpochMs,
                    endedEpochMs = nowEpochMs,
                    purpose = EnforcementPurpose.BEDTIME,
                ),
            )
            endActiveSession(prefs)
            ended = true
        }
        return ended
    }

    /** Adds [record] to the log of early ends, inside the caller's edit. */
    private fun appendExit(
        prefs: MutablePreferences,
        record: WorkBlockExitRecord,
    ) {
        val history = prefs[EXIT_HISTORY]?.let(::decodeHistory).orEmpty()
        prefs[EXIT_HISTORY] = json.encodeToString(historySerializer, WorkBlockExitPolicy.appendRecord(history, record))
    }

    /** Marks an active session cancelled and suppresses its claims, inside the caller's edit. */
    private fun endActiveSession(prefs: MutablePreferences) {
        if (prefs[SESSION_STATE] == EnforcementSessionState.ACTIVE.name) {
            prefs[SESSION_STATE] = EnforcementSessionState.CANCELLED_EMERGENCY.name
            val keys = prefs[CLAIMS]?.let(::decodeClaims).orEmpty().map { it.key }
            prefs[SUPPRESSED_CLAIM_KEYS] = prefs[SUPPRESSED_CLAIM_KEYS].orEmpty() + keys
        }
        prefs.remove(EXIT_REQUEST)
    }

    /** The pending request to leave the current work block, or null. */
    val exitRequestFlow: Flow<WorkBlockExitRequest?> = dataStore.data.map { it[EXIT_REQUEST]?.let(::decodeExit) }

    /** Reads the pending exit request once. */
    suspend fun readExitRequest(): WorkBlockExitRequest? = exitRequestFlow.first()

    /** Work blocks and bedtimes the owner ended early, oldest first, bounded by [WorkBlockExitPolicy.HISTORY_LIMIT]. */
    val exitHistoryFlow: Flow<List<WorkBlockExitRecord>> =
        dataStore.data.map { prefs -> prefs[EXIT_HISTORY]?.let(::decodeHistory).orEmpty() }

    /**
     * Starts the wait to leave the active work block with [reason]. Returns false, and writes
     * nothing, when no work block is active or the reason is empty. A second request keeps the
     * first one's start time, so asking again never restarts or shortens the wait.
     */
    suspend fun requestExit(
        reason: String,
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ): Boolean {
        if (!WorkBlockExitPolicy.isValidReason(reason)) return false
        var accepted = false
        dataStore.edit { prefs ->
            val session =
                decodeSession(prefs)?.takeIf {
                    it.state == EnforcementSessionState.ACTIVE && it.purpose == EnforcementPurpose.PROTECTED_WORK
                } ?: return@edit
            val existing = prefs[EXIT_REQUEST]?.let(::decodeExit)?.takeIf { it.sessionId == session.sessionId }
            val request =
                existing?.copy(reason = WorkBlockExitPolicy.normalizeReason(reason))
                    ?: WorkBlockExitRequest(
                        sessionId = session.sessionId,
                        reason = WorkBlockExitPolicy.normalizeReason(reason),
                        requestedEpochMs = nowEpochMs,
                        requestedElapsedMs = nowElapsedMs,
                    )
            prefs[EXIT_REQUEST] = json.encodeToString(WorkBlockExitRequest.serializer(), request)
            accepted = true
        }
        return accepted
    }

    /** Keeps the block: drops the pending exit request. */
    suspend fun cancelExit() {
        dataStore.edit { it.remove(EXIT_REQUEST) }
    }

    /**
     * Ends the work block when its exit request has waited long enough, logs the exit, and
     * returns true. Drops a request whose block already ended or was replaced. Safe to call on
     * every service tick and from the block screen; only one caller can end the block.
     */
    suspend fun completeExitIfReady(
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ): Boolean {
        var ended = false
        dataStore.edit { prefs ->
            val request = prefs[EXIT_REQUEST]?.let(::decodeExit) ?: return@edit
            val session = decodeSession(prefs)
            val live =
                session?.takeIf {
                    it.sessionId == request.sessionId &&
                        it.state == EnforcementSessionState.ACTIVE &&
                        it.purpose == EnforcementPurpose.PROTECTED_WORK
                }
            when {
                live == null -> {
                    prefs.remove(EXIT_REQUEST)
                }

                request.isReady(nowEpochMs, nowElapsedMs) -> {
                    val record =
                        WorkBlockExitRecord(
                            sessionId = live.sessionId,
                            label = live.label,
                            reason = request.reason,
                            requestedEpochMs = request.requestedEpochMs,
                            endedEpochMs = nowEpochMs,
                        )
                    appendExit(prefs, record)
                    endActiveSession(prefs)
                    ended = true
                }
            }
        }
        return ended
    }

    /**
     * Runs once after BOOT_COMPLETED. Bedtime disarms, and an in-progress work block resumes
     * with its elapsed anchor moved into the new boot (see [EnforcementSession.resumedAfterReboot]).
     */
    suspend fun recoverAfterReboot(
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ) {
        dataStore.edit { prefs ->
            val session = decodeSession(prefs) ?: return@edit
            writeSession(prefs, session.resumedAfterReboot(nowEpochMs, nowElapsedMs))
        }
    }

    /** True once the owner opened Accessibility settings from Curfew; see [ProtectionAvailability]. */
    val accessibilityEnableRequestedFlow: Flow<Boolean> =
        dataStore.data.map { it[ACCESSIBILITY_ENABLE_REQUESTED] ?: false }

    /** Records that the owner went to turn the service on. */
    suspend fun markAccessibilityEnableRequested() {
        dataStore.edit { it[ACCESSIBILITY_ENABLE_REQUESTED] = true }
    }

    suspend fun readConsentRevision(): Int = consentRevisionFlow.first()

    suspend fun setConsentRevision(revision: Int) {
        dataStore.edit { it[CONFIG_CONSENT_REVISION] = revision }
    }

    suspend fun readChosenApps(): Set<String> = chosenAppsFlow.first()

    /** Saves the bedtime list. Scheduled bedtimes keep blocking the apps it drops for 24 hours. */
    suspend fun setChosenApps(
        apps: Set<String>,
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ) {
        dataStore.edit { prefs ->
            val before = prefs[CONFIG_CHOSEN_APPS].orEmpty()
            HeldApps.write(prefs, HeldApps.from(prefs).after(before, apps, clock(nowEpochMs, nowElapsedMs)))
            prefs[CONFIG_CHOSEN_APPS] = apps
        }
    }

    /** Apps dropped from the bedtime list that scheduled bedtimes still block. */
    internal val heldAppsFlow: Flow<HeldApps> = dataStore.data.map(HeldApps::from)

    /** Keeps the ends of a running bedtime and of the held apps right after the date or time changed. */
    suspend fun settleClock(
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ) {
        dataStore.edit { prefs ->
            val session = decodeSession(prefs)
            session?.atClock(nowEpochMs, nowElapsedMs)?.takeIf { it != session }?.let { writeSession(prefs, it) }
            val held = HeldApps.from(prefs)
            if (held.ends.isNotEmpty()) HeldApps.write(prefs, held.readOn(clock(nowEpochMs, nowElapsedMs)))
        }
    }

    private fun blockedApps(
        prefs: Preferences,
        clock: DeviceClock,
    ): Set<String> = prefs[CONFIG_CHOSEN_APPS].orEmpty() + HeldApps.from(prefs).at(clock)

    private fun clock(
        epochMs: Long,
        elapsedMs: Long,
    ): DeviceClock = DeviceClock(Instant.fromEpochMilliseconds(epochMs), elapsedMs, bootId())

    private fun decodeSession(prefs: Preferences): EnforcementSession? {
        val id = prefs[SESSION_ID] ?: return null
        val purposeStr = prefs[PURPOSE] ?: return null
        val startEpoch = prefs[START_EPOCH_MS] ?: return null
        val elapsedStart = prefs[ELAPSED_START_MS] ?: return null
        val duration = prefs[DURATION_MINUTES] ?: return null
        val expiry = prefs[WALL_CLOCK_EXPIRY_MS] ?: return null
        val apps = prefs[CHOSEN_APPS] ?: emptySet()
        val consent = prefs[SESSION_CONSENT_REVISION] ?: 0
        val stateStr = prefs[SESSION_STATE] ?: return null

        val purpose = runCatching { EnforcementPurpose.valueOf(purposeStr) }.getOrNull() ?: return null
        val state = runCatching { EnforcementSessionState.valueOf(stateStr) }.getOrNull() ?: return null

        return EnforcementSession(
            sessionId = id,
            purpose = purpose,
            startEpochMs = startEpoch,
            elapsedRealtimeStartMs = elapsedStart,
            durationMinutes = duration,
            wallClockExpiryEpochMs = expiry,
            chosenAppPackages = apps,
            consentRevision = consent,
            state = state,
            label = prefs[SESSION_LABEL].orEmpty(),
            allowedAppPackages = prefs[ALLOWED_APPS].orEmpty(),
            claims = prefs[CLAIMS]?.let(::decodeClaims).orEmpty(),
        )
    }

    private fun decodeClaims(text: String): List<WorkBlockClaim> =
        runCatching { json.decodeFromString(claimsSerializer, text) }.getOrDefault(emptyList())

    private fun decodeExit(text: String): WorkBlockExitRequest? =
        runCatching { json.decodeFromString(WorkBlockExitRequest.serializer(), text) }.getOrNull()

    private fun decodeHistory(text: String): List<WorkBlockExitRecord> =
        runCatching { json.decodeFromString(historySerializer, text) }.getOrDefault(emptyList())

    private fun decodeSettings(text: String): WorkBlockSettings? =
        runCatching { json.decodeFromString(WorkBlockSettings.serializer(), text) }.getOrNull()

    companion object {
        private const val MS_PER_MINUTE = 60_000L
        private val SESSION_ID = stringPreferencesKey("session_id")
        private val PURPOSE = stringPreferencesKey("purpose")
        private val START_EPOCH_MS = longPreferencesKey("start_epoch_ms")
        private val ELAPSED_START_MS = longPreferencesKey("elapsed_start_ms")
        private val DURATION_MINUTES = intPreferencesKey("duration_minutes")
        private val WALL_CLOCK_EXPIRY_MS = longPreferencesKey("wall_clock_expiry_ms")
        private val CHOSEN_APPS = stringSetPreferencesKey("chosen_apps")
        private val SESSION_CONSENT_REVISION = intPreferencesKey("session_consent_revision")
        private val SESSION_STATE = stringPreferencesKey("session_state")

        private val SESSION_LABEL = stringPreferencesKey("session_label")
        private val ALLOWED_APPS = stringSetPreferencesKey("allowed_apps")
        private val CLAIMS = stringPreferencesKey("session_claims")
        private val BEDTIME_NIGHT = stringPreferencesKey("scheduled_bedtime_night")
        private val SUPPRESSED_CLAIM_KEYS = stringSetPreferencesKey("suppressed_claim_keys")
        private val WORK_BLOCK_SETTINGS = stringPreferencesKey("work_block_settings")
        private val ACCESSIBILITY_ENABLE_REQUESTED = booleanPreferencesKey("accessibility_enable_requested")
        private val json = Json { ignoreUnknownKeys = true }
        private val claimsSerializer = ListSerializer(WorkBlockClaim.serializer())
        private val historySerializer = ListSerializer(WorkBlockExitRecord.serializer())
        private val EXIT_REQUEST = stringPreferencesKey("work_block_exit_request")
        private val EXIT_HISTORY = stringPreferencesKey("work_block_exit_history")

        private val CONFIG_CHOSEN_APPS = stringSetPreferencesKey("config_chosen_apps")
        private val CONFIG_CONSENT_REVISION = intPreferencesKey("config_consent_revision")
    }
}
