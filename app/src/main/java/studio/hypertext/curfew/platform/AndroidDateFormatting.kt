package studio.hypertext.curfew.platform

import android.text.format.DateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formats [time] using [locale] conventions and the explicit [use24Hour] clock preference via
 * [DateFormat.getBestDateTimePattern]. Replaces narrow no-break spaces so display typography
 * keeps proper spacing before AM/PM.
 */
internal fun formatLocalizedTime(
    time: LocalTime,
    use24Hour: Boolean,
    locale: Locale,
): String {
    val skeleton = if (use24Hour) "Hm" else "hm"
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
    // ICU puts U+202F before AM/PM, which the display typeface draws with no width at all.
    return time.format(DateTimeFormatter.ofPattern(pattern, locale)).replace('\u202F', '\u00A0')
}

/**
 * Formats [month] with localized month and year ordering for [locale].
 */
internal fun formatLocalizedYearMonth(
    month: YearMonth,
    locale: Locale,
): String = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yMMMM"), locale).format(month)

/**
 * Formats [date] with a localized abbreviated weekday, month and day for [locale], such as
 * "Wed, Jan 7". Weekday and day alone would read "7 Wed" in US English.
 */
internal fun formatLocalizedWeekdayMonthDay(
    date: LocalDate,
    locale: Locale,
): String = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMEEEd"), locale).format(date)
