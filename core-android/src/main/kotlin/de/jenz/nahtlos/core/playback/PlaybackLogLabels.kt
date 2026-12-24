package de.jenz.nahtlos.core.playback

import android.media.AudioDeviceInfo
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

    fun audioDeviceType(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Hörer"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Lautsprecher"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Kabelheadset"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Kabelkopfhörer"
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Line"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
        AudioDeviceInfo.TYPE_DOCK -> "Dock"
        AudioDeviceInfo.TYPE_FM, AudioDeviceInfo.TYPE_FM_TUNER -> "FM"
        AudioDeviceInfo.TYPE_AUX_LINE -> "AUX"
        AudioDeviceInfo.TYPE_HEARING_AID -> "Hörgerät"
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST -> "Bluetooth LE"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "Lautsprecher"
        else -> "unbekannt ($type)"
    }

    fun isLoggedOutput(type: Int, sink: Boolean): Boolean {
        if (!sink) return false
        return when (type) {
            AudioDeviceInfo.TYPE_TELEPHONY,
            AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
            AudioDeviceInfo.TYPE_IP,
            -> false
            else -> true
        }
    }

    fun preferredOutput(types: List<Int>): String {
        val ranked = listOf(
            "Bluetooth LE",
            "Bluetooth",
            "Hörgerät",
            "USB",
            "Kabelheadset",
            "Kabelkopfhörer",
            "HDMI",
            "Dock",
            "AUX",
            "Line",
            "Lautsprecher",
            "Hörer",
        )
        val labels = types.map(::audioDeviceType)
        return ranked.firstOrNull { it in labels } ?: labels.firstOrNull() ?: "unbekannt"
    }
}
