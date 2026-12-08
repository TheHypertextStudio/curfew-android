package studio.hypertext.curfew.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies RFC 7807 [ProblemDetails] content-type matching and lenient JSON decoding.
 */
class ProblemDetailsTest {
    @Test
    fun matchesProblemJsonMediaTypeCaseInsensitivelyWithParameters() {
        assertTrue(ProblemDetails.isProblemJson("application/problem+json"))
        assertTrue(ProblemDetails.isProblemJson("APPLICATION/PROBLEM+JSON; charset=utf-8"))
        assertFalse(ProblemDetails.isProblemJson("application/json"))
        assertFalse(ProblemDetails.isProblemJson(null))
    }

    @Test
    fun decodesValidProblemJsonAndIgnoresUnknownFields() {
        val payload =
            """
            {
              "type": "https://thecurfew.app/problems/rate-limited",
              "title": "Too many requests",
              "status": 429,
              "detail": "Retry after cooldown.",
              "instance": "/sync/wake/status",
              "error": "rate_limited",
              "extraField": "ignored"
            }
            """.trimIndent()

        val parsed = ProblemDetails.parseOrNull("application/problem+json; charset=utf-8", payload)

        assertEquals(
            ProblemDetails(
                type = "https://thecurfew.app/problems/rate-limited",
                title = "Too many requests",
                status = 429,
                detail = "Retry after cooldown.",
                instance = "/sync/wake/status",
                error = "rate_limited",
            ),
            parsed,
        )
    }

    @Test
    fun returnsNullForNonProblemContentTypeBlankOrMalformedBody() {
        assertNull(ProblemDetails.parseOrNull("application/json", """{"title":"Error"}"""))
        assertNull(ProblemDetails.parseOrNull("application/problem+json", "   "))
        assertNull(ProblemDetails.parseOrNull("application/problem+json", "{malformed"))
    }
}
