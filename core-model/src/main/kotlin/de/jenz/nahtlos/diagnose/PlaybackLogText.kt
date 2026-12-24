package de.jenz.nahtlos.diagnose

import java.time.Instant

/**
 * Reine Text- und Aufbewahrungsregeln für das Wiedergabe-Protokoll.
 * Keine URLs, keine Netznamen, keine Geheimnisse.
 */
object PlaybackLogText {
    const val RETENTION_HOURS = 24L
    const val MAX_CHARS = 256_000

    fun sourceKind(scheme: String?): String = when (scheme?.lowercase()) {
        "file", "content" -> "lokal"
        "http", "https" -> "Stream"
        else -> "unbekannt"
    }

    fun networkKind(
        connected: Boolean,
        wifi: Boolean,
        cellular: Boolean,
        ethernet: Boolean,
    ): String = when {
        !connected -> "keins"
        wifi -> "WLAN"
        ethernet -> "Ethernet"
        cellular -> "Mobilfunk"
        else -> "keins"
    }

    fun formatPosition(positionMs: Long): String {
        val total = positionMs.coerceAtLeast(0)
        val hours = total / 3_600_000
        val minutes = (total % 3_600_000) / 60_000
        val seconds = (total % 60_000) / 1_000
        val clock = if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
        return "$clock ($total ms)"
    }

    fun formatElapsed(elapsedMs: Long): String {
        val total = elapsedMs.coerceAtLeast(0)
        return if (total < 10_000) {
            "%.1f s".format(total / 1000.0)
        } else {
            "${total / 1000} s"
        }
    }

    /**
     * Behält nur Einträge, deren Start-Zeitstempel nicht vor dem Cutoff liegt.
     * Ein Eintrag beginnt mit einer Zeile, die mit einem ISO-Instant beginnt.
     */
    fun keepRecent(text: String, cutoff: Instant): String {
        if (text.isBlank()) return ""
        val lines = text.lines()
        val result = StringBuilder()
        var current = StringBuilder()
        var entryStart: Instant? = null

        fun flush() {
            if (entryStart != null && !entryStart!!.isBefore(cutoff) && current.isNotEmpty()) {
                result.append(current)
            }
            current = StringBuilder()
            entryStart = null
        }

        for (line in lines) {
            val ts = tryParseTimestamp(line)
            if (ts != null) {
                flush()
                entryStart = ts
            }
            if (current.isNotEmpty() || ts != null) {
                current.append(line).append('\n')
            }
        }
        flush()
        return result.toString()
    }

    fun cap(text: String, maxChars: Int = MAX_CHARS): String {
        if (text.length <= maxChars) return text
        val sliced = text.takeLast(maxChars)
        val newline = sliced.indexOf('\n')
        return if (newline >= 0 && newline < sliced.lastIndex) sliced.substring(newline + 1) else sliced
    }

    fun tryParseTimestamp(line: String): Instant? {
        val space = line.indexOf(' ')
        if (space < 10) return null
        val candidate = line.substring(0, space)
        return try {
            Instant.parse(candidate)
        } catch (_: Exception) {
            null
        }
    }
}
