package de.jenz.nahtlos.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.jenz.nahtlos.core.db.DownloadRow
import de.jenz.nahtlos.core.library.EpisodeCommands
import de.jenz.nahtlos.core.playlist.PlaylistRepository
import de.jenz.nahtlos.core.library.Reversible
import de.jenz.nahtlos.core.playlist.DownloadStore
import de.jenz.nahtlos.playback.SwipeAction
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    downloads: DownloadStore,
    private val commands: EpisodeCommands,
    playlists: PlaylistRepository,
    player: de.jenz.nahtlos.core.playback.PlayerConnection,
) : ViewModel() {
    val playback = player.state
    val rows = downloads.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val playlistKeys = playlists.observe().map { playlist -> playlist.items.map { it.episodeKey }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val played = playlists.observePlayed()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    private val _undo = MutableSharedFlow<Reversible>(extraBufferCapacity = 1)
    val undo = _undo.asSharedFlow()

    fun act(action: SwipeAction, keys: List<String>) {
        viewModelScope.launch { commands.run(action, keys)?.let { _undo.emit(it) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onPlay: (String) -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val playlistKeys by viewModel.playlistKeys.collectAsStateWithLifecycle()
    val played by viewModel.played.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val chrome = LocalChrome.current
    val downloaded = rows.map { it.episodeKey }.toSet()
    val selection = rememberSelection()
    val snackbar = remember { SnackbarHostState() }
    UndoEffect(viewModel.undo, snackbar)
    Scaffold(
        containerColor = chrome.page,
        topBar = {
            FrameTopBar(
                title = if (selection.active) "${selection.keys.size} ausgewählt" else "Downloads",
                onBack = { if (selection.active) selection.clear() else onBack() },
                back = {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (selection.active) "Auswahl aufheben" else "Zurück",
                        tint = chrome.onPage,
                    )
                },
            ) {
                if (selection.active) {
                    FrameChip("Alle", selected = false, onClick = { selection.all(rows.map { it.episodeKey }) })
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (selection.active) {
                Column(Modifier.navigationBarsPadding()) {
                    EpisodeSelectionBar(
                        keys = selection.keys,
                        played = played,
                        inPlaylist = playlistKeys,
                        downloaded = downloaded,
                        onAll = { selection.all(rows.map { it.episodeKey }) },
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
        if (rows.isEmpty()) {
            Column(Modifier.padding(padding).padding(16.dp)) {
                FrameCard(Modifier.fillMaxWidth()) {
                    Text("Keine gespeicherten Folgen.", color = chrome.onPage)
                    Text(
                        "Folgen aus der Playlist lädt das Handy von selbst. Eine Datei löschst du per langem Drücken.",
                        color = chrome.muted,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                items(rows, key = { it.episodeKey }) { row ->
                    DownloadLine(
                        row = row,
                        selection = selection,
                        played = row.episodeKey in played,
                        inPlaylist = row.episodeKey in playlistKeys,
                        playing = row.episodeKey == playback.episodeKey,
                        onPlay = onPlay,
                        onAction = { action -> viewModel.act(action, listOf(row.episodeKey)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadLine(
    row: DownloadRow,
    selection: SelectionState,
    played: Boolean,
    inPlaylist: Boolean,
    playing: Boolean,
    onPlay: (String) -> Unit,
    onAction: (SwipeAction) -> Unit,
) {
    val chrome = LocalChrome.current
    SelectableRow(
        selected = row.episodeKey in selection.keys,
        selecting = selection.active,
        onClick = { if (selection.active) selection.toggle(row.episodeKey) else onPlay(row.episodeKey) },
        onLongPress = { selection.start(row.episodeKey) },
        playing = playing,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 12.dp)) {
                Text(row.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = chrome.onPage)
                Text(
                    listOf(row.podcastTitle, "${row.bytes / 1024 / 1024} MB").filter { it.isNotBlank() }.joinToString(" · "),
                    color = chrome.muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (!selection.active) {
                EpisodeActionMenuButton(
                    played = played,
                    inPlaylist = inPlaylist,
                    downloaded = true,
                    onAction = onAction,
                )
            }
        }
    }
}
