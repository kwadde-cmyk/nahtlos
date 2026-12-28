package de.jenz.nahtlos.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.jenz.nahtlos.core.Payments
import de.jenz.nahtlos.core.db.chapters
import de.jenz.nahtlos.core.db.extras
import de.jenz.nahtlos.core.db.funding
import de.jenz.nahtlos.core.db.persons
import de.jenz.nahtlos.core.db.transcripts
import de.jenz.nahtlos.core.db.valueRecipients
import de.jenz.nahtlos.core.feed.FeedRepository
import de.jenz.nahtlos.core.playback.PlayerConnection
import de.jenz.nahtlos.core.sync.SettingsStore
import de.jenz.nahtlos.core.wallet.WalletViewModel
import de.jenz.nahtlos.model.AlternateSource
import de.jenz.nahtlos.model.Chapter
import de.jenz.nahtlos.model.FundingLink
import de.jenz.nahtlos.model.Person
import de.jenz.nahtlos.model.PodLicense
import de.jenz.nahtlos.model.PodLocation
import de.jenz.nahtlos.model.PodTxt
import de.jenz.nahtlos.feed.EpisodeKeys
import de.jenz.nahtlos.feed.PodrollLocal
import de.jenz.nahtlos.feed.PodrollNames
import de.jenz.nahtlos.model.RemoteItem
import de.jenz.nahtlos.model.Soundbite
import de.jenz.nahtlos.model.Trailer
import de.jenz.nahtlos.model.TranscriptCue
import de.jenz.nahtlos.model.TranscriptLink
import de.jenz.nahtlos.model.ValueRecipient
import de.jenz.nahtlos.model.ValueTimeSplit
import de.jenz.nahtlos.playback.PlaybackTuning
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class EpisodeDetails(
    val description: String = "",
    val chapters: List<Chapter> = emptyList(),
    val transcripts: List<TranscriptLink> = emptyList(),
    val persons: List<Person> = emptyList(),
    val html: String = "",
    val cues: List<TranscriptCue> = emptyList(),
    val soundbites: List<Soundbite> = emptyList(),
    val value: List<ValueRecipient> = emptyList(),
    val valueSuggested: String? = null,
    val episodeValue: List<ValueRecipient> = emptyList(),
    val timeSplits: List<ValueTimeSplit> = emptyList(),
    val channelValue: List<ValueRecipient> = emptyList(),
    val feedUrl: String? = null,
    val episodeGuid: String? = null,
    val episodeTitle: String = "",
    val podcastTitle: String = "",
    val funding: List<FundingLink> = emptyList(),
    val alternates: List<AlternateSource> = emptyList(),
    val location: PodLocation? = null,
    val license: PodLicense? = null,
    val txt: List<PodTxt> = emptyList(),
    val trailers: List<Trailer> = emptyList(),
    val podroll: List<RemoteItem> = emptyList(),
    val podrollRows: List<PodrollRow> = emptyList(),
    val locked: Boolean = false,
    val podcastGuid: String? = null,
    val live: Boolean = false,
    val season: Int? = null,
    val episodeNumber: String? = null,
)

data class PodrollRow(
    val title: String,
    val feedUrl: String?,
    val subscribed: Boolean,
    val loading: Boolean = false,
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val player: PlayerConnection,
    private val feeds: FeedRepository,
    settings: SettingsStore,
) : ViewModel() {
    val playback = player.state
    val skipBackSec = settings.read().skipBackSec
    val skipForwardSec = settings.read().skipForwardSec
    private val _details = MutableStateFlow(EpisodeDetails())
    val details = _details.asStateFlow()
    init {
        player.connect()
        val requested = savedState.get<String>("episode")
        if (!requested.isNullOrBlank()) player.play(requested)
        viewModelScope.launch {
            player.state.map { it.episodeKey }.distinctUntilChanged().collect { key ->
                if (!key.isNullOrBlank()) load(key)
            }
        }
    }

    fun toggle() = player.toggle()
    fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    fun seekBack() = player.seekBack()
    fun seekForward() = player.seekForward()
    fun nudgeSpeed(direction: Int) = player.nudgeSpeed(direction)
    fun toggleSilence() = player.toggleSilence()
    fun toggleBoost() = player.toggleBoost()
    fun sleepForMinutes(minutes: Int) = player.sleepForMinutes(minutes)
    fun sleepAtEnd() = player.sleepAtEnd()
    fun moreIntro() = player.moreIntro()
    fun moreOutro() = player.moreOutro()
    fun subscribe(url: String) {
        viewModelScope.launch {
            runCatching { feeds.subscribe(url, markNeedsSync = true) }
            resolvePodroll(_details.value.podroll)
        }
    }
    fun useEnclosure(url: String) {
        val key = playback.value.episodeKey ?: return
        viewModelScope.launch {
            feeds.useEnclosure(key, url)
            player.play(key)
        }
    }

    private fun load(episodeKey: String) {
        viewModelScope.launch {
            val episode = feeds.getEpisode(episodeKey) ?: return@launch
            val extra = episode.extras()
            val podcast = feeds.getPodcast(episode.podcastId)
            val show = podcast?.extras()
            _details.value = EpisodeDetails(
                description = episode.description,
                chapters = episode.chapters(),
                transcripts = episode.transcripts(),
                persons = episode.persons().ifEmpty { podcast?.persons().orEmpty() },
                html = extra.descriptionHtml,
                soundbites = extra.soundbites,
                value = extra.value.ifEmpty { podcast?.valueRecipients().orEmpty() },
                valueSuggested = extra.valueSuggested ?: show?.valueSuggested,
                episodeValue = extra.value,
                timeSplits = extra.valueTimeSplits,
                channelValue = podcast?.valueRecipients().orEmpty(),
                feedUrl = podcast?.feedUrl,
                episodeGuid = episode.guid,
                episodeTitle = episode.title,
                podcastTitle = podcast?.title.orEmpty(),
                funding = podcast?.funding() ?: emptyList(),
                alternates = extra.alternates,
                location = extra.location ?: show?.location,
                license = extra.license ?: show?.license,
                txt = extra.txt.ifEmpty { show?.txt.orEmpty() },
                trailers = show?.trailers.orEmpty(),
                podroll = show?.podroll.orEmpty(),
                locked = podcast?.locked == true,
                podcastGuid = podcast?.podcastGuid,
                live = extra.live,
                season = extra.season,
                episodeNumber = extra.episodeNumber,
            )
            val remote = feeds.ensureChapters(episodeKey)
            if (remote.isNotEmpty()) _details.value = _details.value.copy(chapters = remote)
            val cues = feeds.ensureTranscript(episodeKey)
            if (cues.isNotEmpty()) _details.value = _details.value.copy(cues = cues)
            resolvePodroll(show?.podroll.orEmpty())
        }
    }

    private suspend fun resolvePodroll(items: List<RemoteItem>) {
        if (items.isEmpty()) {
            _details.value = _details.value.copy(podrollRows = emptyList())
            return
        }
        val locals = feeds.allPodcasts().map { PodrollLocal(it.title, it.feedUrl, it.podcastGuid) }
        val fetched = mutableMapOf<String, String>()
        fun rows(loading: Boolean): List<PodrollRow> = items.map { item ->
            val local = PodrollNames.match(item, locals)
            val key = PodrollNames.normalizedUrl(item.feedUrl)
            val remoteTitle = key?.let { fetched[it] }
            val needsFetch = local == null &&
                item.title.isNullOrBlank() &&
                !item.feedUrl.isNullOrBlank() &&
                remoteTitle == null
            PodrollRow(
                title = PodrollNames.displayTitle(
                    itemTitle = item.title,
                    localTitle = local?.title,
                    fetchedTitle = remoteTitle,
                    feedUrl = item.feedUrl,
                    loading = needsFetch && loading,
                ),
                feedUrl = item.feedUrl,
                subscribed = local != null,
                loading = needsFetch && loading,
            )
        }
        _details.value = _details.value.copy(podrollRows = rows(loading = true))
        items.forEach { item ->
            val local = PodrollNames.match(item, locals)
            if (local != null || !item.title.isNullOrBlank()) return@forEach
            val url = item.feedUrl?.takeIf { it.isNotBlank() } ?: return@forEach
            val title = feeds.peekChannelTitle(url)
            val key = EpisodeKeys.normalizeFeedUrl(url)
            if (!title.isNullOrBlank()) fetched[key] = title
        }
        val refreshed = feeds.allPodcasts().map { PodrollLocal(it.title, it.feedUrl, it.podcastGuid) }
        _details.value = _details.value.copy(
            podrollRows = items.map { item ->
                val local = PodrollNames.match(item, refreshed)
                val key = PodrollNames.normalizedUrl(item.feedUrl)
                PodrollRow(
                    title = PodrollNames.displayTitle(
                        itemTitle = item.title,
                        localTitle = local?.title,
                        fetchedTitle = key?.let { fetched[it] },
                        feedUrl = item.feedUrl,
                        loading = false,
                    ),
                    feedUrl = item.feedUrl,
                    subscribed = local != null,
                )
            },
        )
    }
}

@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    onOpenBoosts: () -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val chrome = LocalChrome.current
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val details by viewModel.details.collectAsStateWithLifecycle()
    val walletModel: WalletViewModel = hiltViewModel()
    val wallet by walletModel.state.collectAsStateWithLifecycle()
    val boostResult by walletModel.result.collectAsStateWithLifecycle()
    val boostError by walletModel.error.collectAsStateWithLifecycle()
    var boostOpen by remember { mutableStateOf(false) }
    var boostAmountSats by remember { mutableStateOf<Long?>(null) }
    var boostInitialMessage by remember { mutableStateOf("") }
    var boostMessageReset by remember { mutableStateOf(0) }
    LaunchedEffect(boostResult) {
        val result = boostResult
        if (result != null && result.lines.none { it.error }) {
            boostMessageReset += 1
            boostInitialMessage = ""
        }
    }
    var tab by remember { mutableStateOf(DossierTab.Notes) }
    var showMore by remember { mutableStateOf(false) }
    var showTempo by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    val skipBack = viewModel.skipBackSec.takeIf { it > 0 } ?: PlaybackTuning.DEFAULT_SKIP_BACK_SEC
    val skipForward = viewModel.skipForwardSec.takeIf { it > 0 } ?: PlaybackTuning.DEFAULT_SKIP_FORWARD_SEC
    Scaffold(containerColor = chrome.page) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
            ) {
                FrameTopBar(
                    title = "",
                    onBack = onBack,
                    back = {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück", tint = chrome.onPage)
                    },
                ) {
                    FrameTile(onClick = { showTempo = true }, selected = showTempo) {
                        Text(formatSpeed(playback.speed), color = if (showTempo) chrome.accent else chrome.onPage, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    LabeledIconButton(label = "Schlaf-Timer", onClick = { showSleep = true }, selected = showSleep) {
                        Icon(Icons.Outlined.Bedtime, contentDescription = "Schlaf-Timer", tint = if (showSleep) chrome.accent else chrome.onPage)
                    }
                    Box {
                        LabeledIconButton(label = "Mehr", onClick = { showMore = true }, selected = tab == DossierTab.Transcript) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Mehr", tint = if (tab == DossierTab.Transcript) chrome.accent else chrome.onPage)
                        }
                        DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                            DropdownMenuItem(
                                text = { Text("Transkription") },
                                onClick = {
                                    showMore = false
                                    tab = DossierTab.Transcript
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Stille überspringen") },
                                onClick = {
                                    showMore = false
                                    viewModel.toggleSilence()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Lauter") },
                                onClick = {
                                    showMore = false
                                    viewModel.toggleBoost()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Intro +15s") },
                                onClick = {
                                    showMore = false
                                    viewModel.moreIntro()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Outro +15s") },
                                onClick = {
                                    showMore = false
                                    viewModel.moreOutro()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Boost-Verlauf") },
                                onClick = {
                                    showMore = false
                                    onOpenBoosts()
                                },
                            )
                        }
                    }
                }
                if (playback.episodeKey == null && playback.title.isBlank()) {
                    Column(Modifier.padding(24.dp)) {
                        Text("Nichts in der Wiedergabe.", style = MaterialTheme.typography.titleLarge, color = chrome.onPage)
                        Text(
                            playback.error
                                ?: "Wähle eine Folge. Die Wiedergabe startet lokal, eine neuere Position vom anderen Gerät wird danach übernommen.",
                            color = if (playback.error != null) chrome.error else chrome.muted,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Artwork(
                            playback.artworkUri,
                            playback.title,
                            Modifier
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                                .widthIn(max = 280.dp)
                                .aspectRatio(1f)
                                .clip(CoverShape)
                                .align(Alignment.CenterHorizontally),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            playback.artist.ifBlank { details.podcastTitle }.ifBlank { "Podcast" },
                            color = chrome.onPage,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        )
                        AccentLabel("Podcast", modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
                        Text(
                            playback.title.ifBlank { "Folge" },
                            color = chrome.onPage,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp),
                        )
                        val currentChapter = details.chapters.lastOrNull { playback.positionMs >= it.startMs }
                        if (currentChapter != null) {
                            AccentLabel(currentChapter.title, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
                        }
                        FeatureRow(details)
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            SeekRow(playback.positionMs, playback.durationMs, viewModel::seekTo)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FrameTile(onClick = viewModel::seekBack, size = 72.dp) {
                                Text("$skipBack", color = chrome.onPage, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            }
                            FrameTile(onClick = viewModel::toggle, selected = true, size = 72.dp) {
                                if (playback.buffering) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp), color = chrome.accent, strokeWidth = 3.dp)
                                } else {
                                    Icon(
                                        if (playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = if (playback.isPlaying) "Pause" else "Wiedergabe",
                                        tint = chrome.accent,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                            }
                            FrameTile(onClick = viewModel::seekForward, size = 72.dp) {
                                Text("$skipForward", color = chrome.onPage, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        playback.error?.let { message ->
                            Text(message, color = chrome.error, modifier = Modifier.padding(top = 8.dp), textAlign = TextAlign.Center)
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FrameMenuTile(
                                label = "Shownotes",
                                selected = tab == DossierTab.Notes,
                                onClick = { tab = DossierTab.Notes },
                                modifier = Modifier.weight(1f),
                                icon = { Icon(Icons.AutoMirrored.Outlined.Article, contentDescription = "Shownotes", tint = chrome.accent, modifier = Modifier.size(20.dp)) },
                            )
                            FrameMenuTile(
                                label = "Kapitel",
                                selected = tab == DossierTab.Chapters,
                                onClick = { tab = DossierTab.Chapters },
                                modifier = Modifier.weight(1f),
                                icon = { Icon(Icons.Outlined.FormatListNumbered, contentDescription = "Kapitel", tint = chrome.accent, modifier = Modifier.size(20.dp)) },
                            )
                            FrameMenuTile(
                                label = "Personen",
                                selected = tab == DossierTab.People,
                                onClick = { tab = DossierTab.People },
                                modifier = Modifier.weight(1f),
                                icon = { Icon(Icons.Outlined.Person, contentDescription = "Personen", tint = chrome.accent, modifier = Modifier.size(20.dp)) },
                            )
                            FrameMenuTile(
                                label = "Nostr",
                                selected = tab == DossierTab.Nostr,
                                onClick = { tab = DossierTab.Nostr },
                                modifier = Modifier.weight(1f),
                                icon = {
                                    Icon(
                                        painter = painterResource(de.jenz.nahtlos.core.R.drawable.ic_nostr_ostrich),
                                        contentDescription = "Nostr",
                                        tint = chrome.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                            )
                            if (Payments.enabled) {
                                FrameMenuTile(
                                    label = "Boost",
                                    selected = tab == DossierTab.Boost,
                                    onClick = { tab = DossierTab.Boost },
                                    modifier = Modifier.weight(1f),
                                    icon = { Icon(Icons.Outlined.Bolt, contentDescription = "Boost", tint = chrome.accent, modifier = Modifier.size(20.dp)) },
                                )
                            }
                        }
                        FrameCard(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 10.dp, bottom = 12.dp),
                        ) {
                            Column {
                                if (tab == DossierTab.Transcript) {
                                    FrameSectionTitle("Transkript")
                                }
                                EpisodeDossier(
                                    details = details,
                                    tab = tab,
                                    positionMs = playback.positionMs,
                                    onSeek = viewModel::seekTo,
                                    onSubscribe = viewModel::subscribe,
                                    onUseEnclosure = viewModel::useEnclosure,
                                    defaultSats = wallet.defaultSats,
                                    episodeKey = playback.episodeKey,
                                    boostMessageReset = boostMessageReset,
                                    onBoost = { amount, message ->
                                        walletModel.refresh()
                                        walletModel.clearResult()
                                        boostAmountSats = amount
                                        boostInitialMessage = message
                                        boostOpen = true
                                    },
                                    onOpenBoosts = onOpenBoosts,
                                    comments = {
                                        CommentsSection(
                                            episodeGuid = details.episodeGuid,
                                            podcastGuid = details.podcastGuid,
                                            showTitle = details.podcastTitle,
                                            episodeTitle = details.episodeTitle,
                                            page = null,
                                            zapAddress = (details.episodeValue + details.channelValue).firstOrNull { recipient ->
                                                val address = recipient.address?.trim().orEmpty()
                                                !recipient.fee && '@' in address
                                            }?.address,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    if (boostOpen) {
                        BoostDialog(
                            podcastTitle = details.podcastTitle,
                            episodeTitle = details.episodeTitle,
                            feedUrl = details.feedUrl,
                            feedGuid = details.podcastGuid,
                            episodeGuid = details.episodeGuid,
                            positionMs = playback.positionMs,
                            episodeRecipients = details.episodeValue,
                            timeSplits = details.timeSplits,
                            channelRecipients = details.channelValue,
                            wallet = wallet,
                            busy = wallet.busy,
                            result = boostResult,
                            error = boostError,
                            initialAmountSats = boostAmountSats,
                            initialMessage = boostInitialMessage,
                            onDismiss = { boostOpen = false },
                            onSend = walletModel::send,
                        )
                    }
                }
            }
        }
    }

    if (showTempo) {
        FrameAlertDialog(
            onDismissRequest = { showTempo = false },
            title = "Tempo",
            confirm = { FrameButton("Fertig", onClick = { showTempo = false }, modifier = Modifier.width(120.dp)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrameChip("−0,1×", selected = false, onClick = { viewModel.nudgeSpeed(-1) })
                    Text(formatSpeed(playback.speed), color = chrome.onPage, style = MaterialTheme.typography.titleMedium)
                    FrameChip("+0,1×", selected = false, onClick = { viewModel.nudgeSpeed(1) })
                }
            },
        )
    }
    if (showSleep) {
        FrameAlertDialog(
            onDismissRequest = { showSleep = false },
            title = "Schlaf-Timer",
            confirm = { FrameButton("Schließen", onClick = { showSleep = false }, primary = false, modifier = Modifier.width(140.dp)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrameButton("15 Minuten", onClick = {
                        viewModel.sleepForMinutes(15)
                        showSleep = false
                    }, modifier = Modifier.fillMaxWidth())
                    FrameButton("Bis zum Ende", onClick = {
                        viewModel.sleepAtEnd()
                        showSleep = false
                    }, primary = false, modifier = Modifier.fillMaxWidth())
                }
            },
        )
    }
}

@Composable
private fun SeekRow(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    val chrome = LocalChrome.current
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val duration = durationMs.coerceAtLeast(1).toFloat()
    val shown = if (dragging) drag else positionMs.toFloat().coerceIn(0f, duration)
    LaunchedEffect(positionMs) {
        if (!dragging) drag = positionMs.toFloat()
    }
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = shown,
            onValueChange = {
                dragging = true
                drag = it
            },
            onValueChangeFinished = {
                dragging = false
                onSeek(drag.toLong())
            },
            valueRange = 0f..duration,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            colors = SliderDefaults.colors(
                thumbColor = chrome.accent,
                activeTrackColor = chrome.accent,
                inactiveTrackColor = chrome.track,
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatClock(shown.toLong()), style = MaterialTheme.typography.labelMedium, color = chrome.muted)
            Text(if (durationMs > 0) formatClock(durationMs) else "–", style = MaterialTheme.typography.labelMedium, color = chrome.muted)
        }
    }
}
