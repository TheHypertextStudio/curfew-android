package studio.hypertext.curfew.sync

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Pins the Curfew Protocols 0.1.0 checkpoint wire format: schedule and question
 * round-trips, tombstones, clean skipping of unobservable triggers, and entry
 * encoding for resolved and open responses.
 */
class CheckpointSyncCodecTest {
    /** Parses an encoded payload into a JSON object for field assertions. */
    private fun parse(json: String) = Json.parseToJsonElement(json).jsonObject

    /** Builds a definition with all four question kinds and a fixed schedule. */
    private fun fixedDefinition(): CheckpointDefinition =
        CheckpointDefinition(
            id = "11111111-2222-4333-8444-555555555555",
            name = "Morning check-in",
            questions =
                listOf(
                    CheckpointQuestion.Rating(
                        id = "mood",
                        prompt = "How is your mood?",
                        scaleMax = 5,
                        lowLabel = "Rough",
                        highLabel = "Great",
                    ),
                    CheckpointQuestion.YesNo(id = "slept", prompt = "Did you sleep well?"),
                    CheckpointQuestion.Choice(
                        id = "plan",
                        prompt = "What is first?",
                        options = listOf("Work", "Exercise", "Read"),
                    ),
                ),
            schedule = CheckpointSchedule.Fixed(LocalTime(8, 30)),
            weekdays = setOf(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
            cue = CheckpointCue.VIBRATE,
            enabled = false,
        )

    /** Builds a window-schedule definition with a single rating question. */
    private fun windowDefinition(): CheckpointDefinition =
        CheckpointDefinition(
            id = "checkpoint-window",
            name = "Afternoon checkpoint",
            questions =
                listOf(
                    CheckpointQuestion.Rating(
                        id = "day",
                        prompt = "How is your day going?",
                        scaleMax = 5,
                        lowLabel = "Rough",
                        highLabel = "Great",
                    ),
                ),
            schedule = CheckpointSchedule.Window(LocalTime(14, 0), LocalTime(16, 0)),
            weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
            cue = CheckpointCue.CHIME,
        )

    /** Builds an interval-schedule definition with a single yes/no question. */
    private fun everyDefinition(): CheckpointDefinition =
        CheckpointDefinition(
            id = "checkpoint-every",
            name = "Focus nudge",
            questions = listOf(CheckpointQuestion.YesNo(id = "on-track", prompt = "Still on track?")),
            schedule =
                CheckpointSchedule.Interval(
                    from = LocalTime(9, 0),
                    until = LocalTime(17, 30),
                    every = 90.minutes,
                ),
            weekdays = setOf(DayOfWeek.SATURDAY),
            cue = CheckpointCue.SILENT,
        )

    /** Builds a resolved history record covering all four answer kinds. */
    private fun resolvedRecord(): HistoryRecord =
        HistoryRecord(
            response =
                CheckpointResponse(
                    id = "Response-1",
                    checkpointId = "Checkpoint-1",
                    checkpointName = "Morning check-in",
                    firedAt = Instant.parse("2026-11-30T02:00:00Z"),
                    status = ResponseStatus.ANSWERED,
                    answers =
                        linkedMapOf(
                            "mood" to Answer.Rating(4),
                            "slept" to Answer.YesNo(true),
                            "plan" to Answer.Choice(1),
                            "note" to Answer.Text("Feeling steady."),
                            "scratch" to Answer.Text("   "),
                        ),
                    resolvedAt = Instant.parse("2026-11-30T02:05:00Z"),
                ),
            prompts =
                mapOf(
                    "mood" to "How is your mood?",
                    "slept" to "Did you sleep well?",
                    "plan" to "What is first?",
                    "note" to "Anything to note?",
                    "scratch" to "Scratch pad?",
                ),
            optionLabels = mapOf("plan" to listOf("Work", "Exercise", "Read")),
            scaleMax = mapOf("mood" to 5),
        )

    @Test
    fun namespacesUseProtocolNames() {
        assertEquals("checkpoints", CheckpointSyncCodec.CHECKPOINTS_NAMESPACE)
        assertEquals("checkpoint_entries", CheckpointSyncCodec.CHECKPOINT_ENTRIES_NAMESPACE)
    }

    @Test
    fun fixedScheduleAndAllQuestionKindsRoundTrip() {
        val original = fixedDefinition()
        val wire = parse(CheckpointSyncCodec.encodeDefinition(original))

        assertEquals(1, wire["schemaVersion"]?.jsonPrimitive?.content?.toInt())
        assertEquals(original.id, wire["id"]?.jsonPrimitive?.content)
        assertEquals("Morning check-in", wire["name"]?.jsonPrimitive?.content)
        assertEquals(false, wire["enabled"]?.jsonPrimitive?.content.toBoolean())
        val trigger = wire["trigger"]!!.jsonObject
        assertEquals("at", trigger["kind"]?.jsonPrimitive?.content)
        assertEquals("08:30", trigger["time"]?.jsonPrimitive?.content)
        assertEquals(
            listOf("monday", "wednesday", "friday"),
            wire["weekdays"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals("vibrate", wire["cue"]?.jsonPrimitive?.content)
        assertNull(wire["deleted"])

        val questions = wire["questions"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("rating", "yes_no", "choice"), questions.map { it["kind"]?.jsonPrimitive?.content })
        assertEquals(5, questions[0]["scaleMax"]?.jsonPrimitive?.content?.toInt())
        assertEquals("Rough", questions[0]["lowLabel"]?.jsonPrimitive?.content)
        assertEquals("Great", questions[0]["highLabel"]?.jsonPrimitive?.content)
        assertEquals(
            listOf("Work", "Exercise", "Read"),
            questions[2]["options"]!!.jsonArray.map { it.jsonPrimitive.content },
        )

        val decoded = CheckpointSyncCodec.decodeDefinition(CheckpointSyncCodec.encodeDefinition(original))
        assertFalse(decoded.deleted)
        assertNull(decoded.unsupportedTriggerKind)
        assertEquals(original, decoded.definition)
    }

    @Test
    fun textQuestionRoundTrips() {
        val original =
            windowDefinition().copy(
                questions = listOf(CheckpointQuestion.Text(id = "note", prompt = "Anything to note?")),
            )
        val wire = parse(CheckpointSyncCodec.encodeDefinition(original))
        assertEquals(
            "text",
            wire["questions"]!!
                .jsonArray[0]
                .jsonObject["kind"]
                ?.jsonPrimitive
                ?.content,
        )
        val decoded = CheckpointSyncCodec.decodeDefinition(CheckpointSyncCodec.encodeDefinition(original))
        assertEquals(original, decoded.definition)
    }

    @Test
    fun windowScheduleRoundTrips() {
        val original = windowDefinition()
        val trigger = parse(CheckpointSyncCodec.encodeDefinition(original))["trigger"]!!.jsonObject
        assertEquals("window", trigger["kind"]?.jsonPrimitive?.content)
        assertEquals("14:00", trigger["start"]?.jsonPrimitive?.content)
        assertEquals("16:00", trigger["end"]?.jsonPrimitive?.content)
        val decoded = CheckpointSyncCodec.decodeDefinition(CheckpointSyncCodec.encodeDefinition(original))
        assertEquals(original, decoded.definition)
    }

    @Test
    fun everyScheduleRoundTrips() {
        val original = everyDefinition()
        val trigger = parse(CheckpointSyncCodec.encodeDefinition(original))["trigger"]!!.jsonObject
        assertEquals("every", trigger["kind"]?.jsonPrimitive?.content)
        assertEquals("09:00", trigger["from"]?.jsonPrimitive?.content)
        assertEquals("17:30", trigger["until"]?.jsonPrimitive?.content)
        assertEquals(90, trigger["everyMinutes"]?.jsonPrimitive?.content?.toInt())
        assertEquals("silent", parse(CheckpointSyncCodec.encodeDefinition(original))["cue"]?.jsonPrimitive?.content)
        val decoded = CheckpointSyncCodec.decodeDefinition(CheckpointSyncCodec.encodeDefinition(original))
        assertEquals(original, decoded.definition)
    }

    @Test
    fun definitionIdIsLowercasedOnTheWire() {
        val wire = parse(CheckpointSyncCodec.encodeDefinition(windowDefinition().copy(id = "CHECKPOINT-Window")))
        assertEquals("checkpoint-window", wire["id"]?.jsonPrimitive?.content)
    }

    @Test
    fun deletedFlagEncodesAsTombstoneAndDecodesBack() {
        val original = windowDefinition()
        val wire = parse(CheckpointSyncCodec.encodeDefinition(original, deleted = true))
        assertEquals(true, wire["deleted"]?.jsonPrimitive?.content.toBoolean())

        val decoded =
            CheckpointSyncCodec.decodeDefinition(CheckpointSyncCodec.encodeDefinition(original, deleted = true))
        assertTrue(decoded.deleted)
        assertNull(decoded.unsupportedTriggerKind)
        assertEquals(original, decoded.definition)
    }

    @Test
    fun sparseTombstoneDecodesToNullDefinitionWithDeletedFlag() {
        val decoded =
            CheckpointSyncCodec.decodeDefinition(
                """{"schemaVersion":1,"id":"checkpoint-gone","deleted":true}""",
            )
        assertTrue(decoded.deleted)
        assertNull(decoded.definition)
        assertNull(decoded.unsupportedTriggerKind)
    }

    @Test
    fun dayStartTriggerIsSkippedCleanly() {
        val decoded =
            CheckpointSyncCodec.decodeDefinition(
                """
                {"schemaVersion":1,"id":"dawn","name":"Dawn","enabled":true,
                 "trigger":{"kind":"day_start"},
                 "weekdays":["monday"],"questions":[{"kind":"yes_no","id":"up","prompt":"Up?"}],
                 "cue":"chime"}
                """.trimIndent(),
            )
        assertNull(decoded.definition)
        assertEquals("day_start", decoded.unsupportedTriggerKind)
        assertFalse(decoded.deleted)
    }

    @Test
    fun bedtimeTriggerIsSkippedCleanly() {
        val decoded =
            CheckpointSyncCodec.decodeDefinition(
                """
                {"schemaVersion":1,"id":"lights-out","name":"Lights out","enabled":true,
                 "trigger":{"kind":"bedtime"},
                 "weekdays":["sunday"],"questions":[{"kind":"text","id":"note","prompt":"Note?"}],
                 "cue":"silent"}
                """.trimIndent(),
            )
        assertNull(decoded.definition)
        assertEquals("bedtime", decoded.unsupportedTriggerKind)
        assertFalse(decoded.deleted)
    }

    @Test
    fun openResponseDoesNotEncodeAsEntry() {
        val open =
            resolvedRecord().copy(
                response =
                    resolvedRecord().response.copy(
                        status = ResponseStatus.OPEN,
                        resolvedAt = null,
                        answers = emptyMap(),
                    ),
            )
        assertNull(CheckpointEntryCodec.encodeEntry(open, TimeZoneContext.System.get("America/Los_Angeles")))
    }

    @Test
    fun resolvedEntryEncodesLocalDateAndOmitsBlankTextAnswers() {
        val wire =
            parse(
                checkNotNull(
                    CheckpointEntryCodec
                        .encodeEntry(resolvedRecord(), TimeZoneContext.System.get("America/Los_Angeles")),
                ),
            )

        assertEquals(1, wire["schemaVersion"]?.jsonPrimitive?.content?.toInt())
        assertEquals("response-1", wire["id"]?.jsonPrimitive?.content)
        assertEquals("checkpoint-1", wire["checkpointId"]?.jsonPrimitive?.content)
        assertEquals("Morning check-in", wire["checkpointName"]?.jsonPrimitive?.content)
        assertEquals("2026-11-30T02:00:00Z", wire["askedAt"]?.jsonPrimitive?.content)
        // 02:00 UTC is still the previous evening in Los Angeles.
        assertEquals("2026-11-29", wire["askedOn"]?.jsonPrimitive?.content)
        assertEquals("answered", wire["status"]?.jsonPrimitive?.content)
        assertEquals("2026-11-30T02:05:00Z", wire["resolvedAt"]?.jsonPrimitive?.content)

        val answers = wire["answers"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("mood", "slept", "plan", "note"), answers.map { it["questionId"]?.jsonPrimitive?.content })
        assertEquals("rating", answers[0]["kind"]?.jsonPrimitive?.content)
        assertEquals("How is your mood?", answers[0]["prompt"]?.jsonPrimitive?.content)
        assertEquals(4, answers[0]["value"]?.jsonPrimitive?.content?.toInt())
        assertEquals(5, answers[0]["scaleMax"]?.jsonPrimitive?.content?.toInt())
        assertEquals("yes_no", answers[1]["kind"]?.jsonPrimitive?.content)
        assertEquals(true, answers[1]["value"]?.jsonPrimitive?.content.toBoolean())
        assertEquals("choice", answers[2]["kind"]?.jsonPrimitive?.content)
        assertEquals("Exercise", answers[2]["value"]?.jsonPrimitive?.content)
        assertEquals("text", answers[3]["kind"]?.jsonPrimitive?.content)
        assertEquals("Feeling steady.", answers[3]["value"]?.jsonPrimitive?.content)
        assertTrue(answers.none { it["questionId"]?.jsonPrimitive?.content == "scratch" })
    }

    @Test
    fun skippedEntryOmitsResolvedAtAndHasNoAnswers() {
        val skipped =
            HistoryRecord(
                response =
                    CheckpointResponse(
                        id = "skip-1",
                        checkpointId = "checkpoint-1",
                        checkpointName = "Morning check-in",
                        firedAt = Instant.parse("2026-11-30T16:00:00Z"),
                        status = ResponseStatus.SKIPPED,
                        answers = emptyMap(),
                    ),
                prompts = emptyMap(),
            )
        val wire = parse(checkNotNull(CheckpointEntryCodec.encodeEntry(skipped, TimeZoneContext.System.get("UTC"))))
        assertEquals("skipped", wire["status"]?.jsonPrimitive?.content)
        assertEquals("2026-11-30", wire["askedOn"]?.jsonPrimitive?.content)
        assertNull(wire["resolvedAt"])
        assertEquals(0, wire["answers"]!!.jsonArray.size)
        assertNotNull(wire["askedAt"])
    }
}
