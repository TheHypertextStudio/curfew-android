package studio.hypertext.curfew.enforcement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "Back to work" returns to the allowed app used last, never to a blocked one. */
class RecentAllowedAppTest {
    @Test
    fun picksTheNewestAllowedAppAndSkipsBlockedOnes() {
        val events =
            listOf(
                ResumedEvent("com.slack", 100),
                ResumedEvent("com.google.android.gm", 200),
                ResumedEvent("com.google.android.youtube", 300),
            )
        assertEquals("com.google.android.gm", mostRecentAllowed(events, setOf("com.slack", "com.google.android.gm")))
    }

    @Test
    fun noAllowedAppMeansHome() {
        assertNull(mostRecentAllowed(listOf(ResumedEvent("com.google.android.youtube", 1)), setOf("com.slack")))
        assertNull(mostRecentAllowed(emptyList(), setOf("com.slack")))
    }
}
