package studio.hypertext.curfew.persistence

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import studio.hypertext.curfew.alarm.PendingWeek
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseOccurrence
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.alarm.SunriseScheduleStore
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.alarm.WeeklyTimes
import kotlin.time.Instant

class SunriseAlarmPreferences(
    private val dataStore: DataStore<Preferences>,
) : SunriseScheduleStore {
    val state: Flow<SavedSunriseAlarm?> = dataStore.data.map(::decode)

    override suspend fun read(): SavedSunriseAlarm? = state.first()

    override suspend fun write(alarm: SavedSunriseAlarm) {
        dataStore.edit { preferences ->
            // This file belongs only to Sunrise; one transaction replaces the complete journal.
            preferences.clear()
            preferences[SCHEDULE_ID] = alarm.schedule.id
            preferences[WAKE_TIME] = alarm.schedule.wakeTime.toString()
            preferences[ENABLED] = alarm.schedule.enabled
            alarm.schedule.callbackId?.let { preferences[CALLBACK_ID] = it }
            preferences[WEEKDAYS] =
                alarm.schedule.weekdays
                    .map { it.name }
                    .toSet()
            alarm.schedule.onceDate?.let { preferences[ONCE_DATE] = it.toString() }
            preferences[DAY_WAKE_TIMES] = WeeklyTimes.encode(alarm.schedule.times.wakeTimes)
            preferences[DAY_BEDTIMES] = WeeklyTimes.encode(alarm.schedule.times.bedtimes)
            alarm.occurrence?.let {
                preferences[CAMPAIGN_ID] = it.campaignId
                preferences[OCCURRENCE_DATE] = it.localDate.toString()
                preferences[STARTS_AT] = it.startsAt.toString()
            }
            alarm.completedThrough?.let { preferences[COMPLETED_THROUGH] = it.toString() }
            alarm.pending?.let {
                preferences[PENDING_WEEK] = it.week.encode()
                preferences[PENDING_STARTS_AT] = it.startsAt.toString()
            }
        }
    }

    private fun decode(preferences: Preferences): SavedSunriseAlarm? {
        val id = preferences[SCHEDULE_ID] ?: return null
        val schedule =
            SunriseSchedule(
                id = id,
                wakeTime = LocalTime.parse(requireNotNull(preferences[WAKE_TIME])),
                onceDate = preferences[ONCE_DATE]?.let(LocalDate::parse),
                weekdays = requireNotNull(preferences[WEEKDAYS]).map(DayOfWeek::valueOf).toSet(),
                enabled = requireNotNull(preferences[ENABLED]),
                callbackId = preferences[CALLBACK_ID],
                // Alarms saved before days could differ have neither entry.
                times =
                    WeeklyTimes(
                        WeeklyTimes.decode(preferences[DAY_WAKE_TIMES].orEmpty()),
                        WeeklyTimes.decode(preferences[DAY_BEDTIMES].orEmpty()),
                    ),
            )
        val occurrence =
            preferences[CAMPAIGN_ID]?.let {
                SunriseOccurrence(
                    campaignId = it,
                    localDate = LocalDate.parse(requireNotNull(preferences[OCCURRENCE_DATE])),
                    startsAt = Instant.parse(requireNotNull(preferences[STARTS_AT])),
                )
            }
        return SavedSunriseAlarm(
            schedule,
            occurrence,
            preferences[COMPLETED_THROUGH]?.let(LocalDate::parse),
            preferences[PENDING_WEEK]?.let {
                PendingWeek(WeekPlan.decode(it), Instant.parse(requireNotNull(preferences[PENDING_STARTS_AT])))
            },
        )
    }

    private companion object {
        val SCHEDULE_ID = stringPreferencesKey("schedule_id")
        val WAKE_TIME = stringPreferencesKey("wake_time")
        val ONCE_DATE = stringPreferencesKey("once_date")
        val WEEKDAYS = stringSetPreferencesKey("weekdays")
        val DAY_WAKE_TIMES = stringSetPreferencesKey("day_wake_times")
        val DAY_BEDTIMES = stringSetPreferencesKey("day_bedtimes")
        val ENABLED = booleanPreferencesKey("enabled")
        val CALLBACK_ID = stringPreferencesKey("callback_id")
        val CAMPAIGN_ID = stringPreferencesKey("campaign_id")
        val OCCURRENCE_DATE = stringPreferencesKey("occurrence_date")
        val STARTS_AT = stringPreferencesKey("starts_at")
        val COMPLETED_THROUGH = stringPreferencesKey("completed_through")
        val PENDING_WEEK = stringPreferencesKey("pending_week")
        val PENDING_STARTS_AT = stringPreferencesKey("pending_starts_at")
    }
}
