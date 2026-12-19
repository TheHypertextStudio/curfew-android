package studio.hypertext.curfew.enforcement.judge

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import studio.hypertext.curfew.enforcement.WorkBlockClaim
import studio.hypertext.curfew.enforcement.WorkBlockSource

/**
 * Pins the wire names to `schemas/work-block-provider.json` in curfew-protocols, and tests how a
 * stored session becomes the judge's input.
 */
class WorkBlockProtocolShapeTest {
    private val json = Json { encodeDefaults = false }

    @Test
    fun `verdicts use the protocol's field and enum names`() {
        val verdict =
            WorkBlockVerdict(
                WorkBlockDecision.BLOCK,
                WorkBlockDecidedBy.FAIL_CLOSED,
                WorkBlockVerdictScope.EXACT,
                "This isn't on the block's list.",
            )
        assertEquals(
            """{"decision":"block","decidedBy":"fail_closed","scope":"exact","reason":"This isn't on the block's list."}""",
            json.encodeToString(WorkBlockVerdict.serializer(), verdict),
        )
        assertEquals(
            listOf("safety_set", "required", "owner", "cache", "model", "plugin", "fail_closed"),
            WorkBlockDecidedBy.entries.map { json.encodeToString(WorkBlockDecidedBy.serializer(), it).trim('"') },
        )
    }

    @Test
    fun `changes use the protocol's field names and a UTC instant`() {
        val change = WorkBlockJudgeInputs.appActivated("com.reddit.frontpage", "Reddit", 1_766_048_400_000L)
        assertEquals(
            """{"kind":"app_activate","platform":"android","appID":"com.reddit.frontpage",""" +
                """"appName":"Reddit","observedAt":"2025-12-18T09:00:00Z"}""",
            json.encodeToString(WorkBlockEnvironmentChange.serializer(), change),
        )
    }

    @Test
    fun `a session becomes one context per claim with its details`() {
        val claims =
            listOf(
                WorkBlockClaim(
                    "calendar:1:0",
                    WorkBlockSource.CALENDAR,
                    "Launch post",
                    0,
                    60_000,
                    setOf("a"),
                    "Draft it",
                ),
                WorkBlockClaim("docket:t:r", WorkBlockSource.DOCKET, "Ship judge", 0, null, setOf("b")),
            )
        val session =
            EnforcementSession(
                sessionId = "s1",
                purpose = EnforcementPurpose.PROTECTED_WORK,
                startEpochMs = 0,
                elapsedRealtimeStartMs = 0,
                durationMinutes = 60,
                wallClockExpiryEpochMs = 60_000,
                chosenAppPackages = emptySet(),
                consentRevision = 1,
                state = EnforcementSessionState.ACTIVE,
                label = "Launch post · Ship judge",
                allowedAppPackages = setOf("a", "b"),
                claims = claims,
            )
        val input = WorkBlockJudgeInputs.from(session)
        assertEquals("s1+calendar:1:0+docket:t:r", input.blockKey)
        assertEquals(
            listOf(WorkBlockContext("Launch post", "Draft it"), WorkBlockContext("Ship judge")),
            input.contexts,
        )
        assertEquals(setOf("a", "b"), input.profileAllowList)
        assertEquals(
            listOf(WorkBlockContext("Work block")),
            WorkBlockJudgeInputs.from(session.copy(label = "", claims = emptyList())).contexts,
        )
    }
}
