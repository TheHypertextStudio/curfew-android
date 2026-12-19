package studio.hypertext.curfew.enforcement.judge

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

/** Tests the floor model's verified install and how its judge loads, answers and fails. */
class FloorWorkBlockModelJudgeTest {
    @get:Rule val folder = TemporaryFolder()

    private val input =
        WorkBlockJudgeInput(
            blockKey = "block-1",
            contexts = listOf(WorkBlockContext(title = "Write the grant report")),
            profileAllowList = emptySet(),
        )

    private val request =
        WorkBlockJudgeRequest(
            WorkBlockEnvironmentChange(
                kind = WorkBlockEnvironmentChangeKind.APP_ACTIVATE,
                platform = WorkBlockPlatform.ANDROID,
                appID = "com.instagram.android",
                appName = "Instagram",
                observedAt = "2026-12-19T04:00:00Z",
            ),
        )

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun aVerifiedDownloadReachesItsPath() {
        val bytes = "gguf".repeat(100).toByteArray()
        val target = File(folder.root, "models/model.gguf")

        assertTrue(installVerified(bytes.inputStream(), target, bytes.size.toLong(), sha256(bytes)))
        assertEquals(bytes.toList(), target.readBytes().toList())
        assertFalse(File(target.parentFile, "model.gguf.part").exists())
    }

    @Test
    fun aWrongOrShortDownloadNeverReachesItsPath() {
        val bytes = "gguf".repeat(100).toByteArray()
        val target = File(folder.root, "models/model.gguf")

        assertFalse(installVerified(bytes.inputStream(), target, bytes.size.toLong(), sha256("other".toByteArray())))
        assertFalse(installVerified(bytes.copyOf(10).inputStream(), target, bytes.size.toLong(), sha256(bytes)))
        assertFalse(installVerified((bytes + bytes).inputStream(), target, bytes.size.toLong(), sha256(bytes)))
        assertFalse(target.exists())
        assertFalse(File(target.parentFile, "model.gguf.part").exists())
    }

    @Test
    fun withoutTheFileTheJudgeAsksForItAndIsNotReady() =
        runBlocking {
            var downloads = 0
            val judge =
                FloorWorkBlockModelJudge(installed = { null }, requestDownload = { downloads++ }, open = { null })

            judge.prepare()

            assertFalse(judge.isReady())
            assertEquals(1, downloads)
        }

    @Test
    fun theFirstReadinessCheckStartsTheLoadWithoutWaitingForIt() =
        runBlocking {
            val file = folder.newFile("model.gguf")
            var opens = 0
            val judge =
                FloorWorkBlockModelJudge(
                    installed = { file },
                    requestDownload = {},
                    open = {
                        opens++
                        Thread.sleep(200)
                        FloorModelSession { 0.1f }
                    },
                )

            assertFalse(withTimeout(100) { judge.isReady() })
            while (!judge.isReady()) delay(10)

            assertEquals(1, opens)
            assertEquals(WorkBlockDecision.BLOCK, judge.judge(request, input).decision)
        }

    @Test
    fun aModelThatAnswersNothingIsAnErrorSoTheJudgeBlocks() =
        runBlocking {
            val file = folder.newFile("model.gguf")
            val judge =
                FloorWorkBlockModelJudge(
                    installed = { file },
                    requestDownload = {},
                    open = { FloorModelSession { null } },
                )
            judge.prepare()

            val verdict = WorkBlockJudge(listOf(judge)).verdict(request, input) { false }

            assertEquals(WorkBlockDecision.BLOCK, verdict.decision)
            assertEquals(WorkBlockDecidedBy.FAIL_CLOSED, verdict.decidedBy)
        }

    @Test
    fun anAppOpensOnlyWhenTheModelIsSureEnough() =
        runBlocking {
            val file = folder.newFile("model.gguf")
            var score = 0f
            val judge =
                FloorWorkBlockModelJudge(
                    installed = { file },
                    requestDownload = {},
                    open = { FloorModelSession { score } },
                )
            judge.prepare()

            score = FloorWorkBlockModelJudge.ALLOW_THRESHOLD - 0.01f
            assertEquals(WorkBlockDecision.BLOCK, judge.judge(request, input).decision)
            score = FloorWorkBlockModelJudge.ALLOW_THRESHOLD
            assertEquals(WorkBlockDecision.ALLOW, judge.judge(request, input).decision)
        }

    @Test
    fun aFileLlamaCannotLoadTurnsTheModelOff() =
        runBlocking {
            val file = folder.newFile("model.gguf")
            var opens = 0
            val judge =
                FloorWorkBlockModelJudge(
                    installed = { file },
                    requestDownload = {},
                    open = {
                        opens++
                        null
                    },
                )

            judge.prepare()

            assertFalse(judge.isReady())
            assertFalse(judge.isReady())
            assertEquals(1, opens)
        }
}
