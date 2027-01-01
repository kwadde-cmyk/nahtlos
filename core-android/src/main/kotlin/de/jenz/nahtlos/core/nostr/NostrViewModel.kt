package de.jenz.nahtlos.core.nostr

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.jenz.nahtlos.core.wallet.BoostService
import de.jenz.nahtlos.nostr.CommentAuthor
import de.jenz.nahtlos.nostr.EpisodeComment
import de.jenz.nahtlos.nostr.NostrQueue
import de.jenz.nahtlos.nostr.PodcastNostr
import de.jenz.nahtlos.nostr.ZapSafety
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NostrUi(
    val loggedIn: Boolean = false,
    val name: String = "",
    val picture: String? = null,
    val pubkey: String = "",
    val amberInstalled: Boolean = false,
    val relays: String = "",
    val busy: Boolean = false,
    val notice: String = "",
    val noticeIsError: Boolean = false,
    val carUri: String = "",
    val comments: List<EpisodeComment> = emptyList(),
    val authors: Map<String, CommentAuthor> = emptyMap(),
    val episodeLikes: Int = 0,
    val episodeZaps: Long = 0,
    val zap: ZapSafety = ZapSafety(),
    val loadedGuid: String = "",
    val loading: Boolean = false,
) {
    override fun toString(): String = "NostrUi(loggedIn=$loggedIn, name=$name)"

    /** Vollindikator nur, solange für diese GUID noch kein Stand da ist. */
    fun showsBlockingLoad(episodeGuid: String?): Boolean {
        val guid = episodeGuid?.trim().orEmpty()
        return loading && (guid.isBlank() || loadedGuid != guid)
    }
}

@HiltViewModel
class NostrViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val nostr: NostrRepository,
    private val boosts: BoostService,
) : ViewModel() {
    private val amber = AmberSigner(context.applicationContext).also { AmberSignerHolder.signer = it }
    private val _state = MutableStateFlow(NostrUi())
    val state: StateFlow<NostrUi> = _state.asStateFlow()
    private var carJob: Job? = null
    private val feed = NostrFeedSession(viewModelScope) { guid -> nostr.load(guid) }

    init {
        refresh()
        feed.onEpisodeReset = {
            _state.update { it.copy(notice = "", noticeIsError = false) }
        }
        feed.onLoadError = { error ->
            setNotice(error.nostrMessage(), error = true)
        }
        viewModelScope.launch {
            feed.state.collect { applyFeed(it) }
        }
    }

    fun refresh() {
        val id = nostr.identity()
        _state.value = _state.value.copy(
            loggedIn = id.loggedIn,
            name = id.name.ifBlank { id.userPubkey.take(8) },
            picture = id.picture,
            pubkey = id.userPubkey,
            amberInstalled = amber.installed(),
            relays = nostr.relayText(),
        )
        boosts.refresh()
    }

    fun login() = work {
        nostr.loginAmber(amber)
        "Angemeldet."
    }

    fun logout() {
        carJob?.cancel()
        nostr.logout()
        feed.reset()
        _state.value = NostrUi(amberInstalled = amber.installed(), relays = nostr.relayText())
    }

    fun saveRelays(text: String) {
        nostr.saveRelays(text)
        refresh()
    }

    fun shareWithCar() = work {
        nostr.pushIdentity()
        "Konto liegt auf dem Server. Das Auto kann es holen."
    }

    fun pullFromPhone() = work {
        nostr.pullIdentity()
    }

    fun startCarOffer() {
        carJob?.cancel()
        carJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                busy = true,
                notice = "Warte auf Amber am Handy.",
                noticeIsError = false,
                carUri = "",
            )
            try {
                nostr.connectCar(
                    onUri = { uri -> _state.update { it.copy(carUri = uri) } },
                    onStatus = { line -> setNotice(line) },
                )
                refresh()
                _state.value = _state.value.copy(
                    busy = false,
                    carUri = "",
                    notice = "Dieses Auto spricht jetzt mit demselben Konto.",
                    noticeIsError = false,
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(busy = false, carUri = "")
                setNotice(error.nostrMessage(), error = true)
            }
        }
    }

    fun cancelCarOffer() {
        carJob?.cancel()
        _state.value = _state.value.copy(busy = false, carUri = "", notice = "", noticeIsError = false)
    }

    fun load(episodeGuid: String?, force: Boolean = false) {
        feed.load(episodeGuid, force)
        applyFeed(feed.state.value)
    }

    fun comment(
        episodeGuid: String,
        podcastGuid: String?,
        showTitle: String?,
        episodeTitle: String?,
        page: String?,
        text: String,
        parent: EpisodeComment? = null,
    ) = work {
        val draft = if (parent == null) {
            PodcastNostr.topLevelComment(episodeGuid, podcastGuid, showTitle, episodeTitle, page, text, now())
        } else {
            PodcastNostr.reply(
                episodeGuid, podcastGuid, page, parent.id, parent.pubkey, parent.kind, null, text, now(),
            )
        }
        nostr.publish(draft)
        load(episodeGuid, force = true)
        "Kommentar gesendet."
    }

    fun likeComment(episodeGuid: String, comment: EpisodeComment) = work {
        if (_state.value.pubkey in comment.likes) return@work "Schon geliked."
        nostr.publish(PodcastNostr.likeComment(comment.id, comment.pubkey, comment.kind, "", now()))
        load(episodeGuid, force = true)
        "Like gesendet."
    }

    fun likeEpisode(episodeGuid: String, podcastGuid: String?) = work {
        nostr.publish(PodcastNostr.likeEpisode(episodeGuid, podcastGuid, now()))
        load(episodeGuid, force = true)
        "Like gesendet."
    }

    fun zap(
        target: String,
        address: String,
        sats: Long,
        podcast: String,
        episode: String,
        episodeGuid: String?,
        podcastGuid: String?,
        eventId: String? = null,
        eventKind: Int? = null,
        eventAuthor: String? = null,
    ) {
        val (next, send) = _state.value.zap.tap(target)
        if (!send) {
            _state.value = _state.value.copy(
                zap = next,
                notice = "Schon gezappt. Nochmal tippen sendet erneut.",
                noticeIsError = false,
            )
            return
        }
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.value = _state.value.copy(
                busy = true,
                notice = if (nostr.identity().amber) "" else NostrQueue.WAITING,
                noticeIsError = false,
            )
            try {
                val message = nostr.zap(
                    address, sats, "", podcast, episode, episodeGuid, podcastGuid, eventId, eventKind, eventAuthor,
                )
                _state.value = _state.value.copy(
                    busy = false,
                    notice = message,
                    noticeIsError = false,
                    zap = ZapSafety().sent(target),
                )
                episodeGuid?.let { load(it, force = true) }
            } catch (error: Exception) {
                _state.value = _state.value.copy(busy = false)
                setNotice(error.nostrMessage(), error = true)
            }
        }
    }

    fun defaultSats(): Long = boosts.state.value.defaultSats

    fun clearNotice() {
        _state.value = _state.value.copy(notice = "", noticeIsError = false)
    }

    private fun work(block: suspend () -> String) {
        if (_state.value.busy) return
        viewModelScope.launch {
            val waiting = !nostr.identity().amber && nostr.identity().loggedIn
            _state.value = _state.value.copy(
                busy = true,
                notice = if (waiting) NostrQueue.WAITING else "",
                noticeIsError = false,
            )
            try {
                val message = block()
                refresh()
                _state.value = _state.value.copy(busy = false, notice = message, noticeIsError = false)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(busy = false)
                setNotice(error.nostrMessage(), error = true)
            }
        }
    }

    private fun applyFeed(snap: NostrFeedState) {
        _state.update {
            it.copy(
                comments = snap.comments,
                authors = snap.authors,
                episodeLikes = snap.episodeLikes,
                episodeZaps = snap.episodeZaps,
                loadedGuid = snap.loadedGuid,
                loading = snap.loading,
            )
        }
    }

    private fun setNotice(text: String, error: Boolean = false) {
        _state.update { it.copy(notice = text, noticeIsError = error && text.isNotBlank()) }
    }

    private fun now(): Long = System.currentTimeMillis() / 1000
}
