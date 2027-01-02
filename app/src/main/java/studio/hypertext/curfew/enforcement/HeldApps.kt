package studio.hypertext.curfew.enforcement

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import studio.hypertext.curfew.alarm.DeviceClock
import studio.hypertext.curfew.alarm.WaitEnd
import kotlin.time.Instant

/**
 * Apps removed from the bedtime list that bedtimes still block until their wait is over. Without
 * it, emptying the list would lift a bedtime that the schedule itself holds for 24 hours.
 */
internal data class HeldApps(
    val ends: Map<String, WaitEnd> = emptyMap(),
) {
    /** The apps still blocked at [clock]. */
    fun at(clock: DeviceClock): Set<String> = ends.filterValues { !it.isOver(clock) }.keys

    /** These holds after the list changes from [before] to [after]. An app added again is no longer held. */
    fun after(
        before: Set<String>,
        after: Set<String>,
        clock: DeviceClock,
    ): HeldApps = HeldApps(readOn(clock).ends - after + (before - after).associateWith { clock.afterWait() })

    /** These holds expressed in [clock], without the ones that are over. */
    fun readOn(clock: DeviceClock): HeldApps = HeldApps(ends.filterValues { !it.isOver(clock) }.mapValues { it.value.readOn(clock) })

    /** Writes the holds as stable entries. [decode] reads them back. */
    fun encode(): Set<String> = ends.map { (app, end) -> listOf(app, end.at, end.elapsedMillis, end.bootId).joinToString("|") }.toSet()

    companion object {
        private val KEY = stringSetPreferencesKey("config_held_apps")

        /** Reads the holds stored in [prefs]. */
        fun from(prefs: Preferences): HeldApps = decode(prefs[KEY].orEmpty())

        /** Stores [held] inside the caller's edit. */
        fun write(
            prefs: MutablePreferences,
            held: HeldApps,
        ) {
            prefs[KEY] = held.encode()
        }

        /** Restores holds written by [encode], leaving out any entry that cannot be read. */
        fun decode(entries: Set<String>): HeldApps =
            HeldApps(
                entries
                    .mapNotNull { entry ->
                        runCatching {
                            val (app, at, elapsed, boot) = entry.split("|", limit = 4)
                            app to WaitEnd(Instant.parse(at), elapsed.toLong(), boot)
                        }.getOrNull()
                    }.toMap(),
            )
    }
}
