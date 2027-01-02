package studio.hypertext.curfew.platform

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import studio.hypertext.curfew.alarm.DeviceClock
import kotlin.time.Clock
import kotlin.time.Instant

/** Names the phone's current start, which changes with every restart. */
internal fun Context.currentBootId(): String = "boot-${Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)}"

/** Reads the phone's clocks at [now]. */
internal fun Context.deviceClock(now: Instant = Clock.System.now()): DeviceClock =
    DeviceClock(now, SystemClock.elapsedRealtime(), currentBootId())
