package studio.hypertext.curfew

import android.content.Context
import android.content.Intent
import studio.hypertext.curfew.account.system.SystemAccountConfig
import studio.hypertext.curfew.enforcement.CurfewAccessibilityService
import studio.hypertext.curfew.platform.AndroidAlarmClockGateway

/**
 * Reads Android extras and data once, then delegates all selection and validation to the JVM
 * parser. The rest of the app receives typed values rather than an Intent.
 */
internal fun Intent.toLaunchRequest(context: Context): LaunchRequest {
    val config = SystemAccountConfig.from(context)
    val accountAction =
        when (action) {
            config.actionSystemAddAccount -> AccountLaunchMode.SYSTEM_ADD_ACCOUNT
            config.actionOpenAccountSettings -> AccountLaunchMode.OPEN_ACCOUNT
            config.actionOpenRecoveryKey -> AccountLaunchMode.OPEN_RECOVERY_KEY
            config.actionOpenAccountPortal -> AccountLaunchMode.OPEN_PORTAL
            else -> null
        }
    return parseLaunchRequest(
        data = dataString,
        action = action,
        showAlarm = getBooleanExtra(MainActivity.EXTRA_SHOW_ALARM, false),
        campaignId = getStringExtra(AndroidAlarmClockGateway.EXTRA_CAMPAIGN_ID),
        interceptedPackage = getStringExtra(CurfewAccessibilityService.EXTRA_INTERCEPTED_PACKAGE),
        askToStop = getBooleanExtra(CurfewAccessibilityService.EXTRA_ASK_TO_STOP, false),
        accountAction = accountAction,
    )
}
