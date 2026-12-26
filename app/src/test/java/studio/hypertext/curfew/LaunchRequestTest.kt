package studio.hypertext.curfew

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import studio.hypertext.curfew.account.AccountOAuthRedirect
import studio.hypertext.curfew.docket.DocketAuthorization
import studio.hypertext.curfew.docket.DocketEndpoints

/**
 * Covers launch precedence and validation without an Android runtime, including redaction of
 * OAuth return data.
 */
class LaunchRequestTest {
    @Test
    fun oauthCallbackWinsAndItsCodeIsNotLoggedByToString() {
        val url = "${AccountOAuthRedirect.URL}?code=fixture-code&state=fixture-state"
        val request = parseLaunchRequest(url, showAlarm = true, campaignId = "alarm-1") as LaunchRequest.OAuthCallback
        assertEquals(url, request.url)
        assertFalse(request.toString().contains("fixture-code"))
        assertFalse(request.toString().contains("fixture-state"))
    }

    @Test
    fun docketCallbackUsesVerifiedHttpsAppLinkAndRejectsCustomScheme() {
        val valid = "${DocketAuthorization.redirectUri(DocketEndpoints.current)}?code=docket-code&state=docket-state"
        val request =
            parseLaunchRequest(valid, showAlarm = true, campaignId = "alarm-1") as LaunchRequest.DocketCallback
        assertEquals(valid, request.url)
        assertFalse(request.toString().contains("docket-code"))
        assertFalse(request.toString().contains("docket-state"))

        for (rejected in listOf(
            "studio.hypertext.curfew://docket-oauth/callback?code=c&state=s",
            "https://evil.example/oauth/callback/native/android?code=c&state=s",
            "${DocketAuthorization.redirectUri(DocketEndpoints.current)}/extra?code=c&state=s",
            "${DocketAuthorization.redirectUri(DocketEndpoints.current)}?code=%zz",
        )) {
            assertEquals(LaunchRequest.None, parseLaunchRequest(rejected))
        }
    }

    @Test
    fun unrelatedAndMalformedUrisAreIgnored() {
        for (url in listOf(
            "https://oauth/callback",
            "studio.hypertext.curfew://oauth/callback",
            "https://evil.example/oauth/callback/native/android",
            "${AccountOAuthRedirect.URL}/extra",
            "${AccountOAuthRedirect.URL}?code=%zz",
        )) {
            assertEquals(LaunchRequest.None, parseLaunchRequest(url))
        }
    }

    @Test
    fun alarmRequiresBothAnExplicitRequestAndANonblankCampaignId() {
        assertEquals(LaunchRequest.None, parseLaunchRequest(campaignId = "alarm-1"))
        assertEquals(LaunchRequest.None, parseLaunchRequest(showAlarm = true, campaignId = " "))
        assertEquals(LaunchRequest.ShowAlarm("alarm-1"), parseLaunchRequest(showAlarm = true, campaignId = "alarm-1"))
    }

    @Test
    fun enforcementNotificationCanOpenWithoutAnInterceptedPackage() {
        val action = ACTION_SHOW_ENFORCEMENT
        assertEquals(LaunchRequest.Enforcement(null), parseLaunchRequest(action = action))
        assertEquals(
            LaunchRequest.Enforcement("example.entertainment"),
            parseLaunchRequest(action = action, interceptedPackage = "example.entertainment"),
        )
        assertEquals(LaunchRequest.None, parseLaunchRequest(interceptedPackage = "example.entertainment"))
        assertEquals(LaunchRequest.Enforcement(null, true), parseLaunchRequest(action = action, askToStop = true))
        assertEquals(LaunchRequest.None, parseLaunchRequest(askToStop = true))
    }

    @Test
    fun accountActionRoutesWhenHigherPriorityCommandsAreAbsent() {
        assertEquals(
            LaunchRequest.AccountAction(AccountLaunchMode.SYSTEM_ADD_ACCOUNT),
            parseLaunchRequest(accountAction = AccountLaunchMode.SYSTEM_ADD_ACCOUNT),
        )
        assertEquals(
            LaunchRequest.Enforcement(null),
            parseLaunchRequest(action = ACTION_SHOW_ENFORCEMENT, accountAction = AccountLaunchMode.OPEN_ACCOUNT),
        )
    }
}
