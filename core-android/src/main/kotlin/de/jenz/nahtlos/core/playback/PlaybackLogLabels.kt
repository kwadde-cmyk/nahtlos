package de.jenz.nahtlos.core.playback

import androidx.media3.common.Player

/** Deutsche Beschriftungen für Media3-Gründe. Ändert die Wiedergabe nicht. */
object PlaybackLogLabels {
    fun playWhenReadyReason(reason: Int): String = when (reason) {
        Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "Nutzeranfrage"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "Audiofokus verloren"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "Audio wird laut (Ausgabe getrennt)"
        Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "Fernsteuerung"
        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "Ende der Folge"
        Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG -> "Unterdrückung zu lange"
        else -> "unbekannt ($reason)"
    }

    fun playbackState(state: Int): String = when (state) {
        Player.STATE_IDLE -> "idle"
        Player.STATE_BUFFERING -> "puffert"
        Player.STATE_READY -> "bereit"
        Player.STATE_ENDED -> "beendet"
        else -> "unbekannt ($state)"
    }

    fun mediaItemTransition(reason: Int): String = when (reason) {
        Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "Wiederholung"
        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "automatisch"
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "Sprung"
        Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "Playlist geändert"
        else -> "unbekannt ($reason)"
    }

    fun suppression(reason: Int): String = when (reason) {
        Player.PLAYBACK_SUPPRESSION_REASON_NONE -> "keine"
        Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS -> "vorübergehender Audiofokus-Verlust"
        2 -> "ungeeignete Audioausgabe" // Media3: UNSUITABLE_AUDIO_ROUTE, später OUTPUT
        Player.PLAYBACK_SUPPRESSION_REASON_UNSUITABLE_AUDIO_OUTPUT -> "ungeeigneter Audioausgang"
        else -> "unbekannt ($reason)"
    }

    fun sessionSource(
        packageName: String,
        ownPackage: String,
        notification: Boolean,
    ): String {
        if (notification) return "Benachrichtigung"
        if (ownPackage.isNotBlank() && packageName == ownPackage) return "App"
        val folded = packageName.lowercase()
        if ("bluetooth" in folded) return "Bluetooth"
        if (packageName == "com.google.android.projection.gearhead") return "Android Auto"
        if (packageName == "com.android.car.media" ||
            packageName == "com.android.car.carlauncher" ||
            folded.startsWith("com.android.car")
        ) {
            return "Auto"
        }
        if (packageName == "com.android.systemui") return "System"
        return packageName.ifBlank { "unbekannt" }
    }

    fun playerCommand(command: Int, playWhenReady: Boolean): String? = when (command) {
        Player.COMMAND_PLAY_PAUSE -> if (playWhenReady) "Pause" else "Play"
        Player.COMMAND_STOP -> "Stop"
        else -> null
    }
}
