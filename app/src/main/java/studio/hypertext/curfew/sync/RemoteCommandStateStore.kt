package studio.hypertext.curfew.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.protocols.RemoteCommandJWKS
import studio.hypertext.curfew.protocols.RemoteCommandResult

private val Context.remoteCommandDataStore by preferencesDataStore(name = "curfew_remote_commands")

/** Cached coordinator public key set together with its fetch timestamp and TTL. */
internal data class CachedRemoteCommandJwks(
    val jwks: RemoteCommandJWKS,
    val fetchedAtEpochMs: Long,
    val maxAgeSeconds: Long,
) {
    /** Returns true when this cache entry is still fresh at [nowEpochMs]. */
    fun isFresh(nowEpochMs: Long): Boolean {
        val ttlMs = maxAgeSeconds.coerceAtLeast(0L) * 1_000L
        return nowEpochMs >= fetchedAtEpochMs && (nowEpochMs - fetchedAtEpochMs) < ttlMs
    }
}

/** Durable replay-protection, idempotency, result outbox, and JWKS cache snapshot. */
internal data class RemoteCommandState(
    val bindingUserId: String? = null,
    val bindingDeviceId: String? = null,
    val highestSequence: Long = 0L,
    val pendingResults: List<RemoteCommandResult> = emptyList(),
    val resultsByIdempotencyKey: Map<String, RemoteCommandResult> = emptyMap(),
    val cachedJwks: CachedRemoteCommandJwks? = null,
)

/** Storage abstraction enabling in-memory unit tests without DataStore or Room files. */
internal interface RemoteCommandStateStorage {
    suspend fun load(): RemoteCommandState

    suspend fun save(state: RemoteCommandState)
}

/**
 * DataStore-backed implementation of [RemoteCommandStateStorage]. Uses its own dedicated file so
 * remote-command replay state and outbox entries survive restarts with zero Room schema changes.
 */
internal class DataStoreRemoteCommandStateStore(
    private val dataStore: DataStore<Preferences>,
) : RemoteCommandStateStorage {
    constructor(context: Context) : this(context.applicationContext.remoteCommandDataStore)

    override suspend fun load(): RemoteCommandState {
        val prefs = dataStore.data.first()
        val pending =
            prefs[PENDING_RESULTS]
                ?.let { raw -> runCatching { json.decodeFromString<List<RemoteCommandResult>>(raw) }.getOrNull() }
                .orEmpty()
        val byKey =
            prefs[RESULTS_BY_KEY]
                ?.let { raw ->
                    runCatching { json.decodeFromString<Map<String, RemoteCommandResult>>(raw) }.getOrNull()
                }.orEmpty()
        val jwks =
            prefs[JWKS_JSON]?.let { raw ->
                val fetchedAt = prefs[JWKS_FETCHED_AT_MS] ?: return@let null
                val maxAge = prefs[JWKS_MAX_AGE_SECONDS] ?: DEFAULT_JWKS_MAX_AGE_SECONDS
                runCatching { json.decodeFromString<RemoteCommandJWKS>(raw) }
                    .getOrNull()
                    ?.takeIf(RemoteCommandJwsCrypto::isValidJwks)
                    ?.let { CachedRemoteCommandJwks(it, fetchedAt, maxAge) }
            }
        return RemoteCommandState(
            bindingUserId = prefs[BINDING_USER_ID]?.takeIf(String::isNotBlank),
            bindingDeviceId = prefs[BINDING_DEVICE_ID]?.takeIf(String::isNotBlank),
            highestSequence = prefs[HIGHEST_SEQUENCE] ?: 0L,
            pendingResults = pending,
            resultsByIdempotencyKey = byKey,
            cachedJwks = jwks,
        )
    }

    override suspend fun save(state: RemoteCommandState) {
        val trimmedByKey =
            if (state.resultsByIdempotencyKey.size > MAX_IDEMPOTENCY_ENTRIES) {
                state.resultsByIdempotencyKey.entries
                    .toList()
                    .takeLast(MAX_IDEMPOTENCY_ENTRIES)
                    .associate { it.key to it.value }
            } else {
                state.resultsByIdempotencyKey
            }
        dataStore.edit { prefs ->
            state.bindingUserId?.let { prefs[BINDING_USER_ID] = it } ?: prefs.remove(BINDING_USER_ID)
            state.bindingDeviceId?.let { prefs[BINDING_DEVICE_ID] = it } ?: prefs.remove(BINDING_DEVICE_ID)
            prefs[HIGHEST_SEQUENCE] = state.highestSequence
            prefs[PENDING_RESULTS] = json.encodeToString(state.pendingResults)
            prefs[RESULTS_BY_KEY] = json.encodeToString(trimmedByKey)
            val cached = state.cachedJwks
            if (cached != null) {
                prefs[JWKS_JSON] = json.encodeToString(cached.jwks)
                prefs[JWKS_FETCHED_AT_MS] = cached.fetchedAtEpochMs
                prefs[JWKS_MAX_AGE_SECONDS] = cached.maxAgeSeconds
            } else {
                prefs.remove(JWKS_JSON)
                prefs.remove(JWKS_FETCHED_AT_MS)
                prefs.remove(JWKS_MAX_AGE_SECONDS)
            }
        }
    }

    companion object {
        const val DEFAULT_JWKS_MAX_AGE_SECONDS = 300L
        const val MAX_IDEMPOTENCY_ENTRIES = 128

        private val json =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        private val BINDING_USER_ID = stringPreferencesKey("binding_user_id")
        private val BINDING_DEVICE_ID = stringPreferencesKey("binding_device_id")
        private val HIGHEST_SEQUENCE = longPreferencesKey("highest_sequence")
        private val PENDING_RESULTS = stringPreferencesKey("pending_results")
        private val RESULTS_BY_KEY = stringPreferencesKey("results_by_idempotency_key")
        private val JWKS_JSON = stringPreferencesKey("jwks_json")
        private val JWKS_FETCHED_AT_MS = longPreferencesKey("jwks_fetched_at_ms")
        private val JWKS_MAX_AGE_SECONDS = longPreferencesKey("jwks_max_age_seconds")
    }
}
