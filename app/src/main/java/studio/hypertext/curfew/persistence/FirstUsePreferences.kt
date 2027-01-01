package studio.hypertext.curfew.persistence

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.WeeklyTimes
import java.io.IOException

private val Context.firstUsePreferences by preferencesDataStore(name = "curfew_first_use")

/**
 * The saved introduction choice. DEFERRED is no longer written; it stays so records from the old
 * "Save for later" button still decode, and those people resume setup.
 */
enum class FirstUseChoice { STARTED, DEFERRED }

data class FirstUseState(
    val choice: FirstUseChoice? = null,
    val draft: AlarmSetupDraft? = null,
) {
    fun needsWelcome(hasSavedAlarm: Boolean): Boolean = !hasSavedAlarm && choice == null && draft == null
}

class FirstUsePreferences(
    private val store: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.applicationContext.firstUsePreferences)

    val state: Flow<FirstUseState> =
        store.data.map { preferences ->
            FirstUseState(
                FirstUseChoice.entries.firstOrNull { it.name == preferences[INTRODUCTION_CHOICE] },
                decodeDraft(preferences),
            )
        }

    val loadState: Flow<FirstUseLoadState> =
        state
            .map<FirstUseState, FirstUseLoadState> { FirstUseLoadState.Ready(it) }
            .onStart { emit(FirstUseLoadState.Loading) }
            .catch { failure ->
                if (failure is IOException) emit(FirstUseLoadState.Error) else throw failure
            }

    suspend fun chooseContinue() = choose(FirstUseChoice.STARTED)

    suspend fun saveDraft(draft: AlarmSetupDraft) {
        store.edit {
            it[INTRODUCTION_CHOICE] = FirstUseChoice.STARTED.name
            it[DRAFT_ID] = draft.id
            it[DRAFT_TIME] = draft.wakeTime.toString()
            if (draft.onceDate != null) it[DRAFT_DATE] = draft.onceDate.toString() else it.remove(DRAFT_DATE)
            it[DRAFT_DAYS] =
                draft.weekdays
                    .sortedBy { day ->
                        day.isoDayNumber
                    }.joinToString(",") { day -> day.isoDayNumber.toString() }
            it[DRAFT_WAKE_TIMES] = WeeklyTimes.encode(draft.times.wakeTimes)
            it[DRAFT_BEDTIMES] = WeeklyTimes.encode(draft.times.bedtimes)
        }
    }

    suspend fun clearDraft() {
        store.edit {
            it.remove(DRAFT_ID)
            it.remove(DRAFT_TIME)
            it.remove(DRAFT_DATE)
            it.remove(DRAFT_DAYS)
            it.remove(DRAFT_WAKE_TIMES)
            it.remove(DRAFT_BEDTIMES)
        }
    }

    private fun decodeDraft(preferences: Preferences): AlarmSetupDraft? =
        runCatching {
            val id = preferences[DRAFT_ID] ?: return null
            val time = preferences[DRAFT_TIME] ?: return null
            val days = preferences[DRAFT_DAYS] ?: return null
            AlarmSetupDraft(
                id,
                LocalTime.parse(time),
                preferences[DRAFT_DATE]?.let(LocalDate::parse),
                if (days.isEmpty()) emptySet() else days.split(",").map { DayOfWeek(it.toInt()) }.toSet(),
                WeeklyTimes(
                    WeeklyTimes.decode(preferences[DRAFT_WAKE_TIMES].orEmpty()),
                    WeeklyTimes.decode(preferences[DRAFT_BEDTIMES].orEmpty()),
                ),
            )
        }.getOrNull()

    private suspend fun choose(choice: FirstUseChoice) {
        store.edit { it[INTRODUCTION_CHOICE] = choice.name }
    }

    private companion object {
        // An introduction choice cannot stand in for live access, hearing, or alarm activation.
        val INTRODUCTION_CHOICE = stringPreferencesKey("introduction_choice_v1")
        val DRAFT_ID = stringPreferencesKey("setup_draft_id")
        val DRAFT_TIME = stringPreferencesKey("setup_draft_time")
        val DRAFT_DATE = stringPreferencesKey("setup_draft_date")
        val DRAFT_DAYS = stringPreferencesKey("setup_draft_days")
        val DRAFT_WAKE_TIMES = stringSetPreferencesKey("setup_draft_wake_times")
        val DRAFT_BEDTIMES = stringSetPreferencesKey("setup_draft_bedtimes")
    }
}
