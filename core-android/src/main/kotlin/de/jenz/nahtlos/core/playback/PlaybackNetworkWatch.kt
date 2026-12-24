package de.jenz.nahtlos.core.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import de.jenz.nahtlos.core.PlaybackLog
import de.jenz.nahtlos.diagnose.PlaybackLogText

/**
 * Meldet nur die Netzart. Keine SSID, kein Netzname.
 */
class PlaybackNetworkWatch(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(ConnectivityManager::class.java)
    private var lastKind: String? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = publish()

        override fun onLost(network: Network) = publish()

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = publish()
    }

    fun start() {
        publish()
        runCatching { manager?.registerDefaultNetworkCallback(callback) }
    }

    fun stop() {
        runCatching { manager?.unregisterNetworkCallback(callback) }
    }

    private fun publish() {
        val kind = currentKind()
        if (kind == lastKind) return
        lastKind = kind
        PlaybackLog.record("Netz=$kind")
    }

    private fun currentKind(): String {
        val network = manager?.activeNetwork ?: return PlaybackLogText.networkKind(false, false, false, false)
        val caps = manager.getNetworkCapabilities(network)
            ?: return PlaybackLogText.networkKind(false, false, false, false)
        val connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        return PlaybackLogText.networkKind(
            connected = connected,
            wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
            cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
            ethernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
        )
    }
}
