package studio.hypertext.curfew.persistence

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.map
import studio.hypertext.curfew.config.ProductionServices

data class AccountSessionState(
    val signedIn: Boolean,
    val enrolled: Boolean,
    val systemAccountRegistered: Boolean = false,
    val accountLabel: String? = null,
    val lastWakeSyncAtEpochMs: Long? = null,
    val reauthRequired: Boolean = false,
) {
    val needsEnrollment: Boolean get() = !signedIn || !enrolled
}

/** A retired issuer's flags stay stored but never authorize the current issuer. */
class AccountSessionPreferences(
    private val store: DataStore<Preferences>,
) {
    val state = store.data.map(::decode)

    suspend fun setSignedIn(signedIn: Boolean) {
        store.edit {
            it[SIGNED_IN] = signedIn
            it[ENROLLED] = false
            it[REAUTH_REQUIRED] = false
            if (!signedIn) {
                it[SYSTEM_REGISTERED] = false
                it.remove(ACCOUNT_LABEL)
                it.remove(LAST_WAKE_SYNC_AT)
            }
        }
    }

    suspend fun <T> completeSignIn(recover: suspend () -> T): T {
        setSignedIn(false)
        val recovered = recover()
        setSignedIn(true)
        return recovered
    }

    suspend fun setEnrolled(enrolled: Boolean) {
        store.edit { it[ENROLLED] = enrolled && it[SIGNED_IN] == true }
    }

    suspend fun setSystemAccountRegistered(
        registered: Boolean,
        label: String? = null,
    ) {
        store.edit {
            val active = registered && it[SIGNED_IN] == true
            it[SYSTEM_REGISTERED] = active
            if (active && !label.isNullOrBlank()) {
                it[ACCOUNT_LABEL] = label
            } else if (!active) {
                it.remove(ACCOUNT_LABEL)
            }
        }
    }

    suspend fun setReauthRequired(required: Boolean) {
        store.edit {
            it[REAUTH_REQUIRED] = required && it[SIGNED_IN] == true
        }
    }

    suspend fun recordWakeSync(epochMs: Long) {
        store.edit {
            if (it[SIGNED_IN] == true) it[LAST_WAKE_SYNC_AT] = epochMs
        }
    }

    suspend fun clear() {
        store.edit {
            it[SIGNED_IN] = false
            it[ENROLLED] = false
            it[SYSTEM_REGISTERED] = false
            it[REAUTH_REQUIRED] = false
            it.remove(ACCOUNT_LABEL)
            it.remove(LAST_WAKE_SYNC_AT)
        }
    }

    companion object {
        private val SIGNED_IN = booleanPreferencesKey("account_signed_in:${ProductionServices.ACCOUNT_ORIGIN}")
        private val ENROLLED = booleanPreferencesKey("account_enrolled:${ProductionServices.ACCOUNT_ORIGIN}")
        private val SYSTEM_REGISTERED =
            booleanPreferencesKey("account_system_registered:${ProductionServices.ACCOUNT_ORIGIN}")
        private val ACCOUNT_LABEL = stringPreferencesKey("account_label:${ProductionServices.ACCOUNT_ORIGIN}")
        private val LAST_WAKE_SYNC_AT =
            longPreferencesKey("account_last_wake_sync:${ProductionServices.ACCOUNT_ORIGIN}")
        private val REAUTH_REQUIRED =
            booleanPreferencesKey("account_reauth_required:${ProductionServices.ACCOUNT_ORIGIN}")

        fun decode(preferences: Preferences): AccountSessionState {
            val signedIn = preferences[SIGNED_IN] == true
            return AccountSessionState(
                signedIn = signedIn,
                enrolled = signedIn && preferences[ENROLLED] == true,
                systemAccountRegistered = signedIn && preferences[SYSTEM_REGISTERED] == true,
                accountLabel = preferences[ACCOUNT_LABEL]?.takeIf { signedIn && it.isNotBlank() },
                lastWakeSyncAtEpochMs = preferences[LAST_WAKE_SYNC_AT]?.takeIf { signedIn },
                reauthRequired = signedIn && preferences[REAUTH_REQUIRED] == true,
            )
        }
    }
}
