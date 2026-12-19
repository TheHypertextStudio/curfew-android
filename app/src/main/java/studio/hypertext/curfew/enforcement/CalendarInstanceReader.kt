package studio.hypertext.curfew.enforcement

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract

/** A calendar the owner can choose as the work-block source. */
data class CalendarChoice(
    val id: Long,
    val name: String,
    val account: String,
)

/**
 * Reads the owner's calendars through CalendarContract. It returns nothing until READ_CALENDAR
 * is granted, so a revoked permission turns the calendar source off instead of failing the
 * service tick.
 */
class CalendarInstanceReader(
    private val context: Context,
) {
    /** True once the owner granted calendar access. */
    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Lists visible calendars for the settings picker. */
    fun calendars(): List<CalendarChoice> {
        if (!hasPermission()) return emptyList()
        val projection =
            arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME,
            )
        val result = mutableListOf<CalendarChoice>()
        context.contentResolver
            .query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    result +=
                        CalendarChoice(cursor.getLong(0), cursor.getString(1).orEmpty(), cursor.getString(2).orEmpty())
                }
            }
        return result
    }

    /**
     * Returns event instances on [calendarId] that overlap the window from [fromEpochMs] to
     * [toEpochMs]. Instances expand recurring events, so each occurrence has its own begin time.
     */
    fun instances(
        calendarId: Long,
        fromEpochMs: Long,
        toEpochMs: Long,
    ): List<CalendarEventInstance> {
        if (!hasPermission()) return emptyList()
        val uri =
            CalendarContract.Instances.CONTENT_URI
                .buildUpon()
                .also {
                    ContentUris.appendId(it, fromEpochMs)
                    ContentUris.appendId(it, toEpochMs)
                }.build()
        val projection =
            arrayOf(
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.DESCRIPTION,
            )
        val result = mutableListOf<CalendarEventInstance>()
        context.contentResolver
            .query(
                uri,
                projection,
                "${CalendarContract.Instances.CALENDAR_ID} = ?",
                arrayOf(calendarId.toString()),
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    result +=
                        CalendarEventInstance(
                            eventId = cursor.getLong(0),
                            title = cursor.getString(1).orEmpty(),
                            beginEpochMs = cursor.getLong(2),
                            endEpochMs = cursor.getLong(3),
                            allDay = cursor.getInt(4) != 0,
                            details = cursor.getString(5).orEmpty(),
                        )
                }
            }
        return result
    }
}
