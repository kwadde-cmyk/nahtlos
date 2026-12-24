package de.jenz.nahtlos.core

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.temporal.ChronoUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackLogTest {
    @Test
    fun keepsADayAndDropsOlderEntriesWithoutTouchingAppLog() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        PlaybackLog.install(context)
        AppLog.install(context)
        PlaybackLog.clear(context)
        AppLog.clear(context)

        val file = context.filesDir.resolve("playback-log.txt")
        val old = Instant.now().minus(25, ChronoUnit.HOURS).toString() + " alt\n"
        val recent = Instant.now().minus(2, ChronoUnit.HOURS).toString() + " neu\n"
        file.writeText(old + recent)

        PlaybackLog.record("playWhenReady=false Grund=Audiofokus verloren")
        AppLog.record("Player", "bleibt fünf Minuten")

        val playback = PlaybackLog.read(context)
        assertNotNull(playback)
        assertFalse(playback!!.contains("alt"))
        assertTrue(playback.contains("neu"))
        assertTrue(playback.contains("Audiofokus verloren"))

        val diagnose = AppLog.read(context)
        assertNotNull(diagnose)
        assertTrue(diagnose!!.contains("bleibt fünf Minuten"))
        assertFalse(diagnose.contains("Audiofokus verloren"))
        assertTrue(context.filesDir.resolve("diagnose.txt").isFile)
    }

    @Test
    fun secretsNeverLandInTheProtocol() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        PlaybackLog.install(context)
        PlaybackLog.clear(context)
        PlaybackLog.record("Start nostr+walletconnect://abc?secret=ffff token=geheim")
        val playback = PlaybackLog.read(context)
        assertNotNull(playback)
        assertFalse(playback!!.contains("nostr+walletconnect"))
        assertFalse(playback.contains("geheim"))
        PlaybackLog.clear(context)
        assertNull(PlaybackLog.read(context))
    }

    @Test
    fun appendKeepsRecentLinesAndCapsTheFile() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        PlaybackLog.install(context)
        PlaybackLog.clear(context)
        repeat(45) { index ->
            PlaybackLog.record("Stand Position=0:${index.toString().padStart(2, '0')} spielt=ja playWhenReady=true")
        }
        val playback = PlaybackLog.read(context)
        assertNotNull(playback)
        assertTrue(playback!!.contains("Stand Position=0:00"))
        assertTrue(playback.contains("Stand Position=0:44"))
        val file = context.filesDir.resolve("playback-log.txt")
        assertTrue(file.length() <= 256_000)
        PlaybackLog.clear(context)
    }
}
