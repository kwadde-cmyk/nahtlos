package de.jenz.nahtlos.core.nostr

import de.jenz.nahtlos.nostr.CommentAuthor
import de.jenz.nahtlos.nostr.EpisodeComment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
        loadJob = scope.launch {
            val loaded = try {
                fetch(guid)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isCurrentLoad(gen, guid)) {
                    _state.value = _state.value.copy(loading = false)
                    onLoadError?.invoke(error)
                }
                return@launch
            }
            if (!isCurrentLoad(gen, guid)) return@launch
            _state.value = _state.value.copy(
                comments = loaded.thread.comments,
                authors = loaded.authors,
                episodeLikes = loaded.thread.episodeLikes,
                episodeZaps = loaded.thread.episodeZaps,
                loadedGuid = guid,
                loading = false,
            )
        }
    }

    private fun isCurrentLoad(gen: Int, guid: String): Boolean =
        gen == generation && guid == _state.value.boundGuid
}
