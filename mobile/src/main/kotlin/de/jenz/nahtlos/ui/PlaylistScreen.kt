package de.jenz.nahtlos.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.jenz.nahtlos.core.library.EpisodeCommands
import de.jenz.nahtlos.core.library.Reversible
import de.jenz.nahtlos.core.playlist.DownloadStore
import de.jenz.nahtlos.core.playlist.PlaylistRepository
import de.jenz.nahtlos.core.sync.SettingsStore
import de.jenz.nahtlos.feed.EpisodeHorizon
import de.jenz.nahtlos.playlist.PlaylistClock
import de.jenz.nahtlos.playback.SwipeAction
import de.jenz.nahtlos.playlist.PlaylistSort
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val playlists: PlaylistRepository,
    private val commands: EpisodeCommands,
    downloadsStore: DownloadStore,
    settingsStore: SettingsStore,
    player: de.jenz.nahtlos.core.playback.PlayerConnection,
) : ViewModel() {
    val playback = player.state
    val settings = settingsStore.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settingsStore.read())
    private val _undo = MutableSharedFlow<Reversible>(extraBufferCapacity = 1)
    val undo = _undo.asSharedFlow()
    val playlist = playlists.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), de.jenz.nahtlos.playlist.ListeningPlaylist())
    val played = playlists.observePlayed().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val downloads = playlists.observeDownloads().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val transfers = downloadsStore.observeTransfers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()

    fun generate(sinceEpochMs: Long) {
        viewModelScope.launch {
            _notice.value = playlists.createFromDate(sinceEpochMs, playlist.value.sort).message
        }
    }

    fun refresh() {
        viewModelScope.launch { _notice.value = playlists.refresh().message }
    }

    fun toggleSort() {
        val next = if (playlist.value.sort == PlaylistSort.OLDEST_FIRST) PlaylistSort.NEWEST_FIRST else PlaylistSort.OLDEST_FIRST
        viewModelScope.launch { playlists.setSort(next) }
    }

    fun reorder(keys: List<String>) {
        viewModelScope.launch { playlists.reorder(keys) }
    }

    fun act(action: SwipeAction, keys: List<String>) {
        viewModelScope.launch { commands.run(action, keys)?.let { _undo.emit(it) } }
    }

    fun setRemoveWhenFinished(enabled: Boolean) {
        viewModelScope.launch { playlists.setRemoveWhenFinished(enabled) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistScreen(
    onBack: () -> Unit,
    onPlay: (String) -> Unit,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val played by viewModel.played.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val chrome = LocalChrome.current
    val horizonDays = EpisodeHorizon.fromId(settings.episodeHorizonId).days ?: 28
    val selection = rememberSelection()
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    UndoEffect(viewModel.undo, snackbar)
    var since by remember(playlist.sinceEpochMs, horizonDays) {
        mutableLongStateOf(
            if (playlist.sinceEpochMs > 0) playlist.sinceEpochMs else PlaylistClock.daysAgoStart(horizonDays),
        )
    }
    var showPicker by remember { mutableStateOf(false) }
    val picker = rememberDatePickerState(initialSelectedDateMillis = since)
    Scaffold(
        containerColor = chrome.page,
        topBar = {
            FrameTopBar(
                title = "Playlist",
                onBack = onBack,
                back = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück", tint = chrome.onPage) },
            )
        },
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
        bottomBar = {
            if (selection.active) {
                Column(Modifier.navigationBarsPadding()) {
                    EpisodeSelectionBar(
                        keys = selection.keys,
                        played = played,
                        inPlaylist = playlist.items.map { it.episodeKey }.toSet(),
                        downloaded = downloads,
                        onAll = { selection.all(playlist.items.map { it.episodeKey }) },
                        onNone = { selection.clear() },
                        onAction = { action, keys ->
                            viewModel.act(action, keys)
                            selection.clear()
                        },
                    )
                }
            }
        },
    ) { padding ->
        val dragging = remember { mutableStateOf(false) }
        val pendingKeys = remember { mutableStateOf<List<String>?>(null) }
        val latestKeys = remember { mutableStateOf(playlist.items.map { it.episodeKey }) }
        latestKeys.value = playlist.items.map { it.episodeKey }
        val order = remember { mutableStateListOf<de.jenz.nahtlos.playlist.PlaylistEntry>() }
        if (order.isEmpty() && playlist.items.isNotEmpty() && pendingKeys.value == null && !dragging.value) {
            order.addAll(playlist.items)
        }
        LaunchedEffect(playlist.items) {
            val remote = playlist.items.map { it.episodeKey }
            val waiting = pendingKeys.value
            if (waiting != null && remote != waiting) return@LaunchedEffect
            pendingKeys.value = null
            if (dragging.value) return@LaunchedEffect
            order.clear()
            order.addAll(playlist.items)
        }
        val listState = rememberLazyListState()
        val reorderState = rememberReorderableLazyListState(listState) { from, to ->
            val fromIndex = order.indexOfFirst { it.episodeKey == from.key }
            val toIndex = order.indexOfFirst { it.episodeKey == to.key }
            if (fromIndex >= 0 && toIndex >= 0) {
                order.add(toIndex, order.removeAt(fromIndex))
            }
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(padding)) {
            item(key = "playlist-controls") {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    FrameCard(Modifier.fillMaxWidth()) {
                        Text(
                            "Alle neuen Folgen der Abos seit einem Datum. Die Reihenfolge geht mit aufs Auto, und nach dem Ende startet die nächste Folge.",
                            color = chrome.muted,
                        )
                        FrameButton("Seit ${formatDate(since)}", onClick = { showPicker = true }, primary = false, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                        notice?.let { text ->
                            Text(text, color = chrome.onPage, modifier = Modifier.padding(top = 8.dp))
                        }
                        FrameButton("Erzeugen", onClick = { viewModel.generate(since) }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                        FrameButton("Neue Folgen dazu", onClick = viewModel::refresh, primary = false, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        FrameButton(
                            if (playlist.sort == PlaylistSort.OLDEST_FIRST) "Älteste zuerst" else "Neueste zuerst",
                            onClick = viewModel::toggleSort,
                            primary = false,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                    FrameSwitchRow(
                        label = "Fertige Folgen aus der Playlist nehmen",
                        checked = playlist.removeWhenFinished,
                        onCheckedChange = viewModel::setRemoveWhenFinished,
                    )
                    if (order.isEmpty()) {
                        Text(
                            "Noch keine Folgen. Wähle ein Datum und tippe auf „Erzeugen“, oder öffne einen Podcast und nimm eine Folge in die Playlist. Langes Drücken wählt mehrere.",
                            modifier = Modifier.padding(top = 4.dp),
                            color = chrome.muted,
                        )
                    } else {
                        Text(
                            "Am Griff links ziehen sortiert. Langes Drücken startet die Auswahl, dann erscheinen die passenden Aktionen als Icons.",
                            modifier = Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = chrome.muted,
                        )
                    }
                }
            }
            items(order, key = { it.episodeKey }) { item ->
                    ReorderableItem(reorderState, key = item.episodeKey, enabled = !selection.active) { _ ->
                            SelectableRow(
                                selected = item.episodeKey in selection.keys,
                                selecting = selection.active,
                                onClick = {
                                    if (selection.active) selection.toggle(item.episodeKey) else onPlay(item.episodeKey)
                                },
                                onLongPress = { selection.start(item.episodeKey) },
                                playing = item.episodeKey == playback.episodeKey,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Filled.DragIndicator,
                                        contentDescription = "Reihenfolge ändern",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .draggableHandle(
                                                enabled = !selection.active,
                                                onDragStarted = { dragging.value = true },
                                                onDragStopped = {
                                                    val keys = order.map { it.episodeKey }
                                                    dragging.value = false
                                                    if (keys == latestKeys.value) {
                                                        pendingKeys.value = null
                                                    } else {
                                                        pendingKeys.value = keys
                                                        viewModel.reorder(keys)
                                                    }
                                                },
                                            )
                                            .size(48.dp)
                                            .padding(12.dp),
                                    )
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(item.title.ifBlank { item.episodeKey }, maxLines = 2, overflow = TextOverflow.Ellipsis, color = chrome.onPage)
                                        Text(
                                            listOf(item.podcastTitle, formatDate(item.publishedAt)).filter { it.isNotBlank() }.joinToString(" · "),
                                            color = chrome.muted,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        DownloadMark(
                                            onDevice = item.episodeKey in downloads,
                                            transfer = transfers[item.episodeKey],
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                    }
                                    if (!selection.active) {
                                        EpisodeActionMenuButton(
                                            played = item.episodeKey in played,
                                            inPlaylist = true,
                                            downloaded = item.episodeKey in downloads,
                                            onAction = { action -> viewModel.act(action, listOf(item.episodeKey)) },
                                        )
                                    }
                                    LabeledIconButton(label = "Abspielen", onClick = { onPlay(item.episodeKey) }) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = "Abspielen")
                                    }
                                }
                            }
                    }
                }
            }
        }
    }
    if (showPicker) {
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                FrameButton("Übernehmen", onClick = {
                    picker.selectedDateMillis?.let { selected ->
                        since = PlaylistClock.fromPickerUtc(selected)
                    }
                    showPicker = false
                }, modifier = Modifier.widthIn(min = 140.dp))
            },
            dismissButton = { FrameButton("Abbrechen", onClick = { showPicker = false }, primary = false, modifier = Modifier.widthIn(min = 130.dp)) },
        ) {
            DatePicker(state = picker)
        }
    }
}
