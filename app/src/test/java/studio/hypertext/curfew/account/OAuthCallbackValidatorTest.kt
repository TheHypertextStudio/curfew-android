package studio.hypertext.curfew.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import studio.hypertext.curfew.config.ProductionServices
import java.net.URLEncoder

/**
 * Verifies OAuth 2.1 callback parsing ([OAuthCallbackValidator]) including RFC 9207 issuer checks,
 * duplicate parameter rejection, authorization error mapping, and [CurfewOidcClient] RFC 7009
 * revocation endpoint wiring.
 */
class OAuthCallbackValidatorTest {
    @Test
    fun parsesValidCallbackWithMatchingRfc9207Issuer() {
        val issuer = ProductionServices.ACCOUNT_ORIGIN
        val encodedIssuer = URLEncoder.encode("$issuer/", "UTF-8")
        val callback = "${AccountOAuthRedirect.URL}?code=auth-code-1&state=state-xyz&iss=$encodedIssuer"

        val parsed = OAuthCallbackValidator.parse(callback, expectedIssuer = issuer)

        assertEquals("auth-code-1", parsed.code)
        assertEquals("state-xyz", parsed.state)
        assertEquals("$issuer/", parsed.issuer)
    }

    @Test
    fun acceptsCallbackWithoutOptionalIssuerForBackwardsCompatibility() {
        val parsed =
            OAuthCallbackValidator.parse(
                "${AccountOAuthRedirect.URL}?code=auth-code-2&state=state-abc",
            )

        assertEquals("auth-code-2", parsed.code)
        assertEquals("state-abc", parsed.state)
        assertNull(parsed.issuer)
    }

    @Test
    fun rejectsMismatchedIssuerDuplicateParametersAndOAuthErrors() {
        val mismatchedIssuer = URLEncoder.encode("https://attacker.example", "UTF-8")
        assertThrows(IllegalArgumentException::class.java) {
            OAuthCallbackValidator.parse(
                "${AccountOAuthRedirect.URL}?code=c1&state=s1&iss=$mismatchedIssuer",
            )
        }

        assertThrows(IllegalArgumentException::class.java) {
            OAuthCallbackValidator.parse(
                "${AccountOAuthRedirect.URL}?code=c1&code=c2&state=s1",
            )
        }

        assertThrows(IllegalArgumentException::class.java) {
            OAuthCallbackValidator.parse(
                "${AccountOAuthRedirect.URL}?code=c1&state=s1&state=s2",
            )
        }

        val error =
            assertThrows(OAuthAuthorizationException::class.java) {
                OAuthCallbackValidator.parse(
                    "${AccountOAuthRedirect.URL}?error=access_denied&error_description=User+cancelled&state=s1",
                )
            }
        assertEquals("access_denied", error.error)
        assertEquals("User cancelled", error.errorDescription)
    }

    @Test
    fun rejectsLookalikeRedirectAndConfiguresRfc7009RevocationEndpoint() {
        assertThrows(IllegalArgumentException::class.java) {
            OAuthCallbackValidator.parse("https://oauth/callback?code=c1&state=s1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            OAuthCallbackValidator.parse("studio.hypertext.curfew://oauth/callback?code=c1&state=s1")
        }

        val oidcClient = CurfewOidcClient.create(clientId = "client-123")
        assertEquals(
            "${ProductionServices.ACCOUNT_ORIGIN.trimEnd('/')}/api/auth/oauth2/revoke",
            oidcClient.config.endpoints?.revocationEndpoint,
        )
    }
}
