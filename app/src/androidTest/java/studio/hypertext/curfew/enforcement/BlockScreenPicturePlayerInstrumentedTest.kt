package studio.hypertext.curfew.enforcement

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A blocked video app can drop into picture-in-picture and keep playing over the block screen,
 * which only an accessibility service could close. The block screen takes audio focus so that
 * player pauses. This test stands in for the player: it takes media focus like a playing video,
 * brings the block screen back to the front, and expects to lose focus, which is a player's cue
 * to stop.
 *
 * Android 15 grants audio focus only to an app in the foreground, so the player asks while the
 * block screen is open, and the screen is then recreated to resume over it. The screen closes
 * itself when no work block is running, so the test saves one for its length.
 */
class BlockScreenPicturePlayerInstrumentedTest {
    @Test
    fun opening_the_block_screen_pauses_a_playing_video() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val audio = context.getSystemService(AudioManager::class.java)
        val lost = CountDownLatch(1)
        val player =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                ).setOnAudioFocusChangeListener { change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS) lost.countDown()
                }.build()
        val preferences = EnforcementPreferences(context)
        val block = runningBlock()
        runBlocking { preferences.saveSession(block) }
        try {
            ActivityScenario
                .launch<WorkBlockActivity>(WorkBlockActivity.intent(context, YOUTUBE))
                .use { scenario ->
                    assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audio.requestAudioFocus(player))
                    scenario.recreate()
                    assertTrue(
                        "The video kept audio focus after the block screen resumed",
                        lost.await(FOCUS_TIMEOUT_S, TimeUnit.SECONDS),
                    )
                }
        } finally {
            audio.abandonAudioFocusRequest(player)
            runBlocking { preferences.saveSession(block.copy(state = EnforcementSessionState.CANCELLED_EMERGENCY)) }
        }
    }

    private fun runningBlock(): EnforcementSession {
        val now = System.currentTimeMillis()
        return EnforcementSession(
            sessionId = "pip-test",
            purpose = EnforcementPurpose.PROTECTED_WORK,
            startEpochMs = now,
            elapsedRealtimeStartMs = SystemClock.elapsedRealtime(),
            durationMinutes = BLOCK_MINUTES,
            wallClockExpiryEpochMs = now + BLOCK_MINUTES * 60_000L,
            chosenAppPackages = emptySet(),
            consentRevision = 1,
            state = EnforcementSessionState.ACTIVE,
            label = "Focus",
        )
    }

    private companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val FOCUS_TIMEOUT_S = 5L
        const val BLOCK_MINUTES = 30
    }
}
