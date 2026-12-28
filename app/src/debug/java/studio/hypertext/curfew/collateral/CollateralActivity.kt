package studio.hypertext.curfew.collateral

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant
import kotlinx.datetime.toJavaZoneId
import studio.hypertext.curfew.ui.LocalFixedInstant
import studio.hypertext.curfew.ui.LocalMotionEnabled
import studio.hypertext.curfew.ui.theme.CurfewTheme

/** Set to "1" by the capture tool. Without it the activity closes. */
private const val EXTRA_ENABLED = "hypertext_collateral"

/** The id of the [CollateralMoment] to draw. */
private const val EXTRA_MOMENT = "hypertext_collateral_moment"

/** The local date and time every screen shows, such as `2026-01-06T09:41:00`. */
private const val EXTRA_CLOCK = "hypertext_collateral_clock"

/** The IANA zone [EXTRA_CLOCK] is in. */
private const val EXTRA_TIMEZONE = "hypertext_collateral_timezone"

/**
 * Curfew as release captures show it: the app's own screens with made-up content at a fixed time.
 *
 * It exists only in debug builds. `hypertext collateral capture` starts it with the
 * `HYPERTEXT_COLLATERAL_*` values as lowercase string extras, and only the shell may start it. It
 * reads no alarm, checkpoint or account on the device and starts no alarm or block.
 * See docs/RELEASE_COLLATERAL.md.
 */
class CollateralActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getStringExtra(EXTRA_ENABLED) != "1") {
            finish()
            return
        }
        val moment = CollateralMoment.of(intent.getStringExtra(EXTRA_MOMENT))
        val zone =
            TimeZoneContext.System.get(checkNotNull(intent.getStringExtra(EXTRA_TIMEZONE)) { "No timezone was given" })
        val time = LocalDateTime.parse(checkNotNull(intent.getStringExtra(EXTRA_CLOCK)) { "No clock was given" })
        // Screens format times in the default zone, which on an emulator is the host's.
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone.toJavaZoneId()))
        val now = time.toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(
                LocalFixedInstant provides now,
                // Entrances and pulsing would leave each capture at a different frame.
                LocalMotionEnabled provides false,
            ) {
                CurfewTheme { CollateralScreen(moment = moment, now = now, zone = zone) }
            }
        }
    }
}
