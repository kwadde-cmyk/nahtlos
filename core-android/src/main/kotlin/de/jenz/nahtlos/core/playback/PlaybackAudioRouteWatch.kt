package de.jenz.nahtlos.core.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import de.jenz.nahtlos.core.PlaybackLog
import de.jenz.nahtlos.diagnose.PlaybackLogText

/**
 * Meldet Wechsel der Audio-Ausgabe. Nur Typ und kurzer Name, keine Adressen.
 */
class PlaybackAudioRouteWatch(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var lastRoute: String? = null

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            addedDevices.filter { PlaybackLogLabels.isLoggedOutput(it.type, it.isSink) }.forEach { device ->
                PlaybackLog.record(
                    PlaybackLogText.audioRouteLine(
                        change = "verbunden",
                        kind = PlaybackLogLabels.audioDeviceType(device.type),
                        name = device.productName?.toString(),
                    ),
                )
            }
            publishRoute()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            removedDevices.filter { PlaybackLogLabels.isLoggedOutput(it.type, it.isSink) }.forEach { device ->
                PlaybackLog.record(
                    PlaybackLogText.audioRouteLine(
                        change = "getrennt",
                        kind = PlaybackLogLabels.audioDeviceType(device.type),
                        name = device.productName?.toString(),
                    ),
                )
            }
            publishRoute()
        }
    }

    fun start() {
        publishRoute()
        runCatching { manager?.registerAudioDeviceCallback(callback, handler) }
    }

    fun stop() {
        runCatching { manager?.unregisterAudioDeviceCallback(callback) }
    }

    private fun publishRoute() {
        val outputs = manager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            .filter { PlaybackLogLabels.isLoggedOutput(it.type, it.isSink) }
        val route = PlaybackLogLabels.preferredOutput(outputs.map { it.type })
        if (route == lastRoute) return
        lastRoute = route
        val named = outputs.firstOrNull { PlaybackLogLabels.audioDeviceType(it.type) == route }
        PlaybackLog.record(
            PlaybackLogText.audioRouteLine(
                change = "aktiv",
                kind = route,
                name = named?.productName?.toString(),
            ),
        )
    }
}
