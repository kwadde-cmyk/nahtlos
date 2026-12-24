package de.jenz.nahtlos.core.playback

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import de.jenz.nahtlos.core.PlaybackLog
import de.jenz.nahtlos.diagnose.PlaybackLogText

/**
 * Schreibt Player-Ereignisse ins Wiedergabe-Protokoll.
 * Liest nur mit, greift nicht in playWhenReady oder die Session ein.
 */
class PlaybackProbe(
    private val player: ExoPlayer,
    context: Context? = null,
    private val elapsedRealtime: () -> Long = { SystemClock.elapsedRealtime() },
) : Player.Listener, AnalyticsListener {
    private val app = context?.applicationContext
    private val handler = Handler(player.applicationLooper)

    @Volatile
    private var lastTransitionAt = 0L

    @Volatile
    private var lastSessionLabel: String? = null

    @Volatile
    private var lastSessionAt = 0L

    private var lastAdvanceAt = 0L
    private var lastAdvancePos = 0L
    private var lastUnderrunAt = 0L
    private var underrunsSinceLog = 0
    private var lastVolumeZero = false
    private var ticking = false

    private val tick = object : Runnable {
        override fun run() {
            sampleProgress()
            if (player.playWhenReady) {
                handler.postDelayed(this, PlaybackLogText.HEARTBEAT_MS)
            } else {
                ticking = false
            }
        }
    }

    fun attach() {
        player.addListener(this)
        player.addAnalyticsListener(this)
        if (player.playWhenReady) startTicker()
        if (player.volume == 0f) {
            lastVolumeZero = true
            PlaybackLog.record("Playerlautstärke=0 ${snapshot()}")
        }
    }

    fun detach() {
        stopTicker()
        player.removeAnalyticsListener(this)
        player.removeListener(this)
    }

    fun noteSessionCommand(source: String, action: String) {
        lastSessionLabel = source
        lastSessionAt = elapsedRealtime()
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

    /**
     * Eine Stand-Zeile, solange playWhenReady gilt.
     * Der Ticker ruft das alle [PlaybackLogText.HEARTBEAT_MS] auf.
     */
    fun sampleProgress() {
        if (!player.playWhenReady) return
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) return
        val now = elapsedRealtime()
        val position = player.currentPosition
        if (lastAdvanceAt == 0L) {
            lastAdvanceAt = now
            lastAdvancePos = position
        } else if (PlaybackLogText.positionAdvanced(lastAdvancePos, position)) {
            lastAdvanceAt = now
            lastAdvancePos = position
        }
        val stalledFor = now - lastAdvanceAt
        val stall = stalledFor.takeIf {
            PlaybackLogText.stalled(player.playWhenReady, player.isPlaying, it)
        }
        PlaybackLog.record(PlaybackLogText.heartbeatLine(snapshot(), stall, mediaMuted()))
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        val session = recentSession()
        val sessionPart = if (session != null) " Session=$session" else ""
        PlaybackLog.record(
            "playWhenReady=$playWhenReady Grund=${PlaybackLogLabels.playWhenReadyReason(reason)}$sessionPart ${snapshot()}",
        )
        if (playWhenReady) {
            resetProgress()
            startTicker()
        } else {
            stopTicker()
        }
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
        lastTransitionAt = elapsedRealtime()
        resetProgress()
        val paused = !player.playWhenReady || !player.isPlaying
        val pausePart = if (paused) " pausiert=ja" else " pausiert=nein"
        PlaybackLog.record(
            "Folgenwechsel Grund=${PlaybackLogLabels.mediaItemTransition(reason)}$pausePart ${snapshot(includeSince = false)}",
        )
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        resetProgress()
    }

    override fun onPlayerError(error: PlaybackException) {
        val detail = PlaybackLogText.safeAudioError(error.errorCodeName, error.message)
        PlaybackLog.record("Playerfehler $detail ${snapshot()}")
    }

    override fun onAudioUnderrun(
        eventTime: AnalyticsListener.EventTime,
        bufferSize: Int,
        bufferSizeMs: Long,
        elapsedSinceLastFeedMs: Long,
    ) {
        underrunsSinceLog += 1
        val now = elapsedRealtime()
        if (lastUnderrunAt != 0L && now - lastUnderrunAt < PlaybackLogText.HEARTBEAT_MS) return
        val bufferPart = if (bufferSizeMs == C.TIME_UNSET) "unbekannt" else "$bufferSizeMs ms"
        val repeats = if (underrunsSinceLog > 1) " wiederholt=$underrunsSinceLog" else ""
        PlaybackLog.record(
            "AudioTrack-Underrun Puffer=$bufferSize Byte ($bufferPart) seitSchreiben=${elapsedSinceLastFeedMs} ms$repeats ${snapshot()}",
        )
        lastUnderrunAt = now
        underrunsSinceLog = 0
    }

    override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
        val detail = PlaybackLogText.safeAudioError(audioSinkError.javaClass.simpleName, audioSinkError.message)
        PlaybackLog.record("AudioSink-Fehler $detail ${snapshot()}")
    }

    override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
        val detail = PlaybackLogText.safeAudioError(audioCodecError.javaClass.simpleName, audioCodecError.message)
        PlaybackLog.record("Audio-Decoder-Fehler $detail ${snapshot()}")
    }

    override fun onAudioTrackInitialized(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: AudioSink.AudioTrackConfig,
    ) {
        PlaybackLog.record(
            "AudioTrack bereit Rate=${audioTrackConfig.sampleRate} Puffer=${audioTrackConfig.bufferSize} " +
                "Offload=${if (audioTrackConfig.offload) "ja" else "nein"} ${snapshot()}",
        )
    }

    override fun onAudioPositionAdvancing(
        eventTime: AnalyticsListener.EventTime,
        playoutStartSystemTimeMs: Long,
    ) {
        PlaybackLog.record("Audio läuft ${snapshot()}")
    }

    override fun onVolumeChanged(eventTime: AnalyticsListener.EventTime, volume: Float) {
        val zero = volume == 0f
        if (zero == lastVolumeZero) return
        lastVolumeZero = zero
        PlaybackLog.record("Playerlautstärke=${if (zero) "0" else volume.toString()} ${snapshot()}")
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

    private fun startTicker() {
        if (ticking) return
        ticking = true
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, PlaybackLogText.HEARTBEAT_MS)
    }

    private fun stopTicker() {
        ticking = false
        handler.removeCallbacks(tick)
    }

    private fun resetProgress() {
        lastAdvanceAt = elapsedRealtime()
        lastAdvancePos = player.currentPosition
    }

    private fun mediaMuted(): Boolean {
        val manager = app?.getSystemService(AudioManager::class.java) ?: return false
        return manager.isStreamMute(AudioManager.STREAM_MUSIC) ||
            manager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
    }

    private fun sinceTransition(): String? {
        if (lastTransitionAt == 0L) return null
        return PlaybackLogText.formatElapsed(elapsedRealtime() - lastTransitionAt)
    }

    private fun recentSession(): String? {
        val label = lastSessionLabel ?: return null
        if (elapsedRealtime() - lastSessionAt > 2_500) return null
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
