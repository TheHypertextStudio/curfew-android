package studio.hypertext.curfew

import studio.hypertext.curfew.account.AccountOAuthRedirect
import studio.hypertext.curfew.docket.DocketAuthorization
import studio.hypertext.curfew.docket.DocketEndpoints
import java.net.URI
import java.net.URISyntaxException

/**
 * Intent action used by the protection service and notification to open the protection
 * destination.
 */
internal const val ACTION_SHOW_ENFORCEMENT = "studio.hypertext.curfew.action.SHOW_ENFORCEMENT"

/**
 * Diagnostic label for an OAuth callback. It never contains the callback URL or authorization
 * code.
 */
private const val REDACTED_CALLBACK_LABEL = "OAuthCallback"

/**
 * Account-related destinations initiated by Android Settings (`Add account` or `Account settings`).
 */
internal enum class AccountLaunchMode {
    SYSTEM_ADD_ACCOUNT,
    OPEN_ACCOUNT,
    OPEN_RECOVERY_KEY,
    OPEN_PORTAL,
}

/**
 * The small set of launch commands Curfew can receive from Android. These values carry only
 * what the destination or feature needs; they do not contain Intent or Context objects.
 */
internal sealed interface LaunchRequest {
    /** Carries the sensitive browser return. Only account exchange should read [url]. */
    class OAuthCallback(
        val url: String,
    ) : LaunchRequest {
        override fun toString() = REDACTED_CALLBACK_LABEL
    }

    /** Presents a single persisted occurrence, independent of which schedule the UI is editing. */
    data class ShowAlarm(
        val campaignId: String,
    ) : LaunchRequest

    /**
     * Opens protection; a notification entry has no intercepted package to display. [askToStop]
     * shows the question that stopping bedtime takes.
     */
    data class Enforcement(
        val interceptedPackage: String?,
        val askToStop: Boolean = false,
    ) : LaunchRequest

    /** Opens Account, Recovery Key, or web portal from Android system Settings. */
    data class AccountAction(
        val mode: AccountLaunchMode,
    ) : LaunchRequest

    /** Carries Docket's browser return. Only the Docket connection should read [url]. */
    class DocketCallback(
        val url: String,
    ) : LaunchRequest {
        override fun toString() = "DocketCallback"
    }

    /** Ordinary launches or inputs that do not identify a supported command. */
    data object None : LaunchRequest
}

/**
 * Validates launch inputs without Android dependencies. An exact OAuth redirect takes
 * priority, then a Docket connection return, followed by an explicitly requested alarm, a protection entry, then an account action.
 * Unknown or incomplete inputs produce [LaunchRequest.None].
 */
internal fun parseLaunchRequest(
    data: String? = null,
    action: String? = null,
    showAlarm: Boolean = false,
    campaignId: String? = null,
    interceptedPackage: String? = null,
    askToStop: Boolean = false,
    accountAction: AccountLaunchMode? = null,
): LaunchRequest {
    val uri =
        try {
            data?.let(::URI)
        } catch (_: URISyntaxException) {
            null
        }
    return when {
        uri != null && AccountOAuthRedirect.matches(uri) -> {
            LaunchRequest.OAuthCallback(requireNotNull(data))
        }

        uri != null && DocketAuthorization.isCallback(requireNotNull(data), DocketEndpoints.current) -> {
            LaunchRequest.DocketCallback(data)
        }

        showAlarm && !campaignId.isNullOrBlank() -> {
            LaunchRequest.ShowAlarm(campaignId)
        }

        action == ACTION_SHOW_ENFORCEMENT -> {
            LaunchRequest.Enforcement(interceptedPackage?.takeUnless(String::isBlank), askToStop)
        }

        accountAction != null -> {
            LaunchRequest.AccountAction(accountAction)
        }

        else -> {
            LaunchRequest.None
        }
    }
}
