package studio.hypertext.curfew.account

import studio.hypertext.curfew.BuildConfig

/**
 * Allows first-party OAuth sign-in only on production and staging builds where sign-in is enabled.
 */
internal fun canUseAccountSignIn(
    applicationId: String,
    signInEnabled: Boolean = BuildConfig.ACCOUNT_SIGN_IN_ENABLED,
): Boolean =
    signInEnabled &&
        (applicationId == "studio.hypertext.curfew" || applicationId == "studio.hypertext.curfew.staging")
