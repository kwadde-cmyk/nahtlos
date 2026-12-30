package de.jenz.nahtlos.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutomotiveBrowseTest {
    @Test
    fun withoutServerTheRootShowsTheLocalFolders() {
        assertTrue(AutomotiveBrowse.usesLocalFolders(serverConfigured = false))
        assertEquals(
            "Noch keine Abos. Am Telefon unter Mehr → Ans Auto senden übertragen.",
            AutomotiveBrowse.EMPTY_WITHOUT_SERVER,
        )
    }

    @Test
    fun withServerThePairedRootStaysUnchanged() {
        assertFalse(AutomotiveBrowse.usesLocalFolders(serverConfigured = true))
    }
}
