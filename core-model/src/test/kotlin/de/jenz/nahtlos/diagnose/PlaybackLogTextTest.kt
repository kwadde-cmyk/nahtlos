package de.jenz.nahtlos.diagnose

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackLogTextTest {
    @Test
    fun localAndStreamSchemesStayReadableWithoutUrls() {
        assertEquals("lokal", PlaybackLogText.sourceKind("file"))
        assertEquals("lokal", PlaybackLogText.sourceKind("CONTENT"))
        assertEquals("Stream", PlaybackLogText.sourceKind("https"))
        assertEquals("Stream", PlaybackLogText.sourceKind("http"))
        assertEquals("unbekannt", PlaybackLogText.sourceKind(null))
        assertEquals("unbekannt", PlaybackLogText.sourceKind("android.resource"))
    }

    @Test
    fun networkKindNeverIncludesNames() {
        assertEquals("keins", PlaybackLogText.networkKind(false, true, false, false))
        assertEquals("WLAN", PlaybackLogText.networkKind(true, true, true, false))
        assertEquals("Ethernet", PlaybackLogText.networkKind(true, false, true, true))
        assertEquals("Mobilfunk", PlaybackLogText.networkKind(true, false, true, false))
        assertEquals("keins", PlaybackLogText.networkKind(true, false, false, false))
    }

    @Test
    fun retentionDropsEntriesOlderThanADay() {
        val cutoff = Instant.parse("2026-12-24T12:00:00Z")
        val text = """
            2026-12-23T11:00:00Z alt
            2026-12-24T11:30:00Z neu
            Fortsetzung
            2026-12-24T12:00:00Z jetzt
        """.trimIndent() + "\n"
        val kept = PlaybackLogText.keepRecent(text, cutoff.minusSeconds(24 * 3600))
        assertFalse(kept.contains("alt"))
        assertTrue(kept.contains("neu"))
        assertTrue(kept.contains("Fortsetzung"))
        assertTrue(kept.contains("jetzt"))
    }

    @Test
    fun secretsAreRemovedFromAProtocolLine() {
        val clean = DiagnoseText.scrub(
            "Folge startet nostr+walletconnect://abc?secret=ffff token=geheim nsec1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqq",
        )
        assertFalse(clean.contains("nostr+walletconnect"))
        assertFalse(clean.contains("geheim"))
        assertFalse(clean.contains("nsec1"))
    }

    @Test
    fun elapsedTimeAfterAnEpisodeChangeIsReadable() {
        assertEquals("9.8 s", PlaybackLogText.formatElapsed(9_800))
        assertEquals("20 s", PlaybackLogText.formatElapsed(20_000))
        assertEquals("1:05 (65000 ms)", PlaybackLogText.formatPosition(65_000))
    }

    @Test
    fun stallIsMarkedWhenPositionDoesNotAdvance() {
        assertTrue(PlaybackLogText.positionAdvanced(1_000, 2_000))
        assertTrue(PlaybackLogText.positionAdvanced(20_000, 5_000))
        assertFalse(PlaybackLogText.positionAdvanced(10_000, 10_200))
        assertFalse(PlaybackLogText.stalled(playWhenReady = true, isPlaying = true, stalledForMs = 5_000))
        assertTrue(PlaybackLogText.stalled(playWhenReady = true, isPlaying = true, stalledForMs = 10_000))
        assertTrue(PlaybackLogText.stalled(playWhenReady = true, isPlaying = false, stalledForMs = 10_000))
        assertFalse(PlaybackLogText.stalled(playWhenReady = false, isPlaying = false, stalledForMs = 10_000))
        val moving = PlaybackLogText.heartbeatLine("Position=0:20 spielt=ja playWhenReady=true", null, muted = false)
        assertEquals("Stand Position=0:20 spielt=ja playWhenReady=true", moving)
        val stalled = PlaybackLogText.heartbeatLine("Position=0:20 spielt=ja playWhenReady=true", 10_000, muted = true)
        assertEquals("Stand Position=0:20 spielt=ja playWhenReady=true Stillstand=10 s stumm=ja", stalled)
    }

    @Test
    fun audioRouteKeepsShortNamesAndDropsAddresses() {
        assertEquals("BT-01", PlaybackLogText.shortDeviceName("BT-01"))
        assertEquals(null, PlaybackLogText.shortDeviceName("AA:BB:CC:DD:EE:FF"))
        assertEquals(null, PlaybackLogText.shortDeviceName("  "))
        assertEquals(
            "Audioausgabe verbunden Typ=Bluetooth Name=BT-01",
            PlaybackLogText.audioRouteLine("verbunden", "Bluetooth", "BT-01"),
        )
        assertEquals(
            "Audioausgabe getrennt Typ=Bluetooth",
            PlaybackLogText.audioRouteLine("getrennt", "Bluetooth", "11:22:33:44:55:66"),
        )
        val error = PlaybackLogText.safeAudioError(
            "WriteException",
            "failed https://cdn.example/folge.mp3 AA:BB:CC:DD:EE:FF",
        )
        assertFalse(error.contains("https://"))
        assertFalse(error.contains("AA:BB:CC"))
        assertTrue(error.contains("WriteException"))
    }
}
