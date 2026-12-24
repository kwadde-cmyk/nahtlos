package de.jenz.nahtlos.core.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import de.jenz.nahtlos.core.PlaybackLog
import de.jenz.nahtlos.diagnose.PlaybackLogText

/**
 * Schreibt Player-Ereignisse ins Wiedergabe-Protokoll.
 * Liest nur mit, greift nicht in playWhenReady oder die Session ein.
 */
class PlaybackProbe(
    private val player: Player,
) : Player.Listener {
    @Volatile
    private var lastTransitionAt = 0L

    @Volatile
    private var lastSessionLabel: String? = null

    @Volatile
    private var lastSessionAt = 0L

    fun attach() {
        player.addListener(this)
    }

    fun detach() {
        player.removeListener(this)
    }

    fun noteSessionCommand(source: String, action: String) {
        lastSessionLabel = source
        lastSessionAt = SystemClock.elapsedRealtime()
        PlaybackLog.record("Session $action Quelle=$source ${snapshot()}")
    }

    fun noteAppPause(site: String) {
        PlaybackLog.record("App pausiert Stelle=$site ${snapshot()}")
    }

    fun noteAppStop(site: String) {
        PlaybackLog.record("App stoppt Stelle=$site ${snapshot()}")
    }

    fun noteAppPlayWhenReadyFalse(site: String) {
        PlaybackLog.record("App setzt playWhenReady=false Stelle=$site ${snapshot()}")
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        val session = recentSession()
        val sessionPart = if (session != null) " Session=$session" else ""
        PlaybackLog.record(
            "playWhenReady=$playWhenReady Grund=${PlaybackLogLabels.playWhenReadyReason(reason)}$sessionPart ${snapshot()}",
        )
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        PlaybackLog.record("Zustand=${PlaybackLogLabels.playbackState(playbackState)} ${snapshot()}")
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        val suppressed = PlaybackLogLabels.suppression(player.playbackSuppressionReason)
        PlaybackLog.record("spielt=${if (isPlaying) "ja" else "nein"} Unterdrückung=$suppressed ${snapshot()}")
    }

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        PlaybackLog.record(
            "Unterdrückung=${PlaybackLogLabels.suppression(playbackSuppressionReason)} ${snapshot()}",
        )
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        lastTransitionAt = SystemClock.elapsedRealtime()
        val paused = !player.playWhenReady || !player.isPlaying
        val pausePart = if (paused) " pausiert=ja" else " pausiert=nein"
        PlaybackLog.record(
            "Folgenwechsel Grund=${PlaybackLogLabels.mediaItemTransition(reason)}$pausePart ${snapshot(includeSince = false)}",
        )
    }

    fun snapshot(includeSince: Boolean = true): String {
        val uri = player.currentMediaItem?.localConfiguration?.uri
        val source = PlaybackLogText.sourceKind(uri?.scheme)
        val key = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: "-"
        val since = if (includeSince) sinceTransition()?.let { " seitFolgenwechsel=$it" }.orEmpty() else ""
        return "Position=${PlaybackLogText.formatPosition(player.currentPosition)} " +
            "Zustand=${PlaybackLogLabels.playbackState(player.playbackState)} " +
            "spielt=${if (player.isPlaying) "ja" else "nein"} " +
            "playWhenReady=${player.playWhenReady} " +
            "Quelle=$source Folge=$key$since"
    }

    private fun sinceTransition(): String? {
        if (lastTransitionAt == 0L) return null
        return PlaybackLogText.formatElapsed(SystemClock.elapsedRealtime() - lastTransitionAt)
    }

    private fun recentSession(): String? {
        val label = lastSessionLabel ?: return null
        if (SystemClock.elapsedRealtime() - lastSessionAt > 2_500) return null
        return label
    }

    companion object {
        fun snapshotOf(player: Player): String {
            val uri = player.currentMediaItem?.localConfiguration?.uri
            val source = PlaybackLogText.sourceKind(uri?.scheme)
            val key = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: "-"
            return "Position=${PlaybackLogText.formatPosition(player.currentPosition)} " +
                "Zustand=${PlaybackLogLabels.playbackState(player.playbackState)} " +
                "spielt=${if (player.isPlaying) "ja" else "nein"} " +
                "playWhenReady=${player.playWhenReady} " +
                "Quelle=$source Folge=$key"
        }
    }
}
