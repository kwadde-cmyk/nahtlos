package de.jenz.nahtlos.diagnose

import java.time.Instant

/**
 * Reine Text- und Aufbewahrungsregeln für das Wiedergabe-Protokoll.
 * Keine URLs, keine Netznamen, keine Geheimnisse.
 */
object PlaybackLogText {
    const val RETENTION_HOURS = 24L
    const val MAX_CHARS = 48_000
    const val MAX_LINES = 450
    const val HEARTBEAT_MS = 5_000L
    const val STALL_AFTER_MS = 8_000L
    const val MIN_ADVANCE_MS = 750L
    const val COMPACT_EVERY_WRITES = 40

    private val macAddress = Regex("(?i)\\b(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}\\b")
    private val url = Regex("(?i)\\b(?:https?|file|content)://\\S+")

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
     * true, wenn die Position vorangekommen ist oder klar zurückgesprungen wurde.
     * Ein Sprung setzt die Stillstandsuhr zurück.
     */
    fun positionAdvanced(
        previousMs: Long,
        currentMs: Long,
        minAdvanceMs: Long = MIN_ADVANCE_MS,
    ): Boolean {
        if (currentMs + 1_000 < previousMs) return true
        return currentMs - previousMs >= minAdvanceMs
    }

    fun stalled(playWhenReady: Boolean, isPlaying: Boolean, stalledForMs: Long): Boolean {
        if (!playWhenReady && !isPlaying) return false
        return stalledForMs >= STALL_AFTER_MS
    }

    fun heartbeatLine(snapshot: String, stalledForMs: Long?, muted: Boolean): String {
        val stall = if (stalledForMs != null && stalledForMs >= STALL_AFTER_MS) {
            " Stillstand=${formatElapsed(stalledForMs)}"
        } else {
            ""
        }
        val mute = if (muted) " stumm=ja" else ""
        return "Stand $snapshot$stall$mute"
    }

    fun shortDeviceName(raw: String?): String? {
        val name = raw?.toString()?.trim().orEmpty()
        if (name.isEmpty()) return null
        if (macAddress.containsMatchIn(name)) return null
        if (name.contains(':') && name.count { it == ':' } >= 4) return null
        return name.take(32)
    }

    fun audioRouteLine(change: String, kind: String, name: String?): String {
        val namePart = shortDeviceName(name)?.let { " Name=$it" }.orEmpty()
        return "Audioausgabe $change Typ=$kind$namePart"
    }

    fun safeAudioError(type: String, message: String?): String {
        val cleaned = message
            ?.replace(url, "[adresse]")
            ?.replace(macAddress, "[adresse]")
            ?.trim()
            .orEmpty()
            .take(120)
        return if (cleaned.isBlank()) type else "$type $cleaned"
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

    fun isStandLine(line: String): Boolean {
        val body = lineBody(line)
        return body.startsWith("Stand ")
    }

    fun lineBody(line: String): String {
        val space = line.indexOf(' ')
        return if (space in 1 until line.lastIndex) line.substring(space + 1) else line
    }

    /** Aufeinanderfolgende gleiche Meldungen behalten nur die letzte Zeile. */
    fun collapseRepeats(text: String): String {
        if (text.isBlank()) return ""
        val kept = mutableListOf<String>()
        for (line in text.lines()) {
            if (line.isBlank()) continue
            val body = lineBody(line)
            val previous = kept.lastOrNull()
            if (previous != null && lineBody(previous) == body) {
                kept[kept.lastIndex] = line
            } else {
                kept += line
            }
        }
        return if (kept.isEmpty()) "" else kept.joinToString("\n", postfix = "\n")
    }

    /**
     * Ringpuffer: zuerst alte Stand-Zeilen streichen, wichtige Ereignisse
     * (Folgenwechsel, Underrun, Pause) bleiben länger erhalten.
     */
    fun limitLines(text: String, maxLines: Int = MAX_LINES): String {
        if (text.isBlank()) return ""
        val lines = text.lines().filter { it.isNotBlank() }.toMutableList()
        if (lines.size <= maxLines) {
            return lines.joinToString("\n", postfix = "\n")
        }
        while (lines.size > maxLines) {
            val standIdx = lines.indexOfFirst(::isStandLine)
            if (standIdx >= 0) lines.removeAt(standIdx) else lines.removeAt(0)
        }
        return lines.joinToString("\n", postfix = "\n")
    }

    fun compact(text: String, maxChars: Int = MAX_CHARS, maxLines: Int = MAX_LINES): String =
        cap(limitLines(collapseRepeats(text), maxLines), maxChars)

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
