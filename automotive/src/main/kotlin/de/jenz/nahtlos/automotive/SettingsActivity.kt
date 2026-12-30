package de.jenz.nahtlos.automotive

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.core.CrashLog
import de.jenz.nahtlos.core.PlaybackLog
import de.jenz.nahtlos.core.Payments
import de.jenz.nahtlos.core.SettingsViewModel
import de.jenz.nahtlos.core.playback.AutomotiveSetup
import de.jenz.nahtlos.core.nostr.NostrViewModel
import de.jenz.nahtlos.core.wallet.WalletViewModel
import de.jenz.nahtlos.core.wallet.formatSats
import de.jenz.nahtlos.sync.BoostSync
import de.jenz.nahtlos.feed.EpisodeHorizon
import de.jenz.nahtlos.playback.PlaybackCachePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@AndroidEntryPoint
class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val openPairing = intent.getBooleanExtra(AutomotiveSetup.EXTRA_OPEN_PAIRING, false)
        setContent {
            AutoTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    CarSettings(openPairing = openPairing)
                }
            }
        }
    }
}

@Composable
private fun CarSettings(
    openPairing: Boolean,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val walletModel: WalletViewModel = hiltViewModel()
    val nostrModel: NostrViewModel = hiltViewModel()
    val wallet by walletModel.state.collectAsStateWithLifecycle()
    val driving by rememberDriving()
    var url by remember(state.serverUrl) {
        mutableStateOf(state.serverUrl.ifBlank { BuildConfig.NAHTLOS_DEFAULT_SERVER })
    }
    var token by remember(state.token) { mutableStateOf(state.token) }
    var buffer by remember(state.bufferAheadMinutes) { mutableIntStateOf(state.bufferAheadMinutes) }
    var unmetered by remember(state.downloadOnUnmeteredOnly) { mutableStateOf(state.downloadOnUnmeteredOnly) }
    var limit by remember(state.downloadLimitMb) { mutableStateOf(state.downloadLimitMb.toString()) }
    var deleteHours by remember(state.deletePlayedAfterHours) { mutableStateOf(state.deletePlayedAfterHours.toString()) }
    var horizon by remember(state.episodeHorizonId) { mutableStateOf(state.episodeHorizonId) }
    var nwc by remember { mutableStateOf("") }
    var sender by remember(wallet.senderName) { mutableStateOf(wallet.senderName) }
    var defaultSats by remember(wallet.defaultSats) { mutableStateOf(wallet.defaultSats.toString()) }
    var budget by remember(wallet.dailyBudget) { mutableStateOf(wallet.dailyBudget.toString()) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var crash by remember { mutableStateOf<String?>(null) }
    var diagnose by remember { mutableStateOf<String?>(null) }
    var playbackLog by remember { mutableStateOf<String?>(null) }
    val remote by viewModel.remoteDiagnose.collectAsStateWithLifecycle()
    var nav by remember { mutableStateOf(AutoNav.initial(openPairing)) }
    val leave = { MediaCenterExit.open(context) }
    LaunchedEffect(Unit) {
        viewModel.refresh()
        crash = withContext(Dispatchers.IO) { CrashLog.read(context) }
        diagnose = withContext(Dispatchers.IO) { AppLog.read(context) }
        playbackLog = withContext(Dispatchers.IO) { PlaybackLog.read(context) }
    }
    LaunchedEffect(viewModel) {
        viewModel.notice.collectLatest { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(walletModel) {
        walletModel.notice.collectLatest { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(driving) {
        nav = nav.withDriving(driving)
    }
    BackHandler {
        val next = nav.back()
        if (next == null) leave() else nav = next
    }
    val server = url.trim().trimEnd('/')
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().widthIn(max = 840.dp)) {
            SettingsBar(
                onBack = {
                    val next = nav.back()
                    if (next == null) leave() else nav = next
                },
                onMediaCenter = leave,
                showMediaCenter = nav.visible == AutoScreen.Pairing || nav.visible == AutoScreen.Wallet || nav.visible == AutoScreen.Nostr || nav.visible == AutoScreen.Transfer,
            )
            when (nav.visible) {
                AutoScreen.Locked -> Column(Modifier.padding(horizontal = 48.dp, vertical = 28.dp)) {
                    Text("Bitte im Stand einrichten", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "Kopplung, Server-Token und Wallet-Link gibt es nur, wenn das Auto steht. Die Wiedergabe läuft über die Medien-App weiter.",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                AutoScreen.Pairing -> Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 48.dp, vertical = 12.dp),
                ) {
                    Text("Handy koppeln", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "QR-Code und Kurzcode. Das Handy scannt oder tippt den Code und gibt dieses Auto frei.",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                    )
                    if (server.isBlank()) {
                        OutlinedTextField(colors = autoFieldColors(),
                            value = url,
                            onValueChange = { url = it },
                            label = { Text("Server-URL") },
                            placeholder = { Text("http://192.168.1.20:8787") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        )
                    }
                    CarPairing(serverUrl = server, configured = state.configured)
                }
                AutoScreen.Nostr -> Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 48.dp, vertical = 12.dp),
                ) {
                    CarNostr(nostrModel, configured = state.configured)
                }
                AutoScreen.Transfer -> Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 48.dp, vertical = 12.dp),
                ) {
                    CarReceiveScreen(onDone = { nav = nav.back() ?: nav })
                }
                AutoScreen.Wallet -> Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 48.dp, vertical = 12.dp),
                ) {
                    if (!state.configured) {
                        Text("Wallet vom Handy", style = MaterialTheme.typography.headlineLarge)
                        Text("Benötigt einen gekoppelten Server", modifier = Modifier.padding(top = 8.dp))
                    } else {
                        WalletReceive(driving = false)
                    }
                }
                AutoScreen.Settings -> {
                    var tab by remember { mutableIntStateOf(0) }
                    val tabs = listOf("Sync", "Nostr", "Wallet", "Wiedergabe", "Logs")
                    Column(Modifier.weight(1f)) {
                        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 16.dp) {
                            tabs.forEachIndexed { index, title ->
                                Tab(
                                    selected = tab == index,
                                    onClick = { tab = index },
                                    text = { Text(title, fontSize = 14.sp) },
                                )
                            }
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 48.dp, vertical = 12.dp),
                        ) {
                            when (tab) {
                                0 -> SyncTab(state, viewModel, url, { url = it }, token, { token = it }, nav, { nav = it })
                                1 -> NostrTab(nostrModel, state.configured)
                                2 -> WalletTab(wallet, walletModel, sender, { sender = it }, defaultSats, { defaultSats = it }, budget, { budget = it }, state.configured)
                                3 -> PlaybackTab(state, viewModel, buffer, { buffer = it }, unmetered, { unmetered = it }, limit, { limit = it }, deleteHours, { deleteHours = it }, horizon, { horizon = it })
                                4 -> LogsTab(
                                    diagnose,
                                    crash,
                                    playbackLog,
                                    viewModel,
                                    onDiagnoseCleared = {
                                        diagnose = null
                                        playbackLog = null
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun SyncTab(
    state: de.jenz.nahtlos.core.SettingsUi,
    viewModel: de.jenz.nahtlos.core.SettingsViewModel,
    url: String,
    onUrl: (String) -> Unit,
    token: String,
    onToken: (String) -> Unit,
    nav: AutoNav,
    onNav: (AutoNav) -> Unit,
) {
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshDevices() }
    Text("Sync", style = MaterialTheme.typography.headlineSmall)
    AutoActionButton(
        label = "Vom Telefon übernehmen",
        onClick = { onNav(nav.openTransfer()) },
        modifier = Modifier.fillMaxWidth().height(64.dp).padding(top = 12.dp),
        primary = true,
    )
    AutoActionButton(
        label = if (state.configured) "Erneut koppeln" else "Handy koppeln",
        onClick = { onNav(nav.openPairing()) },
        modifier = Modifier.fillMaxWidth().height(64.dp).padding(top = 12.dp),
        primary = false,
    )
    OutlinedTextField(
        colors = autoFieldColors(),
        value = url,
        onValueChange = onUrl,
        label = { Text("Server-URL") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
    OutlinedTextField(
        colors = autoFieldColors(),
        value = token,
        onValueChange = onToken,
        label = { Text("Token") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    Text(
        "Geräte-ID: ${state.deviceId.ifBlank { "…" }}",
        modifier = Modifier.padding(top = 12.dp),
        fontFamily = FontFamily.Monospace,
    )
    Text(
        "Zuletzt synchronisiert: ${formatWhen(state.lastSyncAt)}" +
            if (state.pending > 0) " · ${state.pending} wartet" else "",
        modifier = Modifier.padding(top = 4.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    Text("Geräte", style = MaterialTheme.typography.titleMedium)
    if (devices.isEmpty()) {
        Text("Keine Geräte geladen.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    } else {
        devices.forEach { device ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(device.name.ifBlank { device.id.take(8) }, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    val status = if (device.revoked) "gesperrt" else "aktiv"
                    val lastSeenAt = device.lastSeenAt
                    val last = if (lastSeenAt != null && lastSeenAt > 0) formatWhen(lastSeenAt) else "nie"
                    Text("$status · letzter Kontakt: $last", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (device.revoked) {
                    AutoActionButton(
                        label = "Löschen",
                        onClick = { viewModel.revokeDevice(device.id) },
                        compact = true,
                        primary = false,
                    )
                }
            }
        }
    }
    AutoActionButton(
        label = if (state.syncing) "Synchronisiert …" else "Speichern und synchronisieren",
        onClick = { viewModel.syncNow(url, token, state.bufferAheadMinutes, state.downloadOnUnmeteredOnly, state.downloadLimitMb, state.deletePlayedAfterHours) },
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(top = 16.dp),
        primary = true,
    )
}

@Composable
private fun NostrTab(
    nostrModel: de.jenz.nahtlos.core.nostr.NostrViewModel,
    configured: Boolean,
) {
    val ui by nostrModel.state.collectAsStateWithLifecycle()
    Text("Nostr", style = MaterialTheme.typography.headlineSmall)
    if (!configured) {
        Text("Benötigt einen gekoppelten Server", modifier = Modifier.padding(top = 8.dp))
        return
    }
    Text(
        if (ui.loggedIn) "Verbunden als ${ui.name}" else "Nicht verbunden.",
        modifier = Modifier.padding(top = 8.dp),
    )
    AutoActionButton(
        label = if (ui.busy) "Hole …" else "Profil vom Server holen",
        onClick = { nostrModel.pullFromPhone() },
        enabled = !ui.busy,
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(top = 12.dp),
        primary = true,
    )
    if (ui.loggedIn) {
        AutoActionButton(
            label = "Trennen",
            onClick = { nostrModel.logout() },
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(top = 8.dp),
            primary = false,
        )
    }
}

@Composable
private fun WalletTab(
    wallet: de.jenz.nahtlos.core.wallet.WalletUi,
    walletModel: de.jenz.nahtlos.core.wallet.WalletViewModel,
    sender: String,
    onSender: (String) -> Unit,
    defaultSats: String,
    onDefaultSats: (String) -> Unit,
    budget: String,
    onBudget: (String) -> Unit,
    configured: Boolean,
) {
    Text("Wallet", style = MaterialTheme.typography.headlineSmall)
    if (!configured) {
        Text("Benötigt einen gekoppelten Server", modifier = Modifier.padding(top = 8.dp))
        return
    }
    if (wallet.connected) {
        Text(listOf(wallet.alias.ifBlank { "Wallet" }, wallet.balanceLabel).filter { it.isNotBlank() }.joinToString(" · "), modifier = Modifier.padding(top = 8.dp))
        Text("Heute ${wallet.spentToday} von ${wallet.dailyBudget} sats.")
        AutoActionButton(
            label = "Wallet trennen",
            onClick = { walletModel.disconnect() },
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(top = 8.dp),
            primary = false,
        )
    } else {
        Text("Wallet nicht verbunden.", modifier = Modifier.padding(top = 8.dp))
    }
    OutlinedTextField(
        colors = autoFieldColors(),
        value = sender,
        onValueChange = onSender,
        label = { Text("Absendername") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
    OutlinedTextField(
        colors = autoFieldColors(),
        value = defaultSats,
        onValueChange = onDefaultSats,
        label = { Text("Schnell-Boost in Sats") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    OutlinedTextField(
        colors = autoFieldColors(),
        value = budget,
        onValueChange = onBudget,
        label = { Text("Tagesbudget in Sats") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

@Composable
private fun PlaybackTab(
    state: de.jenz.nahtlos.core.SettingsUi,
    viewModel: de.jenz.nahtlos.core.SettingsViewModel,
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
    Text("Puffer für Funklöcher: $buffer Minuten", modifier = Modifier.padding(top = 12.dp))
    Slider(
        value = buffer.toFloat(),
        onValueChange = { onBuffer(it.roundToInt().coerceIn(1, 30)) },
        valueRange = 1f..30f,
        modifier = Modifier.fillMaxWidth(),
    )
    Text("Tempo ${"%.1f".format(state.playbackSpeed)}×", modifier = Modifier.padding(top = 8.dp))
    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
        AutoActionButton(label = "Langsamer", onClick = { viewModel.nudgeSpeed(-1) }, compact = true, primary = false)
        AutoActionButton(label = "Schneller", onClick = { viewModel.nudgeSpeed(1) }, compact = true, primary = false)
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Text("Downloads nur ohne Mobilfunk", modifier = Modifier.weight(1f))
        Switch(checked = unmetered, onCheckedChange = onUnmetered)
    }
    OutlinedTextField(
        colors = autoFieldColors(),
        value = limit,
        onValueChange = onLimit,
        label = { Text("Speicherlimit (MB)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    OutlinedTextField(
        colors = autoFieldColors(),
        value = deleteHours,
        onValueChange = onDeleteHours,
        label = { Text("Gespieltes löschen nach Stunden") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

@Composable
private fun LogsTab(
    diagnose: String?,
    crash: String?,
    playbackLog: String?,
    viewModel: de.jenz.nahtlos.core.SettingsViewModel,
    onDiagnoseCleared: () -> Unit,
) {
    val context = LocalContext.current
    Text("Logs", style = MaterialTheme.typography.headlineSmall)
    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
    ) {
        AutoActionButton(label = "Vom anderen Gerät holen", onClick = { viewModel.pullDiagnose() }, compact = true, primary = false)
        AutoActionButton(
            label = "Leeren",
            compact = true,
            primary = false,
            onClick = {
                AppLog.clear(context)
                PlaybackLog.clear(context)
                onDiagnoseCleared()
            },
        )
    }
    Text("Diagnose", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    if (diagnose.isNullOrBlank()) {
        Text("Noch nichts protokolliert.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        SelectionContainer {
            Text(diagnose, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
    Text("Wiedergabe-Protokoll", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    if (playbackLog.isNullOrBlank()) {
        Text("Noch nichts protokolliert.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        SelectionContainer {
            Text(playbackLog, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
    Text("Letzter Absturz", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
    if (crash.isNullOrBlank()) {
        Text("Kein Absturz protokolliert.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        SelectionContainer {
            Text(crash, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun SettingsBar(
    onBack: () -> Unit,
    onMediaCenter: () -> Unit,
    showMediaCenter: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AutoActionButton(
            label = "Zurück",
            onClick = onBack,
            modifier = Modifier.height(64.dp),
            primary = true,
            compact = true,
        )
        if (showMediaCenter) {
            AutoActionButton(
                label = "Mediencenter",
                onClick = onMediaCenter,
                modifier = Modifier.padding(start = 12.dp).height(64.dp),
                primary = false,
                compact = true,
            )
        }
    }
}

private fun formatWhen(epochMs: Long?): String {
    if (epochMs == null || epochMs <= 0) return "noch nie"
    val formatter = DateTimeFormatter.ofPattern("d. MMM, HH:mm", Locale.GERMAN)
    return Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(formatter)
}

@Composable
internal fun AutoTheme(content: @Composable () -> Unit) {
    val tone = if (isSystemInDarkTheme()) AutoPalette.dark else AutoPalette.light
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(tone.cursor),
            onPrimary = Color(0xFF2A1C00),
            background = Color(tone.page),
            onBackground = Color(tone.onPage),
            surface = Color(tone.page),
            onSurface = Color(tone.onPage),
            surfaceVariant = Color(tone.field),
            onSurfaceVariant = Color(tone.placeholder),
            outline = Color(tone.outline),
            error = Color(0xFFFFB4A8),
        )
    } else {
        lightColorScheme(
            primary = Color(tone.cursor),
            onPrimary = Color(0xFFFFFFFF),
            background = Color(tone.page),
            onBackground = Color(tone.onPage),
            surface = Color(tone.page),
            onSurface = Color(tone.onPage),
            surfaceVariant = Color(tone.field),
            onSurfaceVariant = Color(tone.placeholder),
            outline = Color(tone.outline),
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(12.dp),
            small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(28.dp),
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = scheme.background,
            contentColor = scheme.onBackground,
            content = content,
        )
    }
}

@Composable
fun autoFieldColors() = run {
    val tone = if (isSystemInDarkTheme()) AutoPalette.dark else AutoPalette.light
    val text = Color(tone.text)
    val hint = Color(tone.placeholder)
    val label = Color(tone.label)
    val cursor = Color(tone.cursor)
    val field = Color(tone.field)
    val line = Color(tone.outline)
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = text,
        unfocusedTextColor = text,
        disabledTextColor = text.copy(alpha = 0.62f),
        cursorColor = cursor,
        errorCursorColor = cursor,
        focusedContainerColor = field,
        unfocusedContainerColor = field,
        disabledContainerColor = field,
        focusedLabelColor = label,
        unfocusedLabelColor = hint,
        disabledLabelColor = hint,
        focusedPlaceholderColor = hint,
        unfocusedPlaceholderColor = hint,
        disabledPlaceholderColor = hint,
        focusedBorderColor = line,
        unfocusedBorderColor = line,
    )
}
