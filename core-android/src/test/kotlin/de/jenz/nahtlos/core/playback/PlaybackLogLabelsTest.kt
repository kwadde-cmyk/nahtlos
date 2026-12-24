package de.jenz.nahtlos.core.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackLogLabelsTest {
    @Test
    fun playWhenReadyReasonsAreGerman() {
        assertEquals("Nutzeranfrage", PlaybackLogLabels.playWhenReadyReason(Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST))
        assertEquals("Audiofokus verloren", PlaybackLogLabels.playWhenReadyReason(Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS))
        assertEquals("Audio wird laut (Ausgabe getrennt)", PlaybackLogLabels.playWhenReadyReason(Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY))
        assertEquals("Fernsteuerung", PlaybackLogLabels.playWhenReadyReason(Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE))
        assertEquals("Ende der Folge", PlaybackLogLabels.playWhenReadyReason(Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM))
        assertEquals("Unterdrückung zu lange", PlaybackLogLabels.playWhenReadyReason(Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG))
    }

    @Test
    fun playbackStatesMatchTheOnScreenWords() {
        assertEquals("idle", PlaybackLogLabels.playbackState(Player.STATE_IDLE))
        assertEquals("puffert", PlaybackLogLabels.playbackState(Player.STATE_BUFFERING))
        assertEquals("bereit", PlaybackLogLabels.playbackState(Player.STATE_READY))
        assertEquals("beendet", PlaybackLogLabels.playbackState(Player.STATE_ENDED))
    }

    @Test
    fun episodeChangesAndSessionSourcesStayReadable() {
        assertEquals("automatisch", PlaybackLogLabels.mediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO))
        assertEquals("Sprung", PlaybackLogLabels.mediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_SEEK))
        assertEquals("Playlist geändert", PlaybackLogLabels.mediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED))
        assertEquals("Wiederholung", PlaybackLogLabels.mediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT))
        assertEquals("Benachrichtigung", PlaybackLogLabels.sessionSource("de.jenz.nahtlos", "de.jenz.nahtlos", true))
        assertEquals("App", PlaybackLogLabels.sessionSource("de.jenz.nahtlos", "de.jenz.nahtlos", false))
        assertEquals("Bluetooth", PlaybackLogLabels.sessionSource("com.android.bluetooth", "de.jenz.nahtlos", false))
        assertEquals("Auto", PlaybackLogLabels.sessionSource("com.android.car.media", "de.jenz.nahtlos.automotive", false))
        assertEquals("Pause", PlaybackLogLabels.playerCommand(Player.COMMAND_PLAY_PAUSE, true))
        assertEquals("Play", PlaybackLogLabels.playerCommand(Player.COMMAND_PLAY_PAUSE, false))
        assertEquals("Stop", PlaybackLogLabels.playerCommand(Player.COMMAND_STOP, true))
        assertNull(PlaybackLogLabels.playerCommand(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, true))
    }
}
