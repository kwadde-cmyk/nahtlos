package de.jenz.nahtlos.automotive

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import dagger.hilt.android.lifecycle.HiltViewModel
import de.jenz.nahtlos.core.transfer.CarLibraryTransfer
import de.jenz.nahtlos.transfer.LibraryTransfer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CarReceiveUi(
    val phase: String = "idle",
    val qr: String = "",
    val remainingMs: Long = LibraryTransfer.SESSION_TTL_MS,
    val subscriptions: Int = 0,
    val playlist: Int = 0,
    val message: String = "",
)

@HiltViewModel
class CarReceiveViewModel @Inject constructor(
    private val transfer: CarLibraryTransfer,
) : ViewModel() {
    private val _ui = MutableStateFlow(CarReceiveUi())
    val ui: StateFlow<CarReceiveUi> = _ui.asStateFlow()
    private var job: Job? = null
    private var tick: Job? = null

    fun start() {
        job?.cancel()
        tick?.cancel()
        val offer = transfer.start()
        _ui.value = CarReceiveUi(phase = "waiting", qr = offer.qr, remainingMs = transfer.remainingMs())
        tick = viewModelScope.launch {
            while (true) {
                delay(500)
                val left = transfer.remainingMs()
                _ui.value = _ui.value.copy(remainingMs = left)
                if (left <= 0L && _ui.value.phase == "waiting") {
                    fail("Der Code ist abgelaufen.")
                    return@launch
                }
            }
        }
        job = viewModelScope.launch {
            try {
                val result = transfer.awaitAndImport()
                tick?.cancel()
                _ui.value = CarReceiveUi(
                    phase = "done",
                    subscriptions = result.subscriptions,
                    playlist = result.playlist,
                    message = "Übernommen: ${result.subscriptions} Abos, ${result.playlist} Folgen in der Playlist",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                fail(error.message ?: "Übernahme fehlgeschlagen")
            }
        }
    }

    fun cancel() {
        job?.cancel()
        tick?.cancel()
        transfer.wipe()
        _ui.value = CarReceiveUi()
    }

    private fun fail(message: String) {
        job?.cancel()
        tick?.cancel()
        transfer.wipe()
        _ui.value = CarReceiveUi(phase = "error", message = message)
    }
}

@Composable
fun CarReceiveScreen(
    onDone: () -> Unit,
    viewModel: CarReceiveViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        viewModel.start()
        onDispose { viewModel.cancel() }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Vom Telefon übernehmen", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
            Text(
                "Nur im Stand",
                color = HoppOrange,
                modifier = Modifier
                    .border(1.dp, HoppOrange, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        when (ui.phase) {
            "waiting" -> {
                if (ui.qr.isNotBlank()) {
                    val image = remember(ui.qr) { transferQr(ui.qr) }
                    Image(
                        bitmap = image,
                        contentDescription = "QR-Code für die Übernahme vom Telefon",
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .size(320.dp)
                            .align(Alignment.CenterHorizontally)
                            .background(androidx.compose.ui.graphics.Color(0xFF121212))
                            .padding(16.dp),
                    )
                }
                Text(
                    "Am Telefon: Mehr → Ans Auto senden → Code scannen",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = HoppOrange, strokeWidth = 2.dp)
                    Text(
                        "Warte auf Telefon … (läuft ab in ${formatRemain(ui.remainingMs)})",
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
                Text(
                    "Nur Abos und Playlist. Vorhandenes bleibt erhalten. Kein Server nötig.",
                    color = Muted,
                    modifier = Modifier.padding(top = 10.dp),
                )
                AutoActionButton(
                    label = "Abbrechen",
                    onClick = {
                        viewModel.cancel()
                        onDone()
                    },
                    modifier = Modifier.fillMaxWidth().height(64.dp).padding(top = 16.dp),
                    primary = false,
                )
            }
            "done" -> {
                Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = HoppOrange,
                        modifier = Modifier
                            .size(48.dp)
                            .border(2.dp, HoppOrange, CircleShape)
                            .padding(8.dp),
                    )
                    Text(ui.message, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 12.dp))
                }
                DoneLine("Abos (${ui.subscriptions})")
                DoneLine("Playlist (${ui.playlist} Folgen)")
                Text("Vorhandenes bleibt erhalten.", color = Muted, modifier = Modifier.padding(top = 10.dp))
                AutoActionButton(
                    label = "Fertig",
                    onClick = {
                        viewModel.cancel()
                        onDone()
                    },
                    modifier = Modifier.fillMaxWidth().height(64.dp).padding(top = 16.dp),
                    primary = true,
                )
            }
            "error" -> {
                Text(ui.message.ifBlank { "Übernahme fehlgeschlagen." }, modifier = Modifier.padding(top = 16.dp))
                AutoActionButton(
                    label = "Neuer Code",
                    onClick = { viewModel.start() },
                    modifier = Modifier.fillMaxWidth().height(64.dp).padding(top = 16.dp),
                    primary = true,
                )
                AutoActionButton(
                    label = "Abbrechen",
                    onClick = {
                        viewModel.cancel()
                        onDone()
                    },
                    modifier = Modifier.fillMaxWidth().height(64.dp).padding(top = 8.dp),
                    primary = false,
                )
            }
        }
    }
}

@Composable
private fun DoneLine(label: String) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = HoppOrange)
        Text(label, modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
    }
}

private fun formatRemain(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val minutes = total / 60
    val seconds = total % 60
    return "%d:%02d".format(minutes, seconds)
}

internal fun transferQr(contents: String, size: Int = 720): androidx.compose.ui.graphics.ImageBitmap {
    val hints = mapOf(EncodeHintType.MARGIN to 4)
    val matrix = QRCodeWriter().encode(contents, BarcodeFormat.QR_CODE, size, size, hints)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
    val dark = Color.parseColor("#121212")
    for (x in 0 until size) {
        for (y in 0 until size) {
            bitmap.setPixel(x, y, if (matrix.get(x, y)) Color.WHITE else dark)
        }
    }
    return bitmap.asImageBitmap()
}
