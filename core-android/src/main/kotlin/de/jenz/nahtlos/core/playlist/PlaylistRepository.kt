package de.jenz.nahtlos.core.playlist

import de.jenz.nahtlos.core.db.EpisodeCandidateRow
import de.jenz.nahtlos.core.db.NahtlosDatabase
import de.jenz.nahtlos.core.db.PlaylistDocEntity
import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.core.sync.ServerSettings
import de.jenz.nahtlos.core.sync.SyncClient
import de.jenz.nahtlos.core.sync.SyncHttpException
import de.jenz.nahtlos.core.sync.SettingsStore
import de.jenz.nahtlos.feed.EpisodeHorizon
import de.jenz.nahtlos.playlist.PlaylistClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import de.jenz.nahtlos.model.NahtlosJson
import de.jenz.nahtlos.model.ProgressStatus
import de.jenz.nahtlos.playlist.ListeningPlaylist
import de.jenz.nahtlos.playlist.PlaylistAutoAdd
import de.jenz.nahtlos.playlist.PlaylistCandidate
import de.jenz.nahtlos.playlist.PlaylistEditor
import de.jenz.nahtlos.playlist.PlaylistEntry
import de.jenz.nahtlos.playlist.PlaylistResolver
import de.jenz.nahtlos.playlist.PlaylistSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistRepository @Inject constructor(
    private val db: NahtlosDatabase,
    private val api: SyncClient,
    private val settings: SettingsStore,
    private val downloads: DownloadScheduler,
    private val files: DownloadStore,
) {
    fun observe(): Flow<ListeningPlaylist> = db.playlist().observe().map { row ->
        row?.json?.let { decode(it) } ?: ListeningPlaylist()
    }

    fun observePlayed(): Flow<Set<String>> = db.progress().observeCompleted().map { it.toSet() }

    fun observeDownloads(): Flow<Set<String>> = db.downloads().observeKeys().map { keys ->
        keys.filter { files.existingFile(it) != null }.toSet()
    }

    suspend fun current(): ListeningPlaylist = db.playlist().get()?.let { decode(it.json) } ?: ListeningPlaylist()

    suspend fun createFromDate(sinceEpochMs: Long, sort: PlaylistSort): PlaylistBuild = withContext(NonCancellable) {
        val existing = current()
        val rows = candidates()
        val items = PlaylistEditor.generate(rows, sinceEpochMs, sort, existing.excludedKeys.toSet())
        val build = describe(sinceEpochMs, rows, items.size, created = true)
        AppLog.record("Playlist", "Erzeuge: ${build.logLine}")
        write(existing.copy(sinceEpochMs = sinceEpochMs, sort = sort, items = items), sync = true)
        build
    }

    /**
     * „Neue Folgen dazu“, auch nach dem täglichen Feed-Lauf.
     * Ohne seit-Datum bleibt eine leere Playlist leer. Eine Playlist, die schon Folgen hat,
     * bekommt nur [discoveredKeys] dazu: keine Dubletten, keine fertigen, keine ausgeschlossenen.
     * Mit Datum gilt die gespeicherte Reihenfolge, und das Dokument geht an den Server.
     */
    suspend fun refresh(discoveredKeys: Set<String> = emptySet()): PlaylistBuild = withContext(NonCancellable) {
        val existing = current()
        if (existing.sinceEpochMs <= 0L && (existing.items.isEmpty() || discoveredKeys.isEmpty())) {
            val empty = PlaylistBuild(0, "Noch kein Datum gewählt.", "kein Datum")
            AppLog.record("Playlist", "Aktualisieren übersprungen: ${empty.message}")
            return@withContext empty
        }
        val finished = db.progress().completedKeys().toSet()
        val rows = candidates()
        val next = PlaylistAutoAdd.apply(existing, rows, finished, discoveredKeys)
        if (existing.sinceEpochMs <= 0L) {
            val added = (next.items.size - existing.items.size).coerceAtLeast(0)
            val build = PlaylistBuild(
                next.items.size,
                if (added > 0) "$added neue Folgen hinzugefügt" else "Keine neuen Folgen.",
                "ohne Datum, entdeckt ${discoveredKeys.size}, dazu $added",
            )
            AppLog.record("Playlist", "Aktualisieren: ${build.logLine}")
            if (added > 0) write(next, sync = true)
            return@withContext build
        }
        val build = describe(existing.sinceEpochMs, rows, next.items.size, created = false)
        AppLog.record("Playlist", "Aktualisieren: ${build.logLine}")
        write(next, sync = true)
        build
    }

    suspend fun setSort(sort: PlaylistSort) {
        val existing = current()
        write(existing.copy(sort = sort, items = PlaylistEditor.resort(existing.items, sort)), sync = true)
    }

    suspend fun setRemoveWhenFinished(enabled: Boolean) {
        write(current().copy(removeWhenFinished = enabled), sync = true)
    }

    suspend fun move(index: Int, delta: Int) {
        val existing = current()
        write(existing.copy(items = PlaylistEditor.move(existing.items, index, delta)), sync = true)
    }

    suspend fun reorder(keys: List<String>) {
        val existing = current()
        val items = PlaylistEditor.reorder(existing.items, keys)
        if (items.map { it.episodeKey } == existing.items.map { it.episodeKey }) return
        write(existing.copy(items = items), sync = true)
    }

    suspend fun add(entries: List<PlaylistEntry>) {
        if (entries.isEmpty()) return
        val existing = current()
        val known = existing.items.map { it.episodeKey }.toSet()
        val fresh = entries.filter { it.episodeKey.isNotBlank() && it.episodeKey !in known }
        val allowed = entries.map { it.episodeKey }.toSet()
        write(
            existing.copy(
                items = existing.items + fresh,
                excludedKeys = existing.excludedKeys.filter { it !in allowed },
            ),
            sync = true,
        )
    }

    suspend fun restore(entry: PlaylistEntry, index: Int) {
        val existing = current()
        val items = existing.items.filterNot { it.episodeKey == entry.episodeKey }.toMutableList()
        items.add(index.coerceIn(0, items.size), entry)
        write(
            existing.copy(
                items = items,
                excludedKeys = existing.excludedKeys.filter { it != entry.episodeKey },
            ),
            sync = true,
        )
    }

    suspend fun remove(episodeKey: String) {
        val existing = current()
        val excluded = (existing.excludedKeys + episodeKey).distinct()
        write(
            existing.copy(items = PlaylistEditor.remove(existing.items, episodeKey), excludedKeys = excluded),
            sync = true,
        )
    }

    /**
     * Marks the episode finished in the queue. Returns the next episode key when this one
     * was part of the playlist, so the player can continue.
     */
    /** Nächste Playlist-Folge, die kaputte bleibt draußen und wird nicht als Download gezählt. */
    suspend fun skipBroken(episodeKey: String): String? {
        val existing = current()
        val next = de.jenz.nahtlos.playlist.PlaylistEditor.nextAfter(existing.items, episodeKey)?.episodeKey
        if (existing.items.any { it.episodeKey == episodeKey }) {
            dropFinished(existing, setOf(episodeKey))
        }
        AppLog.record("Player", "Folge übersprungen, nächste ist ${next ?: "keine"}.")
        return next
    }

    suspend fun onEpisodeFinished(episodeKey: String): String? {
        val existing = current()
        val next = PlaylistEditor.nextAfter(existing.items, episodeKey)?.episodeKey
        db.downloads().markCompleted(episodeKey, System.currentTimeMillis())
        if (existing.removeWhenFinished && existing.items.any { it.episodeKey == episodeKey }) {
            dropFinished(existing, setOf(episodeKey))
        }
        return next
    }

    suspend fun nextKeyAfter(episodeKey: String): String? =
        PlaylistEditor.nextAfter(current().items, episodeKey)?.episodeKey

    suspend fun dropRemotelyFinished() {
        val finished = db.progress().all()
            .filter { it.status == ProgressStatus.COMPLETED.name }
            .map { it.episodeKey }
            .toSet()
        val existing = current()
        if (!existing.removeWhenFinished) return
        val updated = PlaylistEditor.withoutFinished(existing.items, finished, true)
        if (updated.size != existing.items.size) dropFinished(existing, finished)
    }

    suspend fun pull() {
        val current = settings.read()
        if (!current.configured) return
        val remote = try {
            api.getPlaylist(current)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppLog.record("Sync", "Playlist-Abruf fehlgeschlagen, lokal behalten: ${error.message}", error)
            return
        }
        if (remote == null) {
            AppLog.record(
                "Sync",
                "Server kennt /v1/playlist nicht (404). Lokale Playlist bleibt. Den Server auf dem Pi aktualisieren.",
            )
            return
        }
        val local = current()
        val merged = PlaylistResolver.merge(local, remote)
        val repair = PlaylistResolver.repairStamp(local, remote)
        AppLog.record(
            "Playlist",
            "Abruf: Server ${remote.items.size} Folgen (Stand ${remote.updatedAt}), lokal ${local.items.size}.",
        )
        if (repair != null) {
            AppLog.record("Playlist", "Leeres Server-Dokument ist neuer. Lokale ${local.items.size} Folgen werden zurückgeschrieben.")
            push(current, local.copy(updatedAt = repair))
        } else if (merged != local) {
            store(merged, needsSync = false)
        } else if (local.updatedAt > 0L && (PlaylistResolver.isPlaceholder(remote) || local.updatedAt > remote.updatedAt)) {
            push(current, local)
        }
        repairUnplayableEnclosures()
        downloads.enqueue()
    }

    /**
     * Schreibt YouTube- und andere Nicht-Audio-Adressen in der Playlist auf die Enclosure aus Room
     * und schickt das Dokument an den Sync-Server, damit das andere Gerät dieselbe Korrektur bekommt.
     */
    suspend fun repairUnplayableEnclosures() {
        val existing = current()
        if (existing.items.isEmpty()) return
        val byKey = candidates().associate { it.episodeKey to it.enclosureUrl }
        val items = PlaylistEditor.realignEnclosures(existing.items, byKey)
        if (items == existing.items) return
        val fixed = items.zip(existing.items).count { (next, previous) -> next.enclosureUrl != previous.enclosureUrl }
        AppLog.record("Playlist", "$fixed Audio-Adressen korrigiert und zum Server geschickt.")
        write(existing.copy(items = items), sync = true)
    }

    suspend fun applyRemote(remote: ListeningPlaylist) {
        val local = current()
        val merged = PlaylistResolver.merge(local, remote)
        if (merged != local) {
            store(merged, needsSync = false)
            downloads.enqueue()
        } else if (local.updatedAt > remote.updatedAt && local.updatedAt > 0L) {
            val current = settings.read()
            if (current.configured) push(current, local)
        }
    }

    private suspend fun dropFinished(existing: ListeningPlaylist, finished: Set<String>) {
        val items = PlaylistEditor.withoutFinished(existing.items, finished, true)
        if (items == existing.items) return
        val excluded = (existing.excludedKeys + finished.filter { key -> existing.items.any { it.episodeKey == key } }).distinct()
        write(existing.copy(items = items, excludedKeys = excluded), sync = true)
    }

    private suspend fun write(playlist: ListeningPlaylist, sync: Boolean) {
        val stamped = playlist.copy(
            updatedAt = System.currentTimeMillis(),
            deviceId = settings.read().deviceId,
        )
        store(stamped, needsSync = true)
        downloads.enqueue()
        val current = settings.read()
        if (sync && current.configured) push(current, stamped)
    }

    private suspend fun push(settings: ServerSettings, playlist: ListeningPlaylist) {
        try {
            val response = api.putPlaylist(settings, playlist)
            val adopted = PlaylistResolver.afterPush(playlist, response.accepted, response.stored)
            store(adopted, needsSync = !response.accepted && adopted == playlist)
            AppLog.record(
                "Playlist",
                "Upload ${if (response.accepted) "angenommen" else "abgelehnt"}: lokal ${playlist.items.size}, Server ${response.stored.items.size}.",
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SyncHttpException) {
            AppLog.record(
                "Sync",
                "Playlist-Upload HTTP ${error.code}: ${error.message}. Lokal behalten. " +
                    "404 heißt, der Server auf dem Pi ist älter als die Playlist-Schnittstelle.",
                error,
            )
        } catch (error: Exception) {
            AppLog.record("Sync", "Playlist-Upload fehlgeschlagen, lokal behalten: ${error.message}", error)
        }
    }

    private suspend fun store(playlist: ListeningPlaylist, needsSync: Boolean) {
        db.playlist().upsert(
            PlaylistDocEntity(
                json = NahtlosJson.json.encodeToString(ListeningPlaylist.serializer(), playlist),
                needsSync = needsSync,
            ),
        )
    }

    private suspend fun candidates(): List<PlaylistCandidate> =
        db.episodes().candidates().map { it.toCandidate() }

    private fun decode(json: String): ListeningPlaylist =
        runCatching { NahtlosJson.json.decodeFromString<ListeningPlaylist>(json) }.getOrDefault(ListeningPlaylist())

    private fun describe(sinceEpochMs: Long, rows: List<PlaylistCandidate>, count: Int, created: Boolean): PlaylistBuild {
        val date = PlaylistClock.format(sinceEpochMs)
        val undated = rows.count { it.publishedAt <= 0L }
        val older = rows.count { it.publishedAt > 0L && it.publishedAt < sinceEpochMs }
        val horizon = EpisodeHorizon.fromId(settings.read().episodeHorizonId)
        val message = when {
            count > 0 && created -> "$count Folgen hinzugefügt"
            count > 0 -> "$count Folgen in der Playlist"
            rows.isEmpty() -> "Keine Folgen seit $date gefunden. Die Feeds sind noch leer; passende Folgen kommen dazu, sobald sie geladen sind."
            else -> "Keine Folgen seit $date gefunden. $older gespeicherte Folgen sind älter" +
                (if (undated > 0) ", $undated ohne Datum." else ".") +
                " Vom Feed kommen nur die letzten ${horizon.label}."
        }
        return PlaylistBuild(count, message, "seit $date, Kandidaten ${rows.size}, älter $older, ohne Datum $undated, übernommen $count")
    }

    private fun EpisodeCandidateRow.toCandidate() = PlaylistCandidate(
        episodeKey = episodeKey,
        publishedAt = publishedAt ?: 0L,
        title = title,
        podcastTitle = podcastTitle,
        feedUrl = feedUrl,
        enclosureUrl = enclosureUrl,
    )
}

data class PlaylistBuild(val count: Int, val message: String, val logLine: String)

fun ListeningPlaylist.entry(episodeKey: String): PlaylistEntry? = items.firstOrNull { it.episodeKey == episodeKey }
