package studio.hypertext.curfew.persistence

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.ThemePalette

private val Context.curfewPreferences by preferencesDataStore(name = "curfew_preferences")

data class CurfewPreferenceState(
    val primaryAlarmDeviceId: String?,
    val readinessAcknowledged: Boolean,
    val testSoundCompleted: Boolean,
    val accountEnrolled: Boolean,
    val selectedCallbackId: String?,
    val accountSignedIn: Boolean,
    val verifiedCallbackId: String? = null,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val systemAccountRegistered: Boolean = false,
    val accountLabel: String? = null,
    val lastWakeSyncAtEpochMs: Long? = null,
    val reauthRequired: Boolean = false,
) {
    fun isCallbackReady(callbackId: String): Boolean =
        selectedCallbackId == callbackId && verifiedCallbackId == callbackId
}

class CurfewPreferences(
    private val store: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.curfewPreferences)

    internal constructor(
        @Suppress("UNUSED_PARAMETER") context: Context,
        store: DataStore<Preferences>,
    ) : this(store)

    private val callbackSelection = CallbackSelectionPreferences(store)
    private val accountSession = AccountSessionPreferences(store)

    val state: Flow<CurfewPreferenceState> =
        store.data.map { preferences ->
            CurfewPreferenceState(
                primaryAlarmDeviceId = preferences[PRIMARY_DEVICE],
                readinessAcknowledged = preferences[READINESS_ACKNOWLEDGED] ?: false,
                testSoundCompleted = preferences[TEST_SOUND_COMPLETED] ?: false,
                accountEnrolled = AccountSessionPreferences.decode(preferences).enrolled,
                selectedCallbackId = CallbackSelectionPreferences.decode(preferences).selectedCallbackId,
                verifiedCallbackId = CallbackSelectionPreferences.decode(preferences).verifiedCallbackId,
                accountSignedIn = AccountSessionPreferences.decode(preferences).signedIn,
                appearance = AppearanceSettings(palette = ThemePalette.fromKey(preferences[APPEARANCE_PALETTE])),
                systemAccountRegistered = AccountSessionPreferences.decode(preferences).systemAccountRegistered,
                accountLabel = AccountSessionPreferences.decode(preferences).accountLabel,
                lastWakeSyncAtEpochMs = AccountSessionPreferences.decode(preferences).lastWakeSyncAtEpochMs,
                reauthRequired = AccountSessionPreferences.decode(preferences).reauthRequired,
            )
        }

    suspend fun setThemePalette(palette: ThemePalette) {
        store.edit { it[APPEARANCE_PALETTE] = palette.storageKey }
    }

    suspend fun setPrimaryAlarmDevice(deviceId: String) {
        require(deviceId.isNotBlank())
        store.edit { it[PRIMARY_DEVICE] = deviceId }
    }

    suspend fun acknowledgeLimitations() {
        store.edit { it[READINESS_ACKNOWLEDGED] = true }
    }

    suspend fun setTestSoundConfirmed(confirmed: Boolean) {
        store.edit { it[TEST_SOUND_COMPLETED] = confirmed }
    }

    suspend fun setAccountEnrolled(enrolled: Boolean) {
        accountSession.setEnrolled(enrolled)
    }

    suspend fun setAccountSignedIn(signedIn: Boolean) {
        accountSession.setSignedIn(signedIn)
    }

    suspend fun <T> completeAccountSignIn(recover: suspend () -> T): T = accountSession.completeSignIn(recover)

    suspend fun setSystemAccountRegistered(
        registered: Boolean,
        label: String? = null,
    ) = accountSession.setSystemAccountRegistered(registered, label)

    suspend fun setReauthRequired(required: Boolean) = accountSession.setReauthRequired(required)

    suspend fun recordWakeSync(epochMs: Long) = accountSession.recordWakeSync(epochMs)

    suspend fun clearAccountSession() = accountSession.clear()

    /** Entries asked at or before this time were cleared here and must not come back from another device. */
    suspend fun checkpointHistoryClearedAt(): Long? = store.data.first()[CHECKPOINT_HISTORY_CLEARED_AT]

    suspend fun recordCheckpointHistoryCleared(epochMs: Long) {
        store.edit { it[CHECKPOINT_HISTORY_CLEARED_AT] = epochMs }
    }

    suspend fun selectCallback(callbackId: String) = callbackSelection.select(callbackId)

    suspend fun markCallbackVerifiedIfSelected(callbackId: String): Boolean =
        callbackSelection.markVerifiedIfSelected(callbackId)

    suspend fun clearCallbackIfSelected(callbackId: String) = callbackSelection.clearIfSelected(callbackId)

    /**
     * The key epoch the account last listed for this device. Account recovery raises it, and the
     * service refuses a record sealed with an older one, so an offline release still needs it.
     */
    suspend fun accountKeyEpoch(): Long = store.data.first()[ACCOUNT_KEY_EPOCH] ?: INITIAL_KEY_EPOCH

    suspend fun recordAccountKeyEpoch(epoch: Long) {
        store.edit { it[ACCOUNT_KEY_EPOCH] = epoch }
    }

    /** The week this phone and the account last agreed on, or null before the first schedule pass. */
    suspend fun sharedWeek(): String? = store.data.first()[SHARED_WEEK]

    /** Stores the week this phone and the account now agree on. */
    suspend fun recordSharedWeek(week: String) {
        store.edit { it[SHARED_WEEK] = week }
    }

    suspend fun nextWriterCounter(): Long {
        var next = 0L
        store.edit { preferences ->
            next = (preferences[WRITER_COUNTER] ?: 0L) + 1L
            preferences[WRITER_COUNTER] = next
        }
        return next
    }

    suspend fun deviceStatusVersion(): Long {
        var current = 0L
        store.edit { preferences ->
            current = preferences[DEVICE_STATUS_VERSION] ?: 0L
        }
        return current
    }

    suspend fun recordDeviceStatusVersion(version: Long) {
        require(version > 0L)
        store.edit { preferences ->
            val current = preferences[DEVICE_STATUS_VERSION] ?: 0L
            if (version > current) {
                preferences[DEVICE_STATUS_VERSION] = version
            }
        }
    }

    /** Persists the accepted status version and its schedule digest atomically after HTTP 2xx. */
    suspend fun recordDeviceStatus(
        version: Long,
        scheduleDigest: String,
    ) {
        require(version > 0L)
        require(scheduleDigest.isNotBlank())
        store.edit { preferences ->
            val current = preferences[DEVICE_STATUS_VERSION] ?: 0L
            if (version >= current) {
                preferences[DEVICE_STATUS_VERSION] = version
                preferences[DEVICE_STATUS_SCHEDULE_DIGEST] = scheduleDigest
            }
        }
    }

    /** Returns the last coordinator-accepted status version and schedule digest, or null if none. */
    suspend fun publishedDeviceStatus(): Pair<Long, String>? {
        val preferences = store.data.first()
        val version = preferences[DEVICE_STATUS_VERSION]?.takeIf { it > 0L } ?: return null
        val digest = preferences[DEVICE_STATUS_SCHEDULE_DIGEST]?.takeIf(String::isNotBlank) ?: return null
        return version to digest
    }

    private companion object {
        val PRIMARY_DEVICE = stringPreferencesKey("primary_alarm_device")
        val READINESS_ACKNOWLEDGED = booleanPreferencesKey("readiness_acknowledged")
        val TEST_SOUND_COMPLETED = booleanPreferencesKey("alarm_sound_confirmed")
        val WRITER_COUNTER = longPreferencesKey("device_writer_counter")
        const val INITIAL_KEY_EPOCH = 1L
        val ACCOUNT_KEY_EPOCH = longPreferencesKey("account_key_epoch")
        val DEVICE_STATUS_VERSION = longPreferencesKey("device_status_version")
        val DEVICE_STATUS_SCHEDULE_DIGEST = stringPreferencesKey("device_status_schedule_digest")
        val CHECKPOINT_HISTORY_CLEARED_AT = longPreferencesKey("checkpoint_history_cleared_at")
        val SHARED_WEEK = stringPreferencesKey("shared_week")
        val APPEARANCE_PALETTE = stringPreferencesKey("appearance_palette")
    }
}
