package de.jenz.nahtlos.core.nostr

import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.nostr.CommentAuthor
import de.jenz.nahtlos.nostr.EpisodeComment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class NostrFeedState(
    val comments: List<EpisodeComment> = emptyList(),
    val authors: Map<String, CommentAuthor> = emptyMap(),
    val episodeLikes: Int = 0,
    val episodeZaps: Long = 0,
    val loadedGuid: String = "",
    val boundGuid: String = "",
    val loading: Boolean = false,
)

/**
 * Lädt den Nostr-Feed einer Folge. Ein neuer Aufruf bricht den vorherigen Job ab;
 * ein verspätetes Ergebnis gilt nur, wenn GUID und Generation noch aktuell sind.
 */
class NostrFeedSession(
    private val scope: CoroutineScope,
    private val timeoutMs: Long = LOAD_TIMEOUT_MS,
    private val fetch: suspend (String) -> LoadedComments,
) {
    private val _state = MutableStateFlow(NostrFeedState())
    val state: StateFlow<NostrFeedState> = _state.asStateFlow()
    var onEpisodeReset: (() -> Unit)? = null
    var onLoadError: ((Throwable) -> Unit)? = null
    private var loadJob: Job? = null
    private var generation: Int = 0

    fun load(episodeGuid: String?, force: Boolean = false) {
        val guid = episodeGuid?.trim().orEmpty()
        val current = _state.value
        if (guid != current.boundGuid) {
            loadJob?.cancel()
            generation += 1
            _state.value = NostrFeedState(boundGuid = guid)
            onEpisodeReset?.invoke()
            if (guid.isBlank()) return
            startFetch(guid, generation)
            return
        }
        if (guid.isBlank()) return
        if (!force && (loadJob?.isActive == true || current.loadedGuid == guid)) return
        loadJob?.cancel()
        generation += 1
        startFetch(guid, generation)
    }

    fun reset() {
        loadJob?.cancel()
        generation += 1
        _state.value = NostrFeedState()
    }

    private fun startFetch(guid: String, gen: Int) {
        _state.value = _state.value.copy(loading = true)
        AppLog.record("Nostr", "Feed laden Start, Generation $gen.")
        val job = scope.launch {
            try {
                val loaded = withTimeoutOrNull(timeoutMs) { fetch(guid) }
                if (!isCurrentLoad(gen, guid)) return@launch
                if (loaded == null) {
                    AppLog.record(
                        "Nostr",
                        "Feed laden Timeout, Generation $gen, ${_state.value.comments.size} Kommentare.",
                    )
                    return@launch
                }
                _state.value = _state.value.copy(
                    comments = loaded.thread.comments,
                    authors = loaded.authors,
                    episodeLikes = loaded.thread.episodeLikes,
                    episodeZaps = loaded.thread.episodeZaps,
                    loadedGuid = guid,
                    loading = false,
                )
                AppLog.record(
                    "Nostr",
                    "Feed laden Ende, Generation $gen, ${loaded.thread.comments.size} Kommentare.",
                )
            } catch (cancelled: CancellationException) {
                AppLog.record("Nostr", "Feed laden Abbruch, Generation $gen.")
                throw cancelled
            } catch (error: Exception) {
                if (isCurrentLoad(gen, guid)) {
                    AppLog.record("Nostr", "Feed laden fehlgeschlagen, Generation $gen.")
                    onLoadError?.invoke(error)
                }
            } finally {
                finishLoading(gen, guid)
            }
        }
        loadJob = job
        job.invokeOnCompletion { finishLoading(gen, guid) }
    }

    private fun finishLoading(gen: Int, guid: String) {
        if (!isCurrentLoad(gen, guid)) return
        _state.update { current ->
            if (current.loading) current.copy(loading = false) else current
        }
    }

    private fun isCurrentLoad(gen: Int, guid: String): Boolean =
        gen == generation && guid == _state.value.boundGuid

    companion object {
        /** Hängt der Abruf, endet der Indikator trotzdem. Der eigentliche Abruf liefert vorher ein Teilergebnis. */
        const val LOAD_TIMEOUT_MS = 15_000L
    }
}
