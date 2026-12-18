package studio.hypertext.curfew.enforcement

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/**
 * Builds the [SafetyContext] for the accessibility service from Android's own answers about who
 * holds each safety role. Every package query here is covered by a `<queries>` entry in the
 * manifest, so Curfew never needs QUERY_ALL_PACKAGES.
 *
 * RoleManager reports holders of other packages' roles only to privileged callers, so the
 * resolver reads the same roles through their public holder APIs: TelecomManager for the
 * dialer, Telephony for SMS, and the default HOME activity for the launcher. Contacts, maps and
 * Settings have no single holder, so every app that answers their intents is kept usable.
 *
 * Role lookups are cached for [ROLE_CACHE_MS]; call state is read fresh on every event because
 * a call can start at any moment.
 */
class SafetyContextResolver(
    private val context: Context,
) {
    private var cachedRoles: SafetyContext? = null
    private var cachedAtElapsedMs: Long = Long.MIN_VALUE

    /** Returns the current safety context, adding [ownerAlwaysAllowed] and live call state. */
    fun resolve(
        nowElapsedMs: Long,
        ownerAlwaysAllowed: Set<String>,
    ): SafetyContext {
        val roles =
            cachedRoles?.takeIf { nowElapsedMs - cachedAtElapsedMs in 0 until ROLE_CACHE_MS }
                ?: resolveRoles().also {
                    cachedRoles = it
                    cachedAtElapsedMs = nowElapsedMs
                }
        return roles.copy(isInCall = isInCall(), ownerAlwaysAllowedPackages = ownerAlwaysAllowed)
    }

    private fun resolveRoles(): SafetyContext {
        val pm = context.packageManager
        val telecom = context.getSystemService(TelecomManager::class.java)
        val dialers = handlers(pm, Intent(Intent.ACTION_DIAL, Uri.parse("tel:")))
        val sms = handlers(pm, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
        return SafetyContext(
            curfewPackage = context.packageName,
            defaultDialerPackage = telecom?.defaultDialerPackage,
            defaultSmsPackage = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull(),
            homePackages = handlers(pm, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)),
            activeNavigationPackages = emptySet(),
            contactsPackages =
                dialers + sms +
                    handlers(pm, Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)) +
                    handlers(pm, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS)),
            mapsPackages =
                handlers(pm, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=home"))) +
                    handlers(pm, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS)) +
                    handlers(pm, Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=home"))),
            settingsPackages = handlers(pm, Intent(Settings.ACTION_SETTINGS)),
            inputMethodPackages =
                context
                    .getSystemService(InputMethodManager::class.java)
                    ?.enabledInputMethodList
                    ?.mapTo(mutableSetOf()) { it.packageName }
                    .orEmpty(),
            alarmClockPackages =
                handlers(pm, Intent(AlarmClock.ACTION_SHOW_ALARMS)) + handlers(pm, Intent(AlarmClock.ACTION_SET_ALARM)),
        )
    }

    private fun handlers(
        pm: PackageManager,
        intent: Intent,
    ): Set<String> =
        pm
            .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .mapNotNullTo(mutableSetOf()) { it.activityInfo?.packageName }

    private fun isInCall(): Boolean {
        val mode = context.getSystemService(AudioManager::class.java)?.mode
        return mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_CALL_SCREENING ||
            mode == AudioManager.MODE_RINGTONE
    }

    private companion object {
        /** Role holders change only when the owner switches defaults, so a minute of staleness is safe. */
        const val ROLE_CACHE_MS = 60_000L
    }
}
