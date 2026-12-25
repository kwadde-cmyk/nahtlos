package de.jenz.nahtlos.core

import android.content.Context
import de.jenz.nahtlos.diagnose.DiagnoseText
import de.jenz.nahtlos.diagnose.PlaybackLogText
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Wiedergabe-Protokoll der letzten 24 Stunden im app-privaten Speicher.
 * Getrennt von [AppLog], das nur 5 Minuten behält. Geht nicht an den Server.
 *
 * Neue Zeilen werden angehängt. Aufräumen, Wiederholungen und das Zeilenlimit
 * laufen nur gelegentlich, damit periodische Stand-Zeilen die Wiedergabe nicht belasten.
 */
object PlaybackLog {
    private const val FILE_NAME = "playback-log.txt"

    @Volatile
    private var app: Context? = null

    private var writesSinceCompact = 0

    fun install(context: Context) {
        app = context.applicationContext
    }

    fun record(message: String) {
        val context = app ?: return
        val line = Instant.now().toString() + " " + message.trim() + "\n"
        val safe = DiagnoseText.scrub(line).let { if (it.endsWith("\n")) it else "$it\n" }
        synchronized(this) {
            val file = context.filesDir.resolve(FILE_NAME)
            file.appendText(safe)
            writesSinceCompact += 1
            if (file.length() > PlaybackLogText.MAX_CHARS ||
                writesSinceCompact >= PlaybackLogText.COMPACT_EVERY_WRITES
            ) {
                compact(file)
            }
        }
    }

    fun read(context: Context): String? {
        val file = context.applicationContext.filesDir.resolve(FILE_NAME)
        if (!file.isFile || file.length() == 0L) return null
        val cutoff = Instant.now().minus(PlaybackLogText.RETENTION_HOURS, ChronoUnit.HOURS)
        val kept = PlaybackLogText.keepRecent(file.readText(), cutoff)
        if (kept.isBlank()) return null
        return kept.lineSequence()
            .joinToString("\n") { DiagnoseText.scrub(it) }
            .let(PlaybackLogText::compact)
            .ifBlank { null }
    }

    fun clear(context: Context) {
        synchronized(this) {
            writesSinceCompact = 0
            context.applicationContext.filesDir.resolve(FILE_NAME).delete()
        }
    }

    private fun compact(file: java.io.File) {
        val previous = if (file.isFile) file.readText() else ""
        val cutoff = Instant.now().minus(PlaybackLogText.RETENTION_HOURS, ChronoUnit.HOURS)
        val kept = PlaybackLogText.keepRecent(previous, cutoff)
        file.writeText(PlaybackLogText.compact(kept))
        writesSinceCompact = 0
    }
}
