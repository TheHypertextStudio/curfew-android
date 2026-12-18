package studio.hypertext.curfew.platform

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.net.toUri
import dagger.hilt.android.scopes.ActivityScoped
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.BrowserOAuthEnrollment
import studio.hypertext.curfew.account.system.SystemAccountConfig
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.enforcement.EnforcementBackendReader
import javax.inject.Inject

/**
 * Opens Android settings and browser destinations from the current Activity. Its Hilt Activity
 * scope ensures no singleton retains a window or tries to launch UI with a stale Activity.
 */
@ActivityScoped
internal class SystemSettingsLauncher
    @Inject
    constructor(
        private val activity: Activity,
    ) {
        private val packageUri get() = Uri.fromParts("package", activity.packageName, null)

        fun requestExactAlarmAccess() = open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri))

        fun requestFullScreenAccess() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri))
            }
        }

        fun openAlarmChannel() =
            open(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, PerpetualAlarmService.ALARM_CHANNEL_ID),
            )

        fun openSoundSettings() = open(Intent(Settings.ACTION_SOUND_SETTINGS))

        fun prepareAlarmNotifications() = PerpetualAlarmService.ensureChannels(activity)

        fun openAccessibilitySettings() = open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

        fun openSecuritySettings() = open(Intent(Settings.ACTION_SECURITY_SETTINGS))

        /**
         * Opens the next grant slower mode still needs: Usage access first, then display over
         * apps. The owner returns to Curfew between the two, and the notice re-reads them on
         * resume, so one button walks through both.
         */
        fun openSlowerModeAccess() {
            if (!EnforcementBackendReader.usageAccessGranted(activity)) {
                open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, packageUri))
            } else {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri))
            }
        }

        /**
         * Opens the Advanced Protection page. Android has no public action for it, so this tries
         * the Google Play services page Pixel uses and falls back to Security settings.
         */
        fun openAdvancedProtectionSettings() {
            try {
                activity.startActivity(Intent(ADVANCED_PROTECTION_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                openSecuritySettings()
            } catch (_: SecurityException) {
                openSecuritySettings()
            }
        }

        /** Opens Android's Accounts & Sync settings filtered to Curfew's wake sync authority when supported. */
        fun openAndroidSyncSettings() {
            val authority = SystemAccountConfig.from(activity).wakeAuthority
            val syncIntent =
                Intent(Settings.ACTION_SYNC_SETTINGS).putExtra(
                    Settings.EXTRA_AUTHORITIES,
                    arrayOf(authority),
                )
            try {
                activity.startActivity(syncIntent)
            } catch (_: ActivityNotFoundException) {
                open(Intent(Settings.ACTION_SETTINGS))
            } catch (_: SecurityException) {
                open(Intent(Settings.ACTION_SETTINGS))
            }
        }

        fun openAccountPortal() = open(Intent(Intent.ACTION_VIEW, ProductionServices.ACCOUNT_PORTAL.toUri()))

        fun openCheckIn(url: String) = open(Intent(Intent.ACTION_VIEW, url.toUri()), R.string.check_in_link_failed)

        suspend fun enrollAccount() {
            BrowserOAuthEnrollment(activity).begin()
        }

        private fun open(
            intent: Intent,
            @StringRes failure: Int = R.string.system_destination_unavailable,
        ) {
            try {
                activity.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                showUnavailable(failure)
            } catch (_: SecurityException) {
                showUnavailable(failure)
            }
        }

        private companion object {
            const val ADVANCED_PROTECTION_SETTINGS = "com.google.android.gms.settings.ADVANCED_PROTECTION"
        }

        private fun showUnavailable(
            @StringRes message: Int,
        ) {
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
        }
    }
