package studio.hypertext.curfew.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import studio.hypertext.curfew.R

/**
 * A primary destination with the resource IDs for its label and icon. Rail and bottom
 * navigation use the same list.
 */
data class CurfewNavItem(
    val destination: CurfewDestination,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
)

/** Destinations shown in the primary navigation controls, in their display order. */
val PrimaryNavItems =
    listOf(
        CurfewNavItem(CurfewDestination.Daily, R.string.pane_alarm, R.drawable.ic_alarm_rounded),
        CurfewNavItem(CurfewDestination.Checkpoints, R.string.checkpoints_title, R.drawable.ic_schedule_24),
        CurfewNavItem(CurfewDestination.Enforcement, R.string.nav_bedtime, R.drawable.ic_lock_rounded),
        CurfewNavItem(CurfewDestination.Settings, R.string.pane_settings, R.drawable.ic_settings_rounded),
    )

/**
 * Whether this destination is displayed inside [primary]'s navigation section, so the rail and
 * bottom bar keep the section highlighted while one of its pushed screens is open.
 */
internal fun CurfewDestination.belongsTo(primary: CurfewDestination): Boolean =
    this == primary ||
        when (primary) {
            CurfewDestination.Daily -> {
                this in
                    setOf(
                        CurfewDestination.Edit,
                        CurfewDestination.Readiness,
                        CurfewDestination.CheckIn,
                        CurfewDestination.Review,
                        CurfewDestination.CodeIntro,
                        CurfewDestination.PlaceName,
                        CurfewDestination.PlaceCode,
                        CurfewDestination.PlaceScan,
                        CurfewDestination.PlaceDone,
                    )
            }

            CurfewDestination.Checkpoints -> {
                this == CurfewDestination.CheckpointHistory || this == CurfewDestination.CheckpointEditor
            }

            CurfewDestination.Settings -> {
                this == CurfewDestination.Account || this == CurfewDestination.Appearance
            }

            else -> {
                false
            }
        }
