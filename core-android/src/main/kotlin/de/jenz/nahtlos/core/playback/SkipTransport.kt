package de.jenz.nahtlos.core.playback

import android.view.KeyEvent
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import java.util.IdentityHashMap

/**
 * Headset, Bluetooth-AVRCP und Lenkrad schicken Next/Previous oder Fast-Forward/Rewind.
 * Beides soll den eingestellten Skip sein, nicht die nächste Mediendatei.
 *
 * AVRCP sendet Next nur, wenn COMMAND_SEEK_TO_NEXT verfügbar ist. Deshalb muss das
 * sowohl in [getAvailableCommands] als auch in [isCommandAvailable] stehen, und
 * spätere [Player.Listener.onAvailableCommandsChanged]-Events dürfen die Befehle
 * nicht wieder streichen. [MediaSession.Callback.onMediaButtonEvent] bleibt unangetastet,
 * damit Media3 die Tasten selbst zustellt.
 */
class SkipTransport(
    private val inner: Player,
    private val skipMs: (forward: Boolean) -> Long,
) : ForwardingPlayer(inner) {
    private val listeners = IdentityHashMap<Player.Listener, Player.Listener>()

    /**
     * Während der automatische Folgenwechsel die nächste Datei lädt, bleibt playWhenReady wahr.
     * Media3 nimmt den Dienst bei [Player.STATE_ENDED] aus dem Vordergrund. Dann friert Android
     * den Prozess nach wenigen Sekunden ein. Solange der Wechsel läuft, gilt der Zustand als Puffern.
     */
    @Volatile
    var holdEndedForAdvance: Boolean = false

    override fun getPlaybackState(): Int = mappedState(super.getPlaybackState())

    /** Media3 erneut den sichtbaren Zustand lesen lassen, nachdem [holdEndedForAdvance] fällt. */
    fun refreshMappedState() {
        val state = playbackState
        listeners.keys.forEach { listener -> listener.onPlaybackStateChanged(state) }
    }

    private fun mappedState(state: Int): Int {
        if (state != Player.STATE_ENDED || !playWhenReady) return state
        if (holdEndedForAdvance || hasNextMediaItem()) return Player.STATE_BUFFERING
        return state
    }

    override fun seekToNext() = skip(forward = true)

    override fun seekToNextMediaItem() = skip(forward = true)

    override fun seekForward() = skip(forward = true)

    override fun seekToPrevious() = skip(forward = false)

    override fun seekToPreviousMediaItem() = skip(forward = false)

    override fun seekBack() = skip(forward = false)

    override fun getSeekForwardIncrement(): Long = skipMs(true).coerceAtLeast(0)

    override fun getSeekBackIncrement(): Long = skipMs(false).coerceAtLeast(0)

    override fun isCommandAvailable(command: Int): Boolean =
        command in transportCommands || super.isCommandAvailable(command)

    override fun getAvailableCommands(): Player.Commands = withTransport(super.getAvailableCommands())

    override fun addListener(listener: Player.Listener) {
        // Kein Kotlin-„by“: das erzeugt keine Weiterleitung für die Default-Methoden
        // von Player.Listener. Dann kommen Play, Pause und der Titel nicht in der
        // MediaSession an und die System-Medienkarte bleibt leer.
        val wrapped = Proxy.newProxyInstance(
            Player.Listener::class.java.classLoader,
            arrayOf(Player.Listener::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "SkipTransportListener"
                "onAvailableCommandsChanged" -> {
                    listener.onAvailableCommandsChanged(withTransport(args!![0] as Player.Commands))
                    null
                }
                "onPlaybackStateChanged" -> {
                    listener.onPlaybackStateChanged(mappedState(args!![0] as Int))
                    null
                }
                else -> if (args == null) method.invoke(listener) else method.invoke(listener, *args)
            }
        } as Player.Listener
        listeners[listener] = wrapped
        super.addListener(wrapped)
    }

    override fun removeListener(listener: Player.Listener) {
        super.removeListener(listeners.remove(listener) ?: listener)
    }

    private fun skip(forward: Boolean) {
        val delta = if (forward) skipMs(true) else -skipMs(false)
        inner.seekTo(skippedPosition(inner.currentPosition, inner.duration, delta))
    }

    companion object {
        val transportCommands: Set<Int> = setOf(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_BACK,
        )

        fun withTransport(commands: Player.Commands): Player.Commands {
            val builder = commands.buildUpon()
            transportCommands.forEach { builder.add(it) }
            return builder.build()
        }

        /** +1 vor, -1 zurück, null wenn die Taste kein Skip ist. */
        fun direction(keyCode: Int): Int? = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD,
            -> 1
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD,
            -> -1
            else -> null
        }

        fun skippedPosition(currentMs: Long, durationMs: Long, deltaMs: Long): Long {
            val target = (currentMs.coerceAtLeast(0) + deltaMs).coerceAtLeast(0)
            return if (durationMs > 0) target.coerceAtMost(durationMs) else target
        }
    }
}
