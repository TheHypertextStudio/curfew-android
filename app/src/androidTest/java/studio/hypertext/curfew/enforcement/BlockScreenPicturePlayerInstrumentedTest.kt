package studio.hypertext.curfew.enforcement

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A blocked video app can drop into picture-in-picture and keep playing over the block screen,
 * which only an accessibility service could close. The block screen takes audio focus so that
 * player pauses. This test stands in for the player: it holds media focus like a playing video,
 * opens the block screen over YouTube, and expects to lose focus, which is a player's cue to stop.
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
        assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audio.requestAudioFocus(player))
        try {
            ActivityScenario
                .launch<WorkBlockActivity>(WorkBlockActivity.intent(context, YOUTUBE))
                .use {
                    assertTrue(
                        "The video kept audio focus after the block screen opened",
                        lost.await(FOCUS_TIMEOUT_S, TimeUnit.SECONDS),
                    )
                }
        } finally {
            audio.abandonAudioFocusRequest(player)
        }
    }

    private companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val FOCUS_TIMEOUT_S = 5L
    }
}
