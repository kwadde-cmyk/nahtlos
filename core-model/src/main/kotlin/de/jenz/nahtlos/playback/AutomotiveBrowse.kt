package de.jenz.nahtlos.playback

/**
 * AAOS-Wurzel des Medienbaums.
 * Mit Server bleibt der bisherige Aufbau (aktuelle Folge plus Bibliothek).
 * Ohne Server kommen direkt Playlist, Weitermachen und Abonnements.
 */
object AutomotiveBrowse {
    const val EMPTY_WITHOUT_SERVER =
        "Noch keine Abos. Am Telefon unter Mehr → Ans Auto senden übertragen."

    fun usesLocalFolders(serverConfigured: Boolean): Boolean = !serverConfigured
}
