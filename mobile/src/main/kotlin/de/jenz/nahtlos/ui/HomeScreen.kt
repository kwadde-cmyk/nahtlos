package de.jenz.nahtlos.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.core.db.ContinueRow
import de.jenz.nahtlos.core.db.PodcastEntity
import de.jenz.nahtlos.core.feed.FeedRefresh
import de.jenz.nahtlos.core.feed.FeedRefreshWork
import de.jenz.nahtlos.core.feed.FeedRepository
import de.jenz.nahtlos.core.feed.PodcastHit
import de.jenz.nahtlos.core.feed.PodcastIndexClient
import de.jenz.nahtlos.core.playback.PlayerConnection
import de.jenz.nahtlos.core.playback.PlayerSnapshot
import de.jenz.nahtlos.core.sync.SyncRepository
import de.jenz.nahtlos.core.sync.SyncStatus
import de.jenz.nahtlos.feed.DailyFeedRefresh
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val feeds: FeedRepository,
    private val sync: SyncRepository,
    private val player: PlayerConnection,
    private val feedRefresh: FeedRefreshWork,
    private val index: PodcastIndexClient,
    private val settingsStore: de.jenz.nahtlos.core.sync.SettingsStore,
) : ViewModel() {
    val podcasts = feeds.observePodcasts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val continueListening = feeds.observeContinue().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val syncStatus = sync.status.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncStatus())
    val playerState = player.state
    private val _subscribe = MutableStateFlow<SubscribeState>(SubscribeState.Idle)
    val subscribe: StateFlow<SubscribeState> = _subscribe.asStateFlow()
    val indexEnabled = settingsStore.observe().map { it.podcastIndexKey.isNotBlank() && it.podcastIndexSecret.isNotBlank() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settingsStore.read().podcastIndexKey.isNotBlank())
    private val _syncOffBannerDismissed = MutableStateFlow(settingsStore.syncOffBannerDismissed())
    val syncOffBannerDismissed: StateFlow<Boolean> = _syncOffBannerDismissed.asStateFlow()
    private val _hits = MutableStateFlow<List<PodcastHit>>(emptyList())
    val hits: StateFlow<List<PodcastHit>> = _hits.asStateFlow()
    private val dailyRefresh = Mutex()

    init {
        player.connect()
        viewModelScope.launch { sync.pullAndMerge() }
        viewModelScope.launch { refreshFeedsIfDue() }
    }

    fun onForeground() {
        viewModelScope.launch { sync.pullAndMerge() }
        viewModelScope.launch { refreshFeedsIfDue() }
    }

    /**
     * At most one full subscription refresh per 24 hours. The success time is stored by the
     * worker after the pass finishes, so an offline job stays queued instead of counting as done.
     */
    private suspend fun refreshFeedsIfDue() {
        dailyRefresh.withLock {
            try {
                val now = System.currentTimeMillis()
                if (!DailyFeedRefresh.shouldEnqueue(
                        settingsStore.lastDailyFeedRefreshAt(),
                        feedRefresh.hasDailyPending(),
                        now,
                    )
                ) {
                    return
                }
                feeds.requeueAll()
                feedRefresh.scheduleDaily()
                AppLog.record("Feed", "Tägliches Abo-Update eingeplant.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppLog.record("Feed", "Tägliches Abo-Update nicht eingeplant.", error)
            }
        }
    }

    fun searchPodcasts(term: String) {
        viewModelScope.launch {
            val current = settingsStore.read()
            _hits.value = runCatching { index.search(current.podcastIndexKey, current.podcastIndexSecret, term) }.getOrDefault(emptyList())
        }
    }

    fun subscribe(rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isEmpty()) return
        viewModelScope.launch {
            _subscribe.value = SubscribeState.Loading
            try {
                val podcast = feeds.subscribe(url, markNeedsSync = true)
                sync.pushSubscription(podcast.feedUrl)
                _subscribe.value = SubscribeState.Idle
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _subscribe.value = SubscribeState.Error(error.message ?: "Feed konnte nicht gelesen werden")
            }
        }
    }

    fun dismissSubscribeError() {
        if (_subscribe.value is SubscribeState.Error) _subscribe.value = SubscribeState.Idle
    }

    fun dismissSyncOffBanner() {
        settingsStore.dismissSyncOffBanner()
        _syncOffBannerDismissed.value = true
    }

    fun play(episodeKey: String) {
        player.play(episodeKey)
    }

    fun togglePlayback() {
        player.toggle()
    }

    fun importOpml(xml: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            if (xml.isBlank()) {
                onDone("Die Datei ist leer")
                return@launch
            }
            try {
                val count = sync.importOpml(xml)
                val waiting = feeds.pendingRefresh().size
                onDone(
                    when {
                        count == 0 -> "Keine Feeds in der Datei"
                        waiting == 0 -> "$count Feeds übernommen"
                        else -> "$count Feeds übernommen, lade Folgen…"
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                onDone(error.message ?: "OPML konnte nicht gelesen werden")
            }
        }
    }

    fun retryFailed() {
        viewModelScope.launch {
            feeds.retryFailed()
            feedRefresh.schedule()
        }
    }

    fun retryFeed(id: String) {
        viewModelScope.launch {
            feeds.retryOne(id)
            feedRefresh.schedule()
        }
    }

    fun unsubscribeMany(ids: List<String>) {
        viewModelScope.launch {
            ids.forEach { id ->
                val url = feeds.getPodcast(id)?.feedUrl ?: return@forEach
                feeds.deleteLocal(id)
                sync.markUnsubscribed(url)
            }
        }
    }

    suspend fun exportOpml(): String = feeds.exportOpml()
}

sealed interface SubscribeState {
    data object Idle : SubscribeState
    data object Loading : SubscribeState
    data class Error(val message: String) : SubscribeState
}

@Composable
fun HomeScreen(
    onOpenPodcast: (String) -> Unit,
    onOpenPlayer: (String?) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlaylist: () -> Unit,
    onOpenDownloads: () -> Unit,
    onSendToCar: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val chrome = LocalChrome.current
    val podcasts by viewModel.podcasts.collectAsStateWithLifecycle()
    val continueRows by viewModel.continueListening.collectAsStateWithLifecycle()
    val status by viewModel.syncStatus.collectAsStateWithLifecycle()
    val subscribe by viewModel.subscribe.collectAsStateWithLifecycle()
    val indexEnabled by viewModel.indexEnabled.collectAsStateWithLifecycle()
    val hits by viewModel.hits.collectAsStateWithLifecycle()
    val syncOffDismissed by viewModel.syncOffBannerDismissed.collectAsStateWithLifecycle()
    val selection = rememberSelection()
    var confirmUnsubscribe by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val importOpml = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                banner = error.message ?: "Die Datei konnte nicht gelesen werden"
                return@launch
            }
            viewModel.importOpml(text) { banner = it }
        }
    }
    val exportOpml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/xml")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val xml = viewModel.exportOpml()
            context.contentResolver.openOutputStream(uri)?.use { it.write(xml.toByteArray()) }
            banner = "OPML exportiert"
        }
    }

    Scaffold(
        containerColor = chrome.page,
        floatingActionButton = {
            if (!selection.active) {
                FrameTile(
                    onClick = { showAdd = true },
                    selected = true,
                    size = 56.dp,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Podcast hinzufügen", tint = chrome.accent)
                }
            }
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp),
            ) {
                FrameTopBar(title = "Nahtlos") {
                    if (selection.active) {
                        FrameChip("Alle", selected = false, onClick = { selection.all(podcasts.map { it.id }) })
                        FrameChip("Entfernen", selected = true, onClick = { confirmUnsubscribe = true })
                        FrameChip("Fertig", selected = false, onClick = { selection.clear() })
                    } else {
                        LabeledIconButton(label = "Playlist", onClick = onOpenPlaylist) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Playlist", tint = chrome.onPage)
                        }
                        LabeledIconButton(label = "Downloads", onClick = onOpenDownloads) {
                            Icon(Icons.Filled.Download, contentDescription = "Downloads", tint = chrome.onPage)
                        }
                        LabeledIconButton(label = "Einstellungen", onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = "Einstellungen", tint = chrome.onPage)
                        }
                        Box {
                            LabeledIconButton(label = "Mehr", onClick = { showOverflow = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Mehr", tint = chrome.onPage)
                            }
                            DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                                DropdownMenuItem(
                                    text = { Text("OPML importieren") },
                                    onClick = {
                                        showOverflow = false
                                        importOpml.launch(arrayOf("text/*", "application/xml", "application/octet-stream"))
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("OPML exportieren") },
                                    onClick = {
                                        showOverflow = false
                                        exportOpml.launch("nahtlos.opml")
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Ans Auto senden") },
                                    onClick = {
                                        showOverflow = false
                                        onSendToCar()
                                    },
                                )
                            }
                        }
                    }
                }
                banner?.let { text ->
                    Text(text, color = chrome.onPage, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                }
                RefreshBanner(podcasts, onRetryFailed = viewModel::retryFailed)
                StatusBanner(
                    status = status,
                    syncOffDismissed = syncOffDismissed,
                    onRetry = { viewModel.onForeground() },
                    onDismissSyncOff = viewModel::dismissSyncOffBanner,
                )
                if (podcasts.isNotEmpty() || continueRows.isNotEmpty()) GestureHint(Modifier.padding(horizontal = 16.dp))
                when {
                    status.syncing && podcasts.isEmpty() && continueRows.isEmpty() -> LoadingState("Abos werden geholt …")
                    podcasts.isEmpty() && continueRows.isEmpty() -> EmptyLibrary { showAdd = true }
                    else -> LibraryList(
                        continueRows = continueRows,
                        podcasts = podcasts,
                        onContinue = { key ->
                            viewModel.play(key)
                            onOpenPlayer(key)
                        },
                        onOpenPodcast = { id ->
                            if (selection.active) selection.toggle(id) else onOpenPodcast(id)
                        },
                        onLongPressPodcast = { selection.start(it) },
                        selecting = selection.active,
                        selected = selection.keys,
                        onRetryFeed = viewModel::retryFeed,
                    )
                }
            }
        }
    }

    if (confirmUnsubscribe) {
        FrameAlertDialog(
            onDismissRequest = { confirmUnsubscribe = false },
            title = "${selection.keys.size} Abos entfernen?",
            confirm = {
                FrameButton("Entfernen", onClick = {
                    viewModel.unsubscribeMany(selection.keys.toList())
                    selection.clear()
                    confirmUnsubscribe = false
                }, modifier = Modifier.width(140.dp))
            },
            dismiss = {
                FrameButton("Abbrechen", onClick = { confirmUnsubscribe = false }, primary = false, modifier = Modifier.width(140.dp))
            },
            text = { Text("Die Feeds verschwinden auf diesem Gerät und, sobald das Netz da ist, auch auf dem Server.", color = chrome.muted) },
        )
    }
    if (showAdd) {
        AddFeedDialog(
            state = subscribe,
            indexEnabled = indexEnabled,
            hits = hits,
            onSearch = viewModel::searchPodcasts,
            onDismiss = {
                showAdd = false
                viewModel.dismissSubscribeError()
            },
            onSubmit = viewModel::subscribe,
        )
    }
}

@Composable
private fun StatusBanner(
    status: SyncStatus,
    syncOffDismissed: Boolean,
    onRetry: () -> Unit,
    onDismissSyncOff: () -> Unit,
) {
    val chrome = LocalChrome.current
    val text = when {
        !status.configured && !syncOffDismissed -> "Sync aus. Alles läuft lokal. Ein eigener Server gleicht Telefon und Auto ab."
        !status.configured -> null
        status.lastError != null -> status.lastError
        status.pending > 0 -> "Offline: ${status.pending} Position${if (status.pending == 1) "" else "en"} wartet auf Netz."
        else -> null
    } ?: return
    FrameCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = chrome.muted, modifier = Modifier.weight(1f))
            if (!status.configured) {
                FrameTile(onClick = onDismissSyncOff, size = 40.dp) {
                    Text("×", color = chrome.onPage, style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        if (status.configured && status.lastError != null) {
            FrameButton("Erneut versuchen", onClick = onRetry, primary = false, modifier = Modifier.padding(top = 10.dp).fillMaxWidth())
        }
    }
}

@Composable
private fun RefreshBanner(podcasts: List<PodcastEntity>, onRetryFailed: () -> Unit) {
    val chrome = LocalChrome.current
    val waiting = podcasts.count {
        it.refreshStatus == FeedRefresh.PENDING || it.refreshStatus == FeedRefresh.LOADING
    }
    val failed = podcasts.count { it.refreshStatus == FeedRefresh.FAILED }
    if (podcasts.isEmpty() || (waiting == 0 && failed == 0)) return
    FrameCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()) {
        if (waiting > 0) {
            val done = podcasts.size - waiting
            Text("Folgen laden… $done/${podcasts.size}", color = chrome.onPage, style = MaterialTheme.typography.bodyMedium)
            FrameProgress(
                fraction = done.toFloat() / podcasts.size.coerceAtLeast(1),
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (failed > 0) {
            Text(
                if (failed == 1) "1 Feed konnte nicht geladen werden" else "$failed Feeds konnten nicht geladen werden",
                color = chrome.error,
                modifier = Modifier.padding(top = 6.dp),
            )
            FrameButton("Erneut versuchen", onClick = onRetryFailed, primary = false, modifier = Modifier.padding(top = 10.dp).fillMaxWidth())
        }
    }
}

@Composable
private fun LoadingState(label: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = LocalChrome.current.accent)
        Spacer(Modifier.height(12.dp))
        Text(label, color = LocalChrome.current.onPage)
    }
}

@Composable
private fun EmptyLibrary(onAdd: () -> Unit) {
    val chrome = LocalChrome.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Noch kein Podcast", style = MaterialTheme.typography.headlineMedium, color = chrome.onPage)
        Spacer(Modifier.height(8.dp))
        Text(
            "Importiere eine OPML-Datei über Mehr oder füge einen Podcast hinzu.",
            style = MaterialTheme.typography.bodyLarge,
            color = chrome.muted,
        )
        Spacer(Modifier.height(16.dp))
        FrameButton("Podcast hinzufügen", onClick = onAdd, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        GestureHint(Modifier)
    }
}

@Composable
private fun LibraryList(
    continueRows: List<ContinueRow>,
    podcasts: List<PodcastEntity>,
    onContinue: (String) -> Unit,
    onOpenPodcast: (String) -> Unit,
    onLongPressPodcast: (String) -> Unit,
    selecting: Boolean,
    selected: Set<String>,
    onRetryFeed: (String) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (continueRows.isNotEmpty()) {
            item { FrameSectionTitle("Als Nächstes") }
            items(continueRows, key = { it.episodeKey }) { row ->
                ContinueCard(row, onClick = { onContinue(row.episodeKey) })
            }
        }
        item { FrameSectionTitle("Abos") }
        items(podcasts, key = { it.id }) { podcast ->
            ShowCard(
                podcast = podcast,
                selected = podcast.id in selected,
                selecting = selecting,
                onClick = { onOpenPodcast(podcast.id) },
                onLongPress = { onLongPressPodcast(podcast.id) },
                onRetry = if (podcast.refreshStatus == FeedRefresh.FAILED && !selecting) {
                    { onRetryFeed(podcast.id) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun ShowCard(
    podcast: PodcastEntity,
    selected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onRetry: (() -> Unit)?,
) {
    val chrome = LocalChrome.current
    SelectableRow(
        selected = selected,
        selecting = selecting,
        onClick = onClick,
        onLongPress = onLongPress,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(podcast.imageUrl, podcast.title, Modifier.size(56.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    podcast.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    color = chrome.onPage,
                )
                val failed = podcast.refreshStatus == FeedRefresh.FAILED
                val subtitle = when (podcast.refreshStatus) {
                    FeedRefresh.PENDING, FeedRefresh.LOADING -> "Folgen werden geladen"
                    FeedRefresh.FAILED -> podcast.refreshError ?: "Feed konnte nicht geladen werden"
                    else -> podcast.author ?: podcast.description
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (failed) chrome.error else chrome.muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (onRetry != null) {
                    FrameButton("Erneut", onClick = onRetry, primary = false, modifier = Modifier.padding(top = 8.dp).width(120.dp))
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = chrome.muted,
            )
        }
    }
}

@Composable
private fun ContinueCard(row: ContinueRow, onClick: () -> Unit) {
    val chrome = LocalChrome.current
    FrameCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(row.imageUrl, row.podcastTitle, Modifier.size(64.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(row.episodeTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = chrome.onPage)
                Text(row.podcastTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, color = chrome.muted)
                Spacer(Modifier.height(8.dp))
                val fraction = if (row.durationMs > 0) (row.positionMs.toFloat() / row.durationMs).coerceIn(0f, 1f) else 0f
                FrameProgress(fraction)
                Text(
                    "${formatClock(row.positionMs)} von ${if (row.durationMs > 0) formatClock(row.durationMs) else "?"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = chrome.muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
fun PodcastRow(podcast: PodcastEntity, onClick: () -> Unit, onRetry: (() -> Unit)? = null) {
    val chrome = LocalChrome.current
    FrameCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(podcast.imageUrl, podcast.title, Modifier.size(56.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(podcast.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = chrome.onPage)
                val failed = podcast.refreshStatus == FeedRefresh.FAILED
                val subtitle = when (podcast.refreshStatus) {
                    FeedRefresh.PENDING, FeedRefresh.LOADING -> "Folgen werden geladen"
                    FeedRefresh.FAILED -> podcast.refreshError ?: "Feed konnte nicht geladen werden"
                    else -> podcast.author ?: podcast.description
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (failed) chrome.error else chrome.muted,
                    )
                }
            }
            if (onRetry != null) {
                FrameButton("Erneut", onClick = onRetry, primary = false, modifier = Modifier.width(110.dp))
            }
        }
    }
}

@Composable
fun Artwork(url: String?, title: String, modifier: Modifier = Modifier) {
    val chrome = LocalChrome.current
    val shape = RoundedCornerShape(12.dp)
    val framed = modifier
        .clip(shape)
        .background(chrome.tile)
    if (url.isNullOrBlank()) {
        Box(framed, contentAlignment = Alignment.Center) {
            Text(title.take(1).uppercase(), color = chrome.accent)
        }
    } else {
        val context = LocalContext.current
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(url)
                .size(256)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .crossfade(false)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = framed,
        )
    }
}

@Composable
private fun AddFeedDialog(
    state: SubscribeState,
    indexEnabled: Boolean,
    hits: List<PodcastHit>,
    onSearch: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val chrome = LocalChrome.current
    var url by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var sawLoading by remember { mutableStateOf(false) }
    val loading = state is SubscribeState.Loading
    LaunchedEffect(state) {
        if (state is SubscribeState.Loading) sawLoading = true
        if (sawLoading && state is SubscribeState.Idle) onDismiss()
    }
    FrameAlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = "Podcast hinzufügen",
        confirm = {
            FrameButton(
                "Abonnieren",
                onClick = { onSubmit(url) },
                enabled = !loading && url.isNotBlank(),
                modifier = Modifier.width(150.dp),
            )
        },
        dismiss = {
            FrameButton("Schließen", onClick = onDismiss, primary = false, enabled = !loading, modifier = Modifier.width(130.dp))
        },
        text = {
            Column {
                if (indexEnabled) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            onSearch(it)
                        },
                        singleLine = true,
                        label = { Text("Suchen") },
                        enabled = !loading,
                        colors = chromeFieldColors(),
                    )
                    hits.take(8).forEach { hit ->
                        FrameButton(
                            listOf(hit.title, hit.author).filter { !it.isNullOrBlank() }.joinToString(" · "),
                            onClick = { onSubmit(hit.url) },
                            primary = false,
                            enabled = !loading,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    Text(
                        "Die Podcast-Index-Suche ist aus. Schlüssel und Secret stehen in den Einstellungen. Eine RSS-Adresse geht auch ohne.",
                        color = chrome.muted,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Text("Oder die Adresse des Feeds, zum Beispiel https://example.com/feed.xml", color = chrome.onPage)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    label = { Text("Feed-URL") },
                    enabled = !loading,
                    colors = chromeFieldColors(),
                )
                if (state is SubscribeState.Error) {
                    Spacer(Modifier.height(8.dp))
                    Text(state.message, color = chrome.error)
                }
                if (loading) {
                    Spacer(Modifier.height(12.dp))
                    FrameProgress(0.4f)
                }
            }
        },
    )
}

@Composable
fun MiniPlayer(
    snapshot: PlayerSnapshot,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (snapshot.episodeKey.isNullOrBlank()) return
    val chrome = LocalChrome.current
    val fraction = if (snapshot.durationMs > 0) {
        (snapshot.positionMs.toFloat() / snapshot.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = CardShape,
        color = chrome.card,
        contentColor = chrome.onPage,
        border = BorderStroke(Hairline, chrome.frame),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.padding(12.dp)) {
            FrameProgress(fraction)
            Row(
                modifier = Modifier.padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(snapshot.artworkUri, snapshot.title, Modifier.size(46.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(snapshot.title.ifBlank { "Wiedergabe" }, maxLines = 1, overflow = TextOverflow.Ellipsis, color = chrome.onPage)
                    Text(
                        listOf(snapshot.artist, "${formatClock(snapshot.positionMs)} / ${if (snapshot.durationMs > 0) formatClock(snapshot.durationMs) else "–"}")
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = chrome.muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                FrameTile(onClick = onToggle, selected = true) {
                    Icon(
                        if (snapshot.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (snapshot.isPlaying) "Pause" else "Wiedergabe",
                        tint = chrome.accent,
                    )
                }
            }
        }
    }
}
