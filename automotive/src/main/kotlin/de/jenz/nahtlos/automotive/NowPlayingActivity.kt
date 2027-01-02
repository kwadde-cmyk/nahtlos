package de.jenz.nahtlos.automotive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import de.jenz.nahtlos.core.Payments
import de.jenz.nahtlos.core.db.extras
import de.jenz.nahtlos.core.db.persons
import de.jenz.nahtlos.core.db.valueRecipients
import de.jenz.nahtlos.core.feed.FeedRepository
import de.jenz.nahtlos.core.nostr.NostrViewModel
import de.jenz.nahtlos.core.playback.AutomotiveSetup
import de.jenz.nahtlos.core.playback.CarControls
import de.jenz.nahtlos.core.playback.PlayerConnection
import de.jenz.nahtlos.core.playback.PlayerSnapshot
import de.jenz.nahtlos.core.sync.SettingsStore
import de.jenz.nahtlos.core.wallet.BoostService
import de.jenz.nahtlos.model.Chapter
import de.jenz.nahtlos.model.Person
import de.jenz.nahtlos.model.ValueRecipient
import de.jenz.nahtlos.nostr.PlainNotes
import de.jenz.nahtlos.playback.PlaybackTuning
import de.jenz.nahtlos.sync.BoostSync
import de.jenz.nahtlos.wallet.BoostText
import de.jenz.nahtlos.wallet.SecretScrub
import javax.inject.Inject
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class CarMenu { Shownotes, Chapters, People, Support, Boost }

@AndroidEntryPoint
class NowPlayingActivity : ComponentActivity() {
    @Inject lateinit var player: PlayerConnection
    @Inject lateinit var boosts: BoostService
    @Inject lateinit var feeds: FeedRepository
    @Inject lateinit var settings: SettingsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AutoTheme {
                Surface(Modifier.fillMaxSize(), color = Page) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        NowPlaying(player, boosts, feeds, settings)
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlaying(
    player: PlayerConnection,
    boosts: BoostService,
    feeds: FeedRepository,
    settings: SettingsStore,
) {
    val playback by player.state.collectAsStateWithLifecycle()
    val wallet by boosts.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var comment by remember(playback.episodeKey) { mutableStateOf("") }
    val nostr: NostrViewModel = hiltViewModel()
    val nostrUi by nostr.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notes by remember { mutableStateOf("") }
    var episodeGuid by remember { mutableStateOf<String?>(null) }
    var podcastGuid by remember { mutableStateOf<String?>(null) }
    var showTitle by remember { mutableStateOf("") }
    var page by remember { mutableStateOf<String?>(null) }
    var zapAddress by remember { mutableStateOf<String?>(null) }
    var people by remember { mutableStateOf<List<Person>>(emptyList()) }
    var openMenu by remember(playback.episodeKey) { mutableStateOf<CarMenu?>(null) }
    var chapters by remember(playback.episodeKey) { mutableStateOf<List<Chapter>>(emptyList()) }
    var skipBackSec by remember { mutableIntStateOf(PlaybackTuning.DEFAULT_SKIP_BACK_SEC) }
    var skipForwardSec by remember { mutableIntStateOf(PlaybackTuning.DEFAULT_SKIP_FORWARD_SEC) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settings) {
        fun refreshSkip() {
            val stored = settings.read()
            skipBackSec = stored.skipBackSec
            skipForwardSec = stored.skipForwardSec
        }
        refreshSkip()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshSkip()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(playback.episodeKey) {
        val key = playback.episodeKey
        if (key.isNullOrBlank()) {
            notes = ""
            episodeGuid = null
            people = emptyList()
            nostr.load(null)
            return@LaunchedEffect
        }
        val episode = feeds.getEpisode(key)
        val podcast = episode?.let { feeds.getPodcast(it.podcastId) }
        val extra = episode?.extras()
        notes = PlainNotes.from(extra?.descriptionHtml, episode?.description)
        episodeGuid = episode?.guid?.trim()?.takeIf { it.isNotEmpty() }
        podcastGuid = podcast?.podcastGuid
        showTitle = podcast?.title.orEmpty()
        page = podcast?.link?.takeIf { it.startsWith("http") }
        zapAddress = lightningAddress(extra?.value.orEmpty(), podcast?.valueRecipients().orEmpty())
        people = episode?.persons().orEmpty().ifEmpty { podcast?.persons().orEmpty() }
        nostr.load(episodeGuid)
        chapters = runCatching { feeds.ensureChapters(key) }.getOrDefault(emptyList())
    }
    var sending by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }
    var amountText by remember(wallet.defaultSats) { mutableStateOf(wallet.defaultSats.toString()) }
    val boostAmount = amountText.toLongOrNull()
    LaunchedEffect(player) { player.connect() }
    LaunchedEffect(Unit) {
        nostr.refresh()
        boosts.refresh()
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Page)) {
        // Die Restfläche nach Statusleiste, Dock und Klimaleiste entscheidet über das Layout.
        val landscape = AutoDrive.landscapeLayout(maxWidth.value, maxHeight.value)
        val activeMenu = menuFromKey(AutoDrive.visibleMenu(openMenu?.name, landscape))
        LaunchedEffect(activeMenu, episodeGuid) {
            if (activeMenu == CarMenu.Support) {
                nostr.load(episodeGuid, force = true)
            }
        }
        LaunchedEffect(boosts) {
            boosts.outcome.collect { text ->
                banner = text
                sending = false
            }
        }
        val something = playback.title.isNotBlank() || !playback.episodeKey.isNullOrBlank()
        val screenWidth = maxWidth
        val screenHeight = maxHeight
        val coverEdge = AutoDrive.coverHalfWidthDp(screenWidth.value.toInt()).dp
        val showLike = nostrUi.loggedIn && !episodeGuid.isNullOrBlank()
        val showZap = showLike && Payments.enabled && !zapAddress.isNullOrBlank()
        val onMenuTap: (CarMenu) -> Unit = { tapped ->
            openMenu = menuFromKey(AutoDrive.nextMenu(openMenu?.name, tapped.name, landscape))
        }
        val sendBoost: () -> Unit = sendBoost@{
            if (!BoostSync.acceptTap(sending)) return@sendBoost
            val amount = boostAmount
            if (amount == null || amount <= 0) {
                banner = "Boost nicht gesendet. Der Betrag muss mindestens 1 sat sein."
                return@sendBoost
            }
            val key = playback.episodeKey
            if (key.isNullOrBlank()) {
                banner = "Boost nicht gesendet. Keine Folge in der Wiedergabe."
                return@sendBoost
            }
            sending = true
            banner = null
            val note = comment
            val position = playback.positionMs
            scope.launch {
                val text = try {
                    boosts.outcomeText(boosts.quickBoost(key, position, note, amount))
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    CarControls.boostNotice(SecretScrub.message(error.message))
                }
                banner = text
                sending = false
            }
        }
        val openSettings = {
            context.startActivity(AutomotiveSetup.preferencesIntent(context.packageName))
        }
        val openLibrary = { MediaCenterExit.open(context) }
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            val headline = nostrUi.notice.ifBlank { banner }
            headline?.let { text ->
                Text(
                    text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (
                        (text == nostrUi.notice && nostrUi.noticeIsError) ||
                        text.startsWith(BoostSync.OUTCOME_FAIL) ||
                        text.startsWith("Eine Zahlung") ||
                        text.startsWith("Zap nicht") ||
                        text.startsWith("Zap unklar") ||
                        text.contains("Tagesbudget")
                    ) {
                        MaterialTheme.colorScheme.error
                    } else {
                        HoppOrange
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                )
            }
            if (!something) {
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "Nichts läuft",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OnPage,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "Starte eine Folge aus der Bibliothek oder der Playlist.",
                        fontSize = 16.sp,
                        modifier = Modifier.padding(top = 12.dp),
                        textAlign = TextAlign.Center,
                        color = Muted,
                    )
                    Row(
                        Modifier.padding(top = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(AutoDrive.TRANSPORT_GAP_DP.dp),
                    ) {
                        ControlTile("Einstellungen", Icons.Outlined.Settings, 76.dp, openSettings, Modifier.width(76.dp))
                        ControlTile("Bibliothek", Icons.AutoMirrored.Outlined.MenuBook, 76.dp, openLibrary, Modifier.width(76.dp))
                    }
                }
            } else if (landscape) {
                LandscapePlayer(
                    playback = playback,
                    showTitle = showTitle,
                    coverMaxWidth = screenWidth,
                    coverMaxHeight = screenHeight,
                    skipBackSec = skipBackSec,
                    skipForwardSec = skipForwardSec,
                    player = player,
                    onSettings = openSettings,
                    onLibrary = openLibrary,
                    activeMenu = activeMenu ?: CarMenu.Shownotes,
                    onMenuTap = onMenuTap,
                    notes = notes,
                    chapters = chapters,
                    people = people,
                    showLike = showLike,
                    showZap = showZap,
                    episodeGuid = episodeGuid,
                    podcastGuid = podcastGuid,
                    page = page,
                    zapAddress = zapAddress,
                    nostr = nostr,
                    nostrBusy = nostrUi.busy,
                    comment = comment,
                    phrases = wallet.phrases,
                    sending = sending,
                    amountText = amountText,
                    onAmount = { amountText = it.filter { char -> char.isDigit() }.take(7) },
                    onComment = { comment = it },
                    onBoost = sendBoost,
                )
            } else {
                PortraitPlayer(
                    playback = playback,
                    showTitle = showTitle,
                    coverEdge = coverEdge,
                    skipBackSec = skipBackSec,
                    skipForwardSec = skipForwardSec,
                    player = player,
                    onSettings = openSettings,
                    onLibrary = openLibrary,
                    openMenu = openMenu,
                    onMenuTap = onMenuTap,
                    notes = notes,
                    chapters = chapters,
                    people = people,
                    showLike = showLike,
                    showZap = showZap,
                    episodeGuid = episodeGuid,
                    podcastGuid = podcastGuid,
                    page = page,
                    zapAddress = zapAddress,
                    nostr = nostr,
                    nostrBusy = nostrUi.busy,
                    comment = comment,
                    phrases = wallet.phrases,
                    sending = sending,
                    amountText = amountText,
                    onAmount = { amountText = it.filter { char -> char.isDigit() }.take(7) },
                    onComment = { comment = it },
                    onBoost = sendBoost,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.PortraitPlayer(
    playback: PlayerSnapshot,
    showTitle: String,
    coverEdge: Dp,
    skipBackSec: Int,
    skipForwardSec: Int,
    player: PlayerConnection,
    onSettings: () -> Unit,
    onLibrary: () -> Unit,
    openMenu: CarMenu?,
    onMenuTap: (CarMenu) -> Unit,
    notes: String,
    chapters: List<Chapter>,
    people: List<Person>,
    showLike: Boolean,
    showZap: Boolean,
    episodeGuid: String?,
    podcastGuid: String?,
    page: String?,
    zapAddress: String?,
    nostr: NostrViewModel,
    nostrBusy: Boolean,
    comment: String,
    phrases: List<String>,
    sending: Boolean,
    amountText: String,
    onAmount: (String) -> Unit,
    onComment: (String) -> Unit,
    onBoost: () -> Unit,
) {
    Column(Modifier.weight(1f).fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(AutoDrive.COVER_INFO_GAP_DP.dp),
        ) {
            Cover(playback.artworkUri, coverEdge)
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EpisodeMeta(playback, showTitle, titleSize = 26.sp, episodeSize = 18.sp)
                Progress(playback)
                TimeRow(playback)
                PlayerControls(
                    player = player,
                    skipBackSec = skipBackSec,
                    skipForwardSec = skipForwardSec,
                    onSettings = onSettings,
                    onLibrary = onLibrary,
                )
            }
        }
        MenuButtons(
            selected = openMenu,
            onMenuTap = onMenuTap,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
        )
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            shape = CardShape,
            color = CardFill,
            border = BorderStroke(Hairline, Frame),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                MenuBody(
                    menu = openMenu,
                    playback = playback,
                    player = player,
                    notes = notes,
                    chapters = chapters,
                    people = people,
                    showLike = showLike,
                    showZap = showZap,
                    episodeGuid = episodeGuid,
                    podcastGuid = podcastGuid,
                    showTitle = showTitle,
                    page = page,
                    zapAddress = zapAddress,
                    nostr = nostr,
                    nostrBusy = nostrBusy,
                    comment = comment,
                    phrases = phrases,
                    sending = sending,
                    amountText = amountText,
                    onAmount = onAmount,
                    onComment = onComment,
                    onBoost = onBoost,
                )
                PlaybackError(playback.error)
            }
        }
    }
}

@Composable
private fun ColumnScope.LandscapePlayer(
    playback: PlayerSnapshot,
    showTitle: String,
    coverMaxWidth: Dp,
    coverMaxHeight: Dp,
    skipBackSec: Int,
    skipForwardSec: Int,
    player: PlayerConnection,
    onSettings: () -> Unit,
    onLibrary: () -> Unit,
    activeMenu: CarMenu,
    onMenuTap: (CarMenu) -> Unit,
    notes: String,
    chapters: List<Chapter>,
    people: List<Person>,
    showLike: Boolean,
    showZap: Boolean,
    episodeGuid: String?,
    podcastGuid: String?,
    page: String?,
    zapAddress: String?,
    nostr: NostrViewModel,
    nostrBusy: Boolean,
    comment: String,
    phrases: List<String>,
    sending: Boolean,
    amountText: String,
    onAmount: (String) -> Unit,
    onComment: (String) -> Unit,
    onBoost: () -> Unit,
) {
    val menuHeight = AutoDrive.MENU_CARD_HEIGHT_DP.dp
    BoxWithConstraints(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        val coverEdge = minOf(
            maxWidth * 0.34f,
            (maxHeight - menuHeight - 10.dp).coerceAtLeast(AutoDrive.COVER_MIN_DP.dp),
            coverMaxWidth,
            coverMaxHeight,
        )
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                Modifier.width(coverEdge).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Cover(playback.artworkUri, coverEdge)
                MenuButtons(
                    selected = activeMenu,
                    onMenuTap = onMenuTap,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EpisodeMeta(playback, showTitle, titleSize = 24.sp, episodeSize = 17.sp)
                Progress(playback)
                TimeRow(playback)
                Spacer(Modifier.weight(1f))
                PlayerControls(
                    player = player,
                    skipBackSec = skipBackSec,
                    skipForwardSec = skipForwardSec,
                    onSettings = onSettings,
                    onLibrary = onLibrary,
                )
                PlaybackError(playback.error)
            }
            LandscapeMenuPanel(
                title = menuTitle(activeMenu),
                modifier = Modifier.weight(1.15f).fillMaxHeight(),
            ) {
                MenuBody(
                    menu = activeMenu,
                    playback = playback,
                    player = player,
                    notes = notes,
                    chapters = chapters,
                    people = people,
                    showLike = showLike,
                    showZap = showZap,
                    episodeGuid = episodeGuid,
                    podcastGuid = podcastGuid,
                    showTitle = showTitle,
                    page = page,
                    zapAddress = zapAddress,
                    nostr = nostr,
                    nostrBusy = nostrBusy,
                    comment = comment,
                    phrases = phrases,
                    sending = sending,
                    amountText = amountText,
                    onAmount = onAmount,
                    onComment = onComment,
                    onBoost = onBoost,
                )
            }
        }
    }
}

@Composable
private fun LandscapeMenuPanel(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = CardShape,
        color = CardFill,
        border = BorderStroke(Hairline, Frame),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                title,
                color = HoppOrange,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun EpisodeMeta(
    playback: PlayerSnapshot,
    showTitle: String,
    titleSize: androidx.compose.ui.unit.TextUnit,
    episodeSize: androidx.compose.ui.unit.TextUnit,
) {
    Text(
        playback.artist.ifBlank { showTitle }.ifBlank { "Podcast" },
        fontSize = titleSize,
        fontWeight = FontWeight.SemiBold,
        color = OnPage,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        lineHeight = titleSize * 1.15f,
    )
    Text(
        "Podcast",
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium,
        color = HoppOrange,
        maxLines = 1,
    )
    Text(
        playback.title.ifBlank { "Folge" },
        fontSize = episodeSize,
        fontWeight = FontWeight.Medium,
        color = OnPage,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        lineHeight = episodeSize * 1.3f,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun TimeRow(playback: PlayerSnapshot) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(clock(playback.positionMs), fontSize = 13.sp, color = Muted)
        Text(clock(playback.durationMs), fontSize = 13.sp, color = Muted)
    }
}

@Composable
private fun PlayerControls(
    player: PlayerConnection,
    skipBackSec: Int,
    skipForwardSec: Int,
    onSettings: () -> Unit,
    onLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback by player.state.collectAsStateWithLifecycle()
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 10.dp)) {
        val share = AutoDrive.controlButtonWidthDp(maxWidth.value.toInt())
        val buttonHeight = AutoDrive.transportButtonHeightDp(share).dp
        TransportRow {
            SkipButton(
                seconds = skipBackSec,
                forward = false,
                contentDescription = "$skipBackSec Sekunden zurück",
                buttonHeight = buttonHeight,
                modifier = Modifier.weight(1f),
                onClick = player::seekBack,
            )
            PlayButton(
                playing = playback.isPlaying,
                buttonHeight = buttonHeight,
                modifier = Modifier.weight(1f),
                onClick = player::toggle,
            )
            SkipButton(
                seconds = skipForwardSec,
                forward = true,
                contentDescription = "$skipForwardSec Sekunden vor",
                buttonHeight = buttonHeight,
                modifier = Modifier.weight(1f),
                onClick = player::seekForward,
            )
            ControlTile(
                "Einstellungen",
                Icons.Outlined.Settings,
                buttonHeight,
                onSettings,
                Modifier.weight(1f),
            )
            ControlTile(
                "Bibliothek",
                Icons.AutoMirrored.Outlined.MenuBook,
                buttonHeight,
                onLibrary,
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MenuButtons(
    selected: CarMenu?,
    onMenuTap: (CarMenu) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuCard("Shownotes", selected == CarMenu.Shownotes, Icons.AutoMirrored.Outlined.Article, Modifier.weight(1f)) {
            onMenuTap(CarMenu.Shownotes)
        }
        MenuCard("Kapitel", selected == CarMenu.Chapters, Icons.Outlined.FormatListNumbered, Modifier.weight(1f)) {
            onMenuTap(CarMenu.Chapters)
        }
        MenuCard("Personen", selected == CarMenu.People, Icons.Outlined.Person, Modifier.weight(1f)) {
            onMenuTap(CarMenu.People)
        }
        MenuCard(
            "Nostr",
            selected == CarMenu.Support,
            icon = null,
            modifier = Modifier.weight(1f),
            iconDrawable = de.jenz.nahtlos.core.R.drawable.ic_nostr_ostrich,
        ) {
            onMenuTap(CarMenu.Support)
        }
        if (Payments.enabled) {
            MenuCard("Boost", selected == CarMenu.Boost, Icons.Outlined.Bolt, Modifier.weight(1f)) {
                onMenuTap(CarMenu.Boost)
            }
        }
    }
}

@Composable
private fun MenuBody(
    menu: CarMenu?,
    playback: PlayerSnapshot,
    player: PlayerConnection,
    notes: String,
    chapters: List<Chapter>,
    people: List<Person>,
    showLike: Boolean,
    showZap: Boolean,
    episodeGuid: String?,
    podcastGuid: String?,
    showTitle: String,
    page: String?,
    zapAddress: String?,
    nostr: NostrViewModel,
    nostrBusy: Boolean,
    comment: String,
    phrases: List<String>,
    sending: Boolean,
    amountText: String,
    onAmount: (String) -> Unit,
    onComment: (String) -> Unit,
    onBoost: () -> Unit,
) {
    when (menu) {
        CarMenu.Shownotes -> {
            if (notes.isNotBlank()) {
                Text(notes, fontSize = 15.sp, color = OnPage, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
            } else {
                Text("Keine Shownotes.", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(bottom = 12.dp))
            }
        }
        CarMenu.Chapters -> {
            if (chapters.isEmpty()) {
                Text("Keine Kapitel.", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(bottom = 12.dp))
            } else {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    chapters.sortedBy { it.startMs }.forEach { chapter ->
                        val later = chapters.any { it.startMs > chapter.startMs && playback.positionMs >= it.startMs }
                        val current = playback.positionMs >= chapter.startMs && !later
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { player.seekTo(chapter.startMs) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                clock(chapter.startMs),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (current) HoppOrange else Muted,
                                modifier = Modifier.width(70.dp),
                            )
                            Text(
                                chapter.title.ifBlank { "Kapitel" },
                                fontSize = 14.sp,
                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (current) HoppOrange else OnPage,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        CarMenu.People -> {
            if (people.isEmpty()) {
                Text("Keine Personen im Feed.", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(bottom = 12.dp))
            } else {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    people.forEach { person ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(person.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = OnPage)
                            val detail = listOfNotNull(person.role, person.group).filter { it.isNotBlank() }.joinToString(" · ")
                            if (detail.isNotBlank()) {
                                Text(detail, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
            }
        }
        CarMenu.Support -> {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                if (showLike || showZap) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.Start),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showLike) {
                            FeedChip(
                                label = "Like",
                                accent = false,
                                enabled = !nostrBusy,
                                onClick = { nostr.likeEpisode(episodeGuid!!, podcastGuid) },
                            )
                        }
                        if (showZap) {
                            FeedChip(
                                label = nostr.state.value.zap.label(episodeGuid!!, "Zap ${nostr.defaultSats()}"),
                                accent = true,
                                enabled = !nostrBusy,
                                onClick = {
                                    nostr.zap(
                                        target = episodeGuid!!,
                                        address = zapAddress!!,
                                        sats = nostr.defaultSats(),
                                        podcast = showTitle,
                                        episode = playback.title,
                                        episodeGuid = episodeGuid,
                                        podcastGuid = podcastGuid,
                                    )
                                },
                            )
                        }
                    }
                }
                if (episodeGuid.isNullOrBlank()) {
                    Text(
                        "Diese Folge hat keine GUID.",
                        color = Muted,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                } else {
                    CarComments(
                        episodeGuid = episodeGuid,
                        podcastGuid = podcastGuid,
                        showTitle = showTitle,
                        episodeTitle = playback.title,
                        page = page,
                        nostr = nostr,
                    )
                }
            }
        }
        CarMenu.Boost -> {
            if (Payments.enabled) {
                BoostAmountPicker(amountText, onAmount)
                BoostCommentField(comment, phrases, onComment)
                val amount = amountText.toLongOrNull()
                val amountValid = amount != null && amount > 0
                DriveButton(
                    when {
                        sending -> "…"
                        amountValid -> "$amount sats senden"
                        else -> "Senden"
                    },
                    filled = true,
                    enabled = !sending && amountValid,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                    onClick = onBoost,
                )
            }
        }
        null -> Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PlaybackError(error: String?) {
    error?.let {
        Text(
            it,
            color = MaterialTheme.colorScheme.error,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp).fillMaxWidth(),
        )
    }
}

@Composable
private fun ControlTile(
    label: String,
    icon: ImageVector,
    buttonHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(buttonHeight),
        shape = TileShape,
        color = TileFill,
        contentColor = Color.White,
        border = BorderStroke(Hairline, FrameSoft),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(28.dp), tint = Color.White)
        }
    }
}

@Composable
private fun MenuCard(
    label: String,
    selected: Boolean,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    iconDrawable: Int? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(AutoDrive.MENU_CARD_HEIGHT_DP.dp),
        shape = CardShape,
        color = if (selected) CardSelected else CardFill,
        contentColor = HoppOrange,
        border = BorderStroke(if (selected) 1.5.dp else Hairline, if (selected) HoppOrange else Frame),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (iconDrawable != null) {
                Icon(
                    painter = painterResource(iconDrawable),
                    contentDescription = label,
                    modifier = Modifier.size(24.dp),
                    tint = HoppOrange,
                )
            } else if (icon != null) {
                Icon(icon, contentDescription = label, modifier = Modifier.size(24.dp), tint = HoppOrange)
            }
            Text(
                label,
                color = HoppOrange,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun TransportRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AutoDrive.TRANSPORT_GAP_DP.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
private fun Progress(playback: PlayerSnapshot) {
    val fraction = if (playback.durationMs > 0) {
        (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .height(18.dp),
    ) {
        val thumb = 14.dp
        val travel = (maxWidth - thumb).coerceAtLeast(0.dp)
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Track),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFFFF9A3C), HoppOrange),
                        ),
                    ),
            )
        }
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = travel * fraction)
                .size(thumb)
                .clip(CircleShape)
                .background(HoppOrange),
        )
    }
}

@Composable
private fun SkipButton(
    seconds: Int,
    forward: Boolean,
    contentDescription: String,
    buttonHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(buttonHeight),
        shape = TileShape,
        color = TileFill,
        contentColor = Color.White,
        border = BorderStroke(Hairline, FrameSoft),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SkipGlyph(seconds = seconds, forward = forward, contentDescription = contentDescription)
        }
    }
}

@Composable
private fun PlayButton(
    playing: Boolean,
    buttonHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(buttonHeight),
        shape = TileShape,
        color = TileFill,
        contentColor = Color.White,
        border = BorderStroke(2.dp, HoppOrange),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
                modifier = Modifier.size(AutoDrive.PLAY_ICON_DP.dp),
                tint = Color.White,
            )
        }
    }
}

@Composable
private fun SkipGlyph(seconds: Int, forward: Boolean, contentDescription: String) {
    Box(
        Modifier.size(AutoDrive.SKIP_GLYPH_DP.dp).semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.075f
            val radius = size.minDimension * 0.36f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val start = if (forward) 50f else 130f
            val sweep = if (forward) 280f else -280f
            drawArc(
                color = Color.White,
                startAngle = start,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(cx - radius, cy - radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            val endDeg = start + sweep
            val rad = Math.toRadians(endDeg.toDouble())
            val tip = Offset(
                cx + (radius * cos(rad)).toFloat(),
                cy + (radius * sin(rad)).toFloat(),
            )
            val tangent = rad + if (forward) Math.PI / 2 else -Math.PI / 2
            val left = tangent + 2.5
            val right = tangent - 2.5
            val head = size.minDimension * 0.16f
            val p1 = Offset(tip.x + (head * cos(left)).toFloat(), tip.y + (head * sin(left)).toFloat())
            val p2 = Offset(tip.x + (head * cos(right)).toFloat(), tip.y + (head * sin(right)).toFloat())
            drawLine(Color.White, tip, p1, strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(Color.White, tip, p2, strokeWidth = stroke, cap = StrokeCap.Round)
        }
        Text(
            seconds.toString(),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DriveButton(
    label: String,
    filled: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    AutoActionButton(
        label = label,
        onClick = onClick,
        modifier = modifier,
        primary = filled,
        enabled = enabled,
        compact = true,
    )
}

@Composable
private fun Cover(uri: String?, edge: Dp) {
    Surface(
        modifier = Modifier.size(edge),
        shape = CoverShape,
        color = CardFill,
        border = BorderStroke(Hairline, Frame),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        if (!uri.isNullOrBlank()) {
            AsyncImage(
                model = uri,
                contentDescription = "Cover",
                modifier = Modifier.fillMaxSize().clip(CoverShape),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun BoostAmountPicker(
    amountText: String,
    onAmount: (String) -> Unit,
) {
    val amount = amountText.toLongOrNull()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        listOf(21L, 210L, 1000L, 2100L).forEach { suggestion ->
            AmountChip(
                label = "$suggestion",
                selected = amount == suggestion,
                onClick = { onAmount(suggestion.toString()) },
            )
        }
    }
    OutlinedTextField(
        value = amountText,
        onValueChange = onAmount,
        label = { Text("Sats") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = AutoDrive.MENU_FIELD_SP.sp),
        colors = autoFieldColors(),
    )
}

@Composable
private fun AmountChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.height(AutoDrive.MIN_TOUCH_DP.dp),
        shape = RoundedCornerShape(20.dp),
        color = if (selected) CardSelected else TileFill,
        contentColor = HoppOrange,
        border = BorderStroke(if (selected) 2.dp else Hairline, if (selected) HoppOrange else FrameSoft),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(label, fontSize = AutoDrive.MENU_BODY_SP.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun BoostCommentField(
    text: String,
    phrases: List<String>,
    onText: (String) -> Unit,
) {
    OutlinedTextField(
        value = text,
        onValueChange = { onText(it.take(BoostText.MESSAGE_MAX)) },
        label = { Text("Nachricht (optional)") },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = AutoDrive.MENU_FIELD_SP.sp),
        colors = autoFieldColors(),
    )
    Text(
        "Optional. Geht mit dem Boost an die Empfänger.",
        fontSize = AutoDrive.MENU_META_SP.sp,
        color = Muted,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    if (phrases.isNotEmpty() || text.isNotBlank()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (text.isNotBlank()) {
                PhraseChip("Ohne") { onText("") }
            }
            phrases.forEach { phrase ->
                PhraseChip(phrase) { onText(phrase) }
            }
        }
    }
}

@Composable
private fun PhraseChip(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.height(AutoDrive.MIN_TOUCH_DP.dp),
        shape = RoundedCornerShape(20.dp),
        color = TileFill,
        contentColor = HoppOrange,
        border = BorderStroke(Hairline, FrameSoft),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(label, fontSize = AutoDrive.MENU_BODY_SP.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun menuFromKey(key: String?): CarMenu? = when (key) {
    CarMenu.Shownotes.name -> CarMenu.Shownotes
    CarMenu.Chapters.name -> CarMenu.Chapters
    CarMenu.People.name -> CarMenu.People
    CarMenu.Support.name -> CarMenu.Support
    CarMenu.Boost.name -> CarMenu.Boost
    else -> null
}

private fun menuTitle(menu: CarMenu): String = when (menu) {
    CarMenu.Shownotes -> "Shownotes"
    CarMenu.Chapters -> "Kapitel"
    CarMenu.People -> "Personen"
    CarMenu.Support -> "Nostr"
    CarMenu.Boost -> "Boost"
}

private fun lightningAddress(episode: List<ValueRecipient>, channel: List<ValueRecipient>): String? =
    (episode + channel).firstOrNull { recipient ->
        val address = recipient.address?.trim().orEmpty()
        !recipient.fee && '@' in address
    }?.address?.trim()

private fun clock(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
