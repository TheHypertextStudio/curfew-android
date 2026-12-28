package studio.hypertext.curfew.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import kotlin.time.Instant

class DeviceStatusPublisherTest {
    private val deviceId = "11111111-2222-4333-8444-555555555555"
    private val nowMs = Instant.parse("2026-12-20T09:00:00Z").toEpochMilliseconds()
    private val elapsedMs = 100_000L
    private val digestRegex = Regex("^[A-Za-z0-9_-]{43}$")
    private val cursorRegex = Regex("^[A-Za-z0-9_-]{22,128}$")

    private fun activeSession(purpose: EnforcementPurpose) =
        EnforcementSession(
            sessionId = "session-1",
            purpose = purpose,
            startEpochMs = nowMs - 60_000L,
            elapsedRealtimeStartMs = elapsedMs - 60_000L,
            durationMinutes = 60,
            wallClockExpiryEpochMs = nowMs + 3_540_000L,
            chosenAppPackages = setOf("com.example.distraction"),
            consentRevision = 2,
            state = EnforcementSessionState.ACTIVE,
            label = "Deep work",
            allowedAppPackages = setOf("studio.hypertext.curfew"),
        )

    @Test
    fun `active bedtime session publishes locked phase matching protocol schema`() {
        val session = activeSession(EnforcementPurpose.BEDTIME)
        val payload =
            DeviceStatusFactory.create(
                deviceId = deviceId,
                session = session,
                statusVersion = 4L,
                nowEpochMs = nowMs,
                elapsedRealtimeMs = elapsedMs,
                timeZoneId = "America/Los_Angeles",
            )

        assertEquals("status", payload["type"]?.jsonPrimitive?.content)
        assertEquals(deviceId, payload["deviceId"]?.jsonPrimitive?.content)
        assertEquals("locked", payload["phase"]?.jsonPrimitive?.content)
        assertEquals("America/Los_Angeles", payload["timeZone"]?.jsonPrimitive?.content)
        assertEquals(4L, payload["statusVersion"]?.jsonPrimitive?.long)
        assertEquals("2026-12-20T09:00:00Z", payload["observedAt"]?.jsonPrimitive?.content)
        assertEquals("2026-12-20T09:59:00Z", payload["activeLockoutEndsAt"]?.jsonPrimitive?.content)
        assertTrue(digestRegex.matches(payload["scheduleDigest"]!!.jsonPrimitive.content))
        assertTrue(cursorRegex.matches(payload["cursor"]!!.jsonPrimitive.content))
    }

    @Test
    fun `expired or missing session publishes working phase and falls back on non-IANA timezone`() {
        val expired =
            activeSession(EnforcementPurpose.PROTECTED_WORK).copy(
                wallClockExpiryEpochMs = nowMs - 1_000L,
            )
        val payload =
            DeviceStatusFactory.create(
                deviceId = deviceId,
                session = expired,
                statusVersion = 1L,
                nowEpochMs = nowMs,
                elapsedRealtimeMs = elapsedMs,
                timeZoneId = "UTC",
            )

        assertEquals("working", payload["phase"]?.jsonPrimitive?.content)
        assertEquals("Etc/UTC", payload["timeZone"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, payload["activeLockoutEndsAt"])
    }

    @Test
    fun `reporter saves incremented statusVersion only after HTTP 2xx`() =
        runBlocking {
            val saved = mutableListOf<Pair<Long, String>>()
            var postedEndpoint: String? = null
            var postedBody: String? = null
            val okReporter =
                DeviceStatusReporter(
                    loadSession = { activeSession(EnforcementPurpose.PROTECTED_WORK) },
                    resolveDeviceId = { deviceId },
                    readVersion = { 7L },
                    saveVersion = { saved += it to "" },
                    saveStatus = { version, digest -> saved += version to digest },
                    executePost = { endpoint, jsonBody ->
                        postedEndpoint = endpoint
                        postedBody = jsonBody
                        200
                    },
                    nowEpochMs = { nowMs },
                    elapsedRealtimeMs = { elapsedMs },
                    ioDispatcher = Dispatchers.Unconfined,
                )

            assertTrue(okReporter.publish())
            assertTrue(postedEndpoint!!.endsWith("/sync/status"))
            val postedJson = Json.parseToJsonElement(postedBody!!).jsonObject
            assertEquals(8L, postedJson["statusVersion"]?.jsonPrimitive?.long)
            val expectedDigest = postedJson["scheduleDigest"]!!.jsonPrimitive.content
            assertEquals(listOf(8L to expectedDigest), saved)

            val failingReporter =
                DeviceStatusReporter(
                    loadSession = { null },
                    resolveDeviceId = { deviceId },
                    readVersion = { 8L },
                    saveVersion = { saved += it to "" },
                    saveStatus = { version, digest -> saved += version to digest },
                    executePost = { _, _ -> 503 },
                    nowEpochMs = { nowMs },
                    elapsedRealtimeMs = { elapsedMs },
                    ioDispatcher = Dispatchers.Unconfined,
                )

            assertFalse(failingReporter.publish())
            assertEquals(listOf(8L to expectedDigest), saved)
        }
}
