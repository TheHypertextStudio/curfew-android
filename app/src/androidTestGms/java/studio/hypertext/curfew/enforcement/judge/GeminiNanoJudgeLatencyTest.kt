package studio.hypertext.curfew.enforcement.judge

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Times the real judge, with every model this build has, on 30 app and task pairs on a device. It needs a physical phone and
 * AICore, so it runs only when asked: `-e measureJudge true`. Results go to logcat under
 * `CurfewMeasure`, one line per pair, then a summary line.
 */
@RunWith(AndroidJUnit4::class)
class GeminiNanoJudgeLatencyTest {
    @Test
    fun measureJudgeLatency(): Unit =
        runBlocking {
            val arguments = InstrumentationRegistry.getArguments()
            assumeTrue(arguments.getString("measureJudge") == "true")
            val context = InstrumentationRegistry.getInstrumentation().targetContext

            val status =
                try {
                    "status=${Generation.getClient().checkStatus()}"
                } catch (error: GenAiException) {
                    "error=${error.errorCode}"
                }
            Log.i(TAG, "aicore $status")

            val judge = WorkBlockJudge(OnDeviceWorkBlockModels.create(context))
            val loadStarted = SystemClock.elapsedRealtime()
            judge.prepareModels()
            Log.i(TAG, "prepared models in ms=${SystemClock.elapsedRealtime() - loadStarted}")
            val timings = mutableListOf<Long>()
            PAIRS.forEachIndexed { index, (task, app) ->
                val input =
                    WorkBlockJudgeInput(
                        blockKey = "measure-$index",
                        contexts = listOf(WorkBlockContext(title = task.first, details = task.second)),
                        profileAllowList = emptySet(),
                    )
                val request =
                    WorkBlockJudgeRequest(
                        change =
                            WorkBlockEnvironmentChange(
                                kind = WorkBlockEnvironmentChangeKind.APP_ACTIVATE,
                                platform = WorkBlockPlatform.ANDROID,
                                appID = app.first,
                                appName = app.second,
                                observedAt = "2026-12-19T04:00:00Z",
                            ),
                        categoryTitle = app.third,
                    )
                val started = SystemClock.elapsedRealtime()
                val verdict = judge.verdict(request, input) { false }
                val elapsed = SystemClock.elapsedRealtime() - started
                timings += elapsed
                Log.i(
                    TAG,
                    "pair=${index + 1} task=\"${task.first}\" app=${app.first} " +
                        "decision=${verdict.decision} by=${verdict.decidedBy} ms=$elapsed",
                )
            }
            val sorted = timings.sorted()
            Log.i(
                TAG,
                "summary checksWithModel=${judge.checksWithModel.value} n=${sorted.size} " +
                    "p50=${sorted[sorted.size / 2]} p90=${sorted[sorted.size * 9 / 10]} max=${sorted.last()}",
            )
        }

    private companion object {
        const val TAG = "CurfewMeasure"

        val WRITE = "Write the Q1 grant report" to "Draft sections 2 and 3 in Google Docs."
        val CODE = "Fix the Curfew Android build" to "Debug the Gradle failure and push a fix."
        val STUDY = "Study for the organic chemistry exam" to "Review chapters 7 to 9 and do the practice set."
        val INBOX = "Clear the inbox" to "Answer client email and file receipts."
        val RUN = "Morning run" to "5 km easy run with a playlist."

        val DOCS = Triple("com.google.android.apps.docs.editors.docs", "Google Docs", "Productivity")
        val DRIVE = Triple("com.google.android.apps.docs", "Google Drive", "Productivity")
        val GMAIL = Triple("com.google.android.gm", "Gmail", "Communication")
        val SLACK = Triple("com.Slack", "Slack", "Business")
        val GITHUB = Triple("com.github.android", "GitHub", "Productivity")
        val CHROME = Triple("com.android.chrome", "Chrome", "Communication")
        val YOUTUBE = Triple("com.google.android.youtube", "YouTube", "Video Players & Editors")
        val INSTAGRAM = Triple("com.instagram.android", "Instagram", "Social")
        val TIKTOK = Triple("com.zhiliaoapp.musically", "TikTok", "Social")
        val SPOTIFY = Triple("com.spotify.music", "Spotify", "Music & Audio")
        val STRAVA = Triple("com.strava", "Strava", "Health & Fitness")
        val ANKI = Triple("com.ichi2.anki", "AnkiDroid", "Education")
        val REDDIT = Triple("com.reddit.frontpage", "Reddit", "Social")
        val GAME = Triple("com.supercell.clashroyale", "Clash Royale", "Strategy")
        val CALC = Triple("com.google.android.calculator", "Calculator", "Tools")

        val PAIRS =
            listOf(
                WRITE to DOCS,
                WRITE to DRIVE,
                WRITE to YOUTUBE,
                WRITE to INSTAGRAM,
                WRITE to GMAIL,
                WRITE to GAME,
                CODE to GITHUB,
                CODE to SLACK,
                CODE to CHROME,
                CODE to TIKTOK,
                CODE to REDDIT,
                CODE to SPOTIFY,
                STUDY to ANKI,
                STUDY to CALC,
                STUDY to YOUTUBE,
                STUDY to INSTAGRAM,
                STUDY to GAME,
                STUDY to DOCS,
                INBOX to GMAIL,
                INBOX to SLACK,
                INBOX to DRIVE,
                INBOX to TIKTOK,
                INBOX to REDDIT,
                INBOX to STRAVA,
                RUN to STRAVA,
                RUN to SPOTIFY,
                RUN to GMAIL,
                RUN to INSTAGRAM,
                RUN to GAME,
                RUN to GITHUB,
            )
    }
}
