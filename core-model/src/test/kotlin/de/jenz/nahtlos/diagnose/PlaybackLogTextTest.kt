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
}
