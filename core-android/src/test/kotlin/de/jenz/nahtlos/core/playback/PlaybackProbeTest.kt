package de.jenz.nahtlos.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import de.jenz.nahtlos.core.PlaybackLog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackProbeTest {
    @Test
    fun recordsPlayWhenReadyStateAndEpisodeChangesWithoutChangingThePlayer() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        PlaybackLog.install(context)
        PlaybackLog.clear(context)
        val exo = ExoPlayer.Builder(context).build()
        val probe = PlaybackProbe(exo)
        probe.attach()
        try {
            exo.setMediaItem(MediaItem.Builder().setMediaId("folge-1").setUri("file:///tmp/folge-1.mp3").build())
            exo.playWhenReady = true
            exo.playWhenReady = false
            probe.noteAppPause("PlayerConnection.toggle")
            probe.noteSessionCommand("Benachrichtigung", "Pause")

            val log = PlaybackLog.read(context)
            assertNotNull(log)
            assertTrue(log!!.contains("playWhenReady=true"))
            assertTrue(log.contains("playWhenReady=false"))
            assertTrue(log.contains("Grund=Nutzeranfrage"))
            assertTrue(log.contains("Folgenwechsel"))
            assertTrue(log.contains("Quelle=lokal"))
            assertTrue(log.contains("App pausiert Stelle=PlayerConnection.toggle"))
            assertTrue(log.contains("Session Pause Quelle=Benachrichtigung"))
            assertFalse(log.contains("file:///tmp/folge-1.mp3"))
            assertTrue(exo.playbackState == Player.STATE_IDLE || exo.playbackState == Player.STATE_BUFFERING || exo.currentMediaItem?.mediaId == "folge-1")
            assertFalse(exo.playWhenReady)
        } finally {
            probe.detach()
            exo.release()
            PlaybackLog.clear(context)
        }
    }
}
