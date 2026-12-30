package de.jenz.nahtlos.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.jenz.nahtlos.core.transfer.PhoneLibraryTransfer
import de.jenz.nahtlos.core.transfer.PhoneSendProgress
import de.jenz.nahtlos.transfer.LibraryTransfer
import de.jenz.nahtlos.transfer.TransferException
import de.jenz.nahtlos.transfer.TransferOffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SendToCarUi(
    val subscriptions: Int = 0,
    val playlist: Int = 0,
    val phase: String = "idle",
    val encrypted: Boolean = false,
    val published: String = "",
    val waiting: Boolean = false,
    val confirmed: Boolean = false,
    val message: String = "",
)

@HiltViewModel
class SendToCarViewModel @Inject constructor(
    private val transfer: PhoneLibraryTransfer,
) : ViewModel() {
    private val _ui = MutableStateFlow(SendToCarUi())
    val ui: StateFlow<SendToCarUi> = _ui.asStateFlow()
    private var job: Job? = null
    private var offer: TransferOffer? = null

    init {
        viewModelScope.launch { refreshCounts() }
    }

    suspend fun refreshCounts() {
        val snap = transfer.snapshot()
        _ui.value = _ui.value.copy(subscriptions = snap.subscriptions.size, playlist = snap.playlist.size)
    }

    fun onQr(raw: String) {
        if (_ui.value.phase == "sending" || _ui.value.phase == "done") return
        val parsed = try {
            LibraryTransfer.decodeQr(raw)
        } catch (error: TransferException) {
            _ui.value = _ui.value.copy(phase = "error", message = error.message ?: "Code ungültig")
            return
        } catch (_: Exception) {
            _ui.value = _ui.value.copy(phase = "error", message = "Das ist kein Übertragungs-Code vom Auto.")
            return
        }
        offer = parsed
        startSend(parsed)
    }

    fun cancel() {
        job?.cancel()
        offer = null
        _ui.value = _ui.value.copy(phase = "idle", encrypted = false, published = "", waiting = false, confirmed = false, message = "")
        viewModelScope.launch { refreshCounts() }
    }

    private fun startSend(parsed: TransferOffer) {
        job?.cancel()
        job = viewModelScope.launch {
            _ui.value = _ui.value.copy(phase = "sending", encrypted = false, published = "", waiting = false, confirmed = false, message = "")
            try {
                val receipt = transfer.send(parsed) { progress ->
                    _ui.value = when (progress) {
                        PhoneSendProgress.Encrypting -> _ui.value.copy(encrypted = true)
                        is PhoneSendProgress.Published -> _ui.value.copy(
                            encrypted = true,
                            published = "${progress.acceptedRelays}/${progress.relayCount}",
                        )
                        PhoneSendProgress.WaitingReceipt -> _ui.value.copy(encrypted = true, waiting = true)
                    }
                }
                _ui.value = _ui.value.copy(
                    phase = "done",
                    encrypted = true,
                    waiting = false,
                    confirmed = true,
                    subscriptions = receipt.subscriptions,
                    playlist = receipt.playlist,
                    message = "Übernommen: ${receipt.subscriptions} Abos, ${receipt.playlist} Folgen in der Playlist",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _ui.value = _ui.value.copy(
                    phase = "error",
                    waiting = false,
                    message = error.message ?: "Senden fehlgeschlagen",
                )
            }
        }
    }
}

@Composable
fun SendToCarScreen(
    onBack: () -> Unit,
    viewModel: SendToCarViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val chrome = LocalChrome.current
    var showCamera by remember { mutableStateOf(false) }
    var cameraGranted by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraGranted = granted
        showCamera = granted
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.cancel() }
    }
    Scaffold(
        containerColor = chrome.page,
        topBar = {
            FrameTopBar(
                title = "Ans Auto senden",
                onBack = onBack,
                back = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück", tint = chrome.onPage) },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                "Überträgt deine Abos und die Playlist einmalig ans Auto. Ohne Server, verschlüsselt über Nostr.",
                color = chrome.onPage,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(16.dp))
            if (ui.phase == "idle" || ui.phase == "error") {
                Text("Inhalt", style = MaterialTheme.typography.titleMedium, color = chrome.onPage)
                Spacer(Modifier.height(8.dp))
                ContentCard("Abos (${ui.subscriptions})", "Deine abonnierten Podcasts")
                Spacer(Modifier.height(8.dp))
                ContentCard("Playlist (${ui.playlist} Folgen)", "Die Folgen deiner Playlist")
                Text(
                    "Abos und Playlist werden immer gemeinsam übertragen.",
                    color = chrome.muted,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Spacer(Modifier.height(12.dp))
                FrameCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.DirectionsCar, contentDescription = null, tint = chrome.accent, modifier = Modifier.size(28.dp))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("Wird im Auto ergänzt", color = chrome.onPage, style = MaterialTheme.typography.titleSmall)
                            Text("Das Auto übernimmt die Inhalte zusätzlich. Vorhandenes bleibt erhalten.", color = chrome.muted)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Surface(
                    onClick = {
                        if (cameraGranted) showCamera = true else permission.launch(Manifest.permission.CAMERA)
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = TileShape,
                    color = chrome.cardSelected,
                    border = BorderStroke(1.5.dp, chrome.accent),
                ) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Code im Auto scannen",
                            color = chrome.accent,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
                Text(
                    "Scanne den Code, den das Auto anzeigt.",
                    color = chrome.muted,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (showCamera && cameraGranted) {
                    Spacer(Modifier.height(12.dp))
                    QrScanner(onResult = { value ->
                        showCamera = false
                        viewModel.onQr(value)
                    })
                }
                if (ui.phase == "error") {
                    Text(ui.message, color = chrome.error, modifier = Modifier.padding(top = 12.dp))
                }
            } else {
                Text(
                    "Abos (${ui.subscriptions}) | Playlist (${ui.playlist} Folgen)",
                    color = chrome.onPage,
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(16.dp))
                Text("Fortschritt", style = MaterialTheme.typography.titleMedium, color = chrome.onPage)
                ProgressLine("Verschlüsselt", done = ui.encrypted, active = ui.phase == "sending" && !ui.encrypted)
                ProgressLine(
                    if (ui.published.isBlank()) "An Relay gesendet" else "An Relay gesendet (${ui.published})",
                    done = ui.published.isNotBlank() && ui.waiting || ui.confirmed,
                    active = ui.encrypted && ui.published.isBlank() && ui.phase == "sending",
                )
                ProgressLine(
                    if (ui.confirmed) "Auto bestätigt" else "Auto bestätigt",
                    done = ui.confirmed,
                    active = ui.waiting,
                    detail = if (ui.waiting) "Warte auf Bestätigung …" else null,
                )
                if (ui.phase == "done") {
                    Text(ui.message, color = chrome.accent, modifier = Modifier.padding(top = 12.dp))
                    FrameButton("Fertig", onClick = onBack, modifier = Modifier.padding(top = 16.dp).fillMaxWidth())
                } else {
                    FrameButton("Abbrechen", onClick = {
                        viewModel.cancel()
                    }, primary = false, modifier = Modifier.padding(top = 16.dp).fillMaxWidth())
                }
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = chrome.muted, modifier = Modifier.size(16.dp))
                    Text(
                        "Einmal-Schlüssel, wird danach verworfen.",
                        color = chrome.muted,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContentCard(title: String, subtitle: String) {
    val chrome = LocalChrome.current
    FrameCard(Modifier.fillMaxWidth(), selected = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = chrome.accent)
            Column(Modifier.padding(start = 10.dp)) {
                Text(title, color = chrome.onPage, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, color = chrome.muted)
            }
        }
    }
}

@Composable
private fun ProgressLine(label: String, done: Boolean, active: Boolean, detail: String? = null) {
    val chrome = LocalChrome.current
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            done -> Icon(Icons.Filled.Check, contentDescription = null, tint = chrome.accent)
            active -> CircularProgressIndicator(Modifier.size(18.dp), color = chrome.accent, strokeWidth = 2.dp)
            else -> Spacer(Modifier.size(18.dp))
        }
        Column(Modifier.padding(start = 10.dp)) {
            Text(label, color = chrome.onPage)
            if (!detail.isNullOrBlank()) Text(detail, color = chrome.muted)
        }
    }
}
