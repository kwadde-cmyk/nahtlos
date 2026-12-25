package de.jenz.nahtlos.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.core.CrashLog
import de.jenz.nahtlos.core.PlaybackLog
import de.jenz.nahtlos.core.Payments
import de.jenz.nahtlos.core.SettingsUi
import de.jenz.nahtlos.core.SettingsViewModel
import de.jenz.nahtlos.feed.EpisodeHorizon
import de.jenz.nahtlos.playback.PlaybackCachePolicy
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun HorizonChoices(selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        EpisodeHorizon.entries.forEach { option ->
            TextButton(onClick = { onSelect(option.id) }) {
                Text(if (option.id == selected) "● ${option.label}" else option.label)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenPairing: () -> Unit = {},
    onOpenBoosts: () -> Unit = {},
    wide: Boolean = false,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Sync", "Nostr", "Wallet", "Wiedergabe", "Logs")
    val state by viewModel.state.collectAsStateWithLifecycle()
    var url by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var token by remember(state.token) { mutableStateOf(state.token) }
    var buffer by remember(state.bufferAheadMinutes) { mutableIntStateOf(state.bufferAheadMinutes) }
    var unmetered by remember(state.downloadOnUnmeteredOnly) { mutableStateOf(state.downloadOnUnmeteredOnly) }
    var limit by remember(state.downloadLimitMb) { mutableStateOf(state.downloadLimitMb.toString()) }
    var deleteHours by remember(state.deletePlayedAfterHours) { mutableStateOf(state.deletePlayedAfterHours.toString()) }
    var horizon by remember(state.episodeHorizonId) { mutableStateOf(state.episodeHorizonId) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var crash by remember { mutableStateOf<String?>(null) }
    var diagnose by remember { mutableStateOf<String?>(null) }
    var playbackLog by remember { mutableStateOf<String?>(null) }
    val remote by viewModel.remoteDiagnose.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        crash = withContext(Dispatchers.IO) { CrashLog.read(context) }
        diagnose = withContext(Dispatchers.IO) { AppLog.read(context) }
        playbackLog = withContext(Dispatchers.IO) { PlaybackLog.read(context) }
    }
    LaunchedEffect(viewModel) {
        viewModel.notice.collectLatest { message -> snackbar.showSnackbar(message) }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (wide) "Nahtlos Auto" else "Einstellungen") },
                navigationIcon = {
                    if (!wide) {
                        LabeledIconButton(label = "Zurück", onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = { Text(title, fontSize = 13.sp) },
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (wide) 48.dp else 20.dp, vertical = 12.dp)
                    .widthIn(max = 720.dp),
            ) {
                when (tab) {
                    0 -> SyncTabContent(
                        state = state,
                        viewModel = viewModel,
                        url = url,
                        onUrl = { url = it },
                        token = token,
                        onToken = { token = it },
                        buffer = buffer,
                        unmetered = unmetered,
                        limit = limit,
                        deleteHours = deleteHours,
                        wide = wide,
                        onOpenPairing = onOpenPairing,
                    )
                    1 -> NostrTabContent()
                    2 -> WalletTabContent(
                        onOpenBoosts = onOpenBoosts,
                        onNotice = { message -> scope.launch { snackbar.showSnackbar(message) } },
                    )
                    3 -> PlaybackTabContent(
                        state = state,
                        viewModel = viewModel,
                        url = url,
                        token = token,
                        buffer = buffer,
                        onBuffer = { buffer = it },
                        unmetered = unmetered,
                        onUnmetered = { unmetered = it },
                        limit = limit,
                        onLimit = { limit = it },
                        deleteHours = deleteHours,
                        onDeleteHours = { deleteHours = it },
                        horizon = horizon,
                        onHorizon = { horizon = it },
                    )
                    4 -> LogsTabContent(
                        diagnose = diagnose,
                        crash = crash,
                        playbackLog = playbackLog,
                        remote = remote,
                        viewModel = viewModel,
                        onCleared = {
                            diagnose = null
                            crash = null
                            playbackLog = null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncTabContent(
    state: SettingsUi,
    viewModel: SettingsViewModel,
    url: String,
    onUrl: (String) -> Unit,
    token: String,
    onToken: (String) -> Unit,
    buffer: Int,
    unmetered: Boolean,
    limit: String,
    deleteHours: String,
    wide: Boolean,
    onOpenPairing: () -> Unit,
) {
    val context = LocalContext.current
    Text("Sync", style = MaterialTheme.typography.headlineSmall)
    Text(
        "Phone und Auto teilen sich die Wiedergabeposition. Beim Pausieren wird sie hochgeladen, beim Start im Auto geholt. Der neuere Zeitstempel gewinnt — beide Uhren sollten stimmen.",
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = 8.dp),
    )
    OutlinedTextField(
        value = url,
        onValueChange = onUrl,
        label = { Text("Server-URL") },
        placeholder = { Text("http://192.168.1.20:8787") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
    OutlinedTextField(
        value = token,
        onValueChange = onToken,
        label = { Text("Token") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    if (url.isNotBlank() && !url.trim().startsWith("http://") && !url.trim().startsWith("https://")) {
        Text(
            "Die URL muss mit http:// oder https:// beginnen.",
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    Spacer(Modifier.height(8.dp))
    Text("Geräte-ID", style = MaterialTheme.typography.labelLarge)
    SelectionContainer {
        Text(state.deviceId.ifBlank { "…" }, fontFamily = FontFamily.Monospace)
    }
    if (!wide) {
        TextButton(onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Geräte-ID", state.deviceId))
        }) { Text("ID kopieren") }
    }
    Text(
        "Zuletzt synchronisiert: ${formatSyncTime(state.lastSyncAt)}" +
            if (state.pending > 0) " · ${state.pending} in der Warteschlange" else "",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
    state.message?.let { message ->
        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
    }
    Spacer(Modifier.height(16.dp))
    Button(
        onClick = {
            viewModel.syncNow(url, token, buffer, unmetered, limit.toIntOrNull() ?: 2048, deleteHours.toIntOrNull() ?: 24)
        },
        modifier = Modifier.fillMaxWidth().height(if (wide) 64.dp else 52.dp),
    ) { Text(if (state.syncing) "Synchronisiert …" else "Speichern und synchronisieren") }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(
        onClick = {
            viewModel.test(url, token, buffer, unmetered, limit.toIntOrNull() ?: 2048, deleteHours.toIntOrNull() ?: 24)
        },
        modifier = Modifier.fillMaxWidth().height(if (wide) 64.dp else 52.dp),
    ) { Text("Verbindung prüfen") }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(
        onClick = onOpenPairing,
        modifier = Modifier.fillMaxWidth().height(if (wide) 64.dp else 52.dp),
    ) { Text("Auto koppeln") }
    Spacer(Modifier.height(20.dp))
    Text(
        "Im Auto reicht dieselbe URL und dasselbe Token. Ohne Eintrag bleibt der Browse-Baum leer und bietet „Server einrichten“ an.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun NostrTabContent() {
    Text("Nostr", style = MaterialTheme.typography.headlineSmall)
    NostrSection()
}

@Composable
private fun WalletTabContent(
    onOpenBoosts: () -> Unit,
    onNotice: (String) -> Unit,
) {
    Text("Wallet", style = MaterialTheme.typography.headlineSmall)
    if (Payments.enabled) {
        WalletSection(
            onNotice = onNotice,
            onOpenHistory = onOpenBoosts,
        )
    } else {
        Text(
            "Zahlungen sind in diesem Build aus.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        Button(
            onClick = onOpenBoosts,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) { Text("Boost-Verlauf") }
    }
}

@Composable
private fun PlaybackTabContent(
    state: SettingsUi,
    viewModel: SettingsViewModel,
    url: String,
    token: String,
    buffer: Int,
    onBuffer: (Int) -> Unit,
    unmetered: Boolean,
    onUnmetered: (Boolean) -> Unit,
    limit: String,
    onLimit: (String) -> Unit,
    deleteHours: String,
    onDeleteHours: (String) -> Unit,
    horizon: String,
    onHorizon: (String) -> Unit,
) {
    Text("Wiedergabe", style = MaterialTheme.typography.headlineSmall)
    Text("Puffer für Funklöcher: $buffer Minuten", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
    Text(
        "So weit liest die Wiedergabe voraus und legt das Audio in einen Cache. Voreinstellung 10 Minuten. Wirkt sofort auf den Vorspul-Puffer; die Cache-Größe gilt ab dem nächsten Start des Players.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
    Slider(
        value = buffer.toFloat(),
        onValueChange = { onBuffer(it.roundToInt()) },
        valueRange = PlaybackCachePolicy.MIN_AHEAD_MINUTES.toFloat()..PlaybackCachePolicy.MAX_AHEAD_MINUTES.toFloat(),
        steps = PlaybackCachePolicy.MAX_AHEAD_MINUTES - PlaybackCachePolicy.MIN_AHEAD_MINUTES - 1,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    Text("Folgen nachladen für die letzten …", style = MaterialTheme.typography.titleSmall)
    Text(
        "Beim Aktualisieren werden ältere Folgen im Feed übersprungen. Was schon in der Playlist steht oder eine Position hat, bleibt.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
    HorizonChoices(horizon) { id ->
        onHorizon(id)
        viewModel.setEpisodeHorizon(id)
    }
    Text("Podcast Index", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
    Text(
        "Ohne Schlüssel und Secret bleibt die Suche aus. Die RSS-Adresse funktioniert weiter. Es wird nichts bezahlt und kein Wallet verbunden.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
    var indexKey by remember(state.podcastIndexKey) { mutableStateOf(state.podcastIndexKey) }
    var indexSecret by remember(state.podcastIndexSecret) { mutableStateOf(state.podcastIndexSecret) }
    OutlinedTextField(
        value = indexKey,
        onValueChange = { indexKey = it },
        label = { Text("API-Key") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    OutlinedTextField(
        value = indexSecret,
        onValueChange = { indexSecret = it },
        label = { Text("API-Secret") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    TextButton(onClick = { viewModel.saveIndex(indexKey, indexSecret) }) { Text("Schlüssel speichern") }
    Text("Wiedergabe", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
    Text(
        "Tempo ${"%.1f".format(state.playbackSpeed)}×, Sprung zurück ${state.skipBackSec}s, vor ${state.skipForwardSec}s. Pro Podcast lässt sich das im Player überschreiben.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
    Row {
        TextButton(onClick = { viewModel.nudgeSpeed(-1) }) { Text("Langsamer") }
        TextButton(onClick = { viewModel.nudgeSpeed(1) }) { Text("Schneller") }
        TextButton(onClick = { viewModel.nudgeSkip(back = true, delta = -5) }) { Text("−5s zurück") }
        TextButton(onClick = { viewModel.nudgeSkip(back = false, delta = 5) }) { Text("+5s vor") }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Downloads nur ohne Mobilfunk", modifier = Modifier.weight(1f))
        Switch(checked = unmetered, onCheckedChange = onUnmetered)
    }
    OutlinedTextField(
        value = limit,
        onValueChange = { onLimit(it.filter { char -> char.isDigit() }.take(6)) },
        label = { Text("Speicherlimit (MB)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = deleteHours,
        onValueChange = { onDeleteHours(it.filter { char -> char.isDigit() }.take(4)) },
        label = { Text("Gespieltes löschen nach Stunden") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = {
            viewModel.save(url, token, buffer, unmetered, limit.toIntOrNull() ?: 2048, deleteHours.toIntOrNull() ?: 24)
        },
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) { Text("Wiedergabe speichern") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogsTabContent(
    diagnose: String?,
    crash: String?,
    playbackLog: String?,
    remote: String?,
    viewModel: SettingsViewModel,
    onCleared: () -> Unit,
) {
    val context = LocalContext.current
    Text("Logs", style = MaterialTheme.typography.headlineSmall)
    val report = listOfNotNull(
        diagnose?.let { "Sync und Wiedergabe\n$it" },
        crash?.let { "Letzter Absturz\n$it" },
    ).joinToString("\n\n").ifBlank { null }
    val shareReport = listOfNotNull(
        report,
        playbackLog?.let { "Wiedergabe-Protokoll\n$it" },
    ).joinToString("\n\n").ifBlank { null }
    FlowRow(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
    ) {
        TextButton(
            onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Nahtlos Diagnose")
                    putExtra(Intent.EXTRA_TEXT, shareReport ?: playbackLog.orEmpty())
                }
                context.startActivity(Intent.createChooser(send, "Diagnose teilen"))
            },
            enabled = shareReport != null,
        ) { Text("Teilen") }
        TextButton(
            onClick = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("Nahtlos Diagnose", shareReport ?: playbackLog.orEmpty()))
            },
            enabled = shareReport != null,
        ) { Text("Kopieren") }
        TextButton(onClick = viewModel::pullDiagnose) { Text("Vom Auto holen") }
        if (report != null) {
            TextButton(onClick = { viewModel.pushDiagnose(report) }) { Text("Auf den Server") }
        }
        TextButton(
            onClick = {
                AppLog.clear(context)
                CrashLog.clear(context)
                PlaybackLog.clear(context)
                onCleared()
            },
            enabled = shareReport != null,
        ) { Text("Löschen") }
    }
    Text("Diagnose", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    Text(
        "Sync- und Wiedergabefehler stehen hier, auch ohne Logcat. Ein 404 auf /v1/playlist heißt: der Server auf dem Pi ist älter als die Playlist-Schnittstelle und sollte aktualisiert werden. Der Stand mit Gerätekopplung hat die Schnittstelle schon.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
    remote?.let { text ->
        Text("Vom Server", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        SelectionContainer {
            Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (report == null) {
        Text(
            "Noch nichts protokolliert.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    } else {
        SelectionContainer {
            Text(
                report,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    Text("Wiedergabe-Protokoll", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    if (playbackLog.isNullOrBlank()) {
        Text(
            "Noch nichts protokolliert.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    } else {
        SelectionContainer {
            Text(
                playbackLog,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
