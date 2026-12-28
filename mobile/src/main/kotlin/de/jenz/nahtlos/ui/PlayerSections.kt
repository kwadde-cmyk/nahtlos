package de.jenz.nahtlos.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.jenz.nahtlos.core.Payments
import de.jenz.nahtlos.feed.PodrollNames
import de.jenz.nahtlos.wallet.BoostText

enum class DossierTab(val label: String) {
    Notes("Shownotes"),
    Chapters("Kapitel"),
    Transcript("Transkript"),
    People("Personen"),
    Nostr("Nostr"),
    Boost("Boost"),
}

@Composable
fun FeatureRow(details: EpisodeDetails) {
    val marks = buildList {
        if (details.live) add("Live")
        if (details.season != null || !details.episodeNumber.isNullOrBlank()) {
            add(listOfNotNull(details.season?.let { "Staffel $it" }, details.episodeNumber?.let { "Folge $it" }).joinToString(" "))
        }
        if (details.chapters.isNotEmpty()) add("Kapitel")
        if (details.transcripts.isNotEmpty() || details.cues.isNotEmpty()) add("Transkript")
        if (details.persons.isNotEmpty()) add("Personen")
        if (details.funding.isNotEmpty() || details.value.isNotEmpty()) add("Unterstützen")
        if (details.soundbites.isNotEmpty()) add("Soundbite")
        if (details.locked) add("Gesperrt")
    }
    if (marks.isEmpty()) return
    AccentLabel(marks.joinToString(" · "), modifier = Modifier.padding(top = 8.dp))
}

@Composable
fun EpisodeDossier(
    details: EpisodeDetails,
    tab: DossierTab,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onSubscribe: (String) -> Unit,
    onUseEnclosure: (String) -> Unit,
    defaultSats: Long = 210,
    episodeKey: String? = null,
    boostMessageReset: Int = 0,
    onBoost: (Long, String) -> Unit = { _, _ -> },
    onOpenBoosts: () -> Unit = {},
    comments: @Composable () -> Unit = {},
) {
    when (tab) {
        DossierTab.Notes -> NotesTab(details, onSeek, onUseEnclosure)
        DossierTab.Chapters -> ChaptersTab(details, positionMs, onSeek)
        DossierTab.Transcript -> TranscriptTab(details, positionMs, onSeek)
        DossierTab.People -> PeopleTab(details)
        DossierTab.Nostr -> comments()
        DossierTab.Boost -> SupportTab(
            details,
            onSubscribe,
            defaultSats,
            episodeKey,
            boostMessageReset,
            onBoost,
            onOpenBoosts,
        )
    }
}

@Composable
private fun NotesTab(details: EpisodeDetails, onSeek: (Long) -> Unit, onUseEnclosure: (String) -> Unit) {
    val chrome = LocalChrome.current
    if (details.live) AccentLabel("Live", modifier = Modifier.padding(top = 4.dp))
    details.location?.let { place ->
        Text("Ort: ${place.name}${place.geo?.let { " ($it)" }.orEmpty()}", color = chrome.onPage, modifier = Modifier.padding(top = 8.dp))
    }
    details.license?.let { license ->
        val label = license.name.ifBlank { license.url }.ifBlank { "Lizenz" }
        Text("Lizenz: $label", color = chrome.onPage, modifier = Modifier.padding(top = 4.dp))
    }
    details.podcastGuid?.let { Text("GUID: $it", style = MaterialTheme.typography.bodySmall, color = chrome.muted, modifier = Modifier.padding(top = 4.dp)) }
    details.txt.forEach { tag ->
        Text(listOfNotNull(tag.purpose, tag.value).joinToString(": "), style = MaterialTheme.typography.bodySmall, color = chrome.muted)
    }
    details.trailers.forEach { trailer ->
        Text("Trailer: ${trailer.title}", color = chrome.onPage, modifier = Modifier.padding(top = 4.dp))
    }
    details.soundbites.forEach { bite ->
        FrameButton(
            "Soundbite ${formatClock(bite.startMs)} ${bite.title}",
            onClick = { onSeek(bite.startMs) },
            primary = false,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
    if (details.html.contains('<')) HtmlNotes(details.html)
    else if (details.description.isNotBlank()) Text(details.description, color = chrome.onPage, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
    else Text("Keine Shownotes.", color = chrome.muted, modifier = Modifier.padding(top = 12.dp))
    if (details.alternates.size > 1) {
        Text("Qualität", style = MaterialTheme.typography.titleSmall, color = chrome.onPage, modifier = Modifier.padding(top = 16.dp))
        details.alternates.distinctBy { it.url }.forEach { source ->
            FrameButton(
                listOfNotNull(source.type, source.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbit/s" }, "abspielen").joinToString(" · "),
                onClick = { onUseEnclosure(source.url) },
                primary = false,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun ChaptersTab(details: EpisodeDetails, positionMs: Long, onSeek: (Long) -> Unit) {
    val chrome = LocalChrome.current
    if (details.chapters.isEmpty()) {
        Text("Keine Kapitel. Weder podcast:chapters noch ID3-Kapitel.", color = chrome.muted, modifier = Modifier.padding(top = 4.dp))
        return
    }
    val context = LocalContext.current
    details.chapters.forEach { chapter ->
        val later = details.chapters.any { it.startMs > chapter.startMs && positionMs >= it.startMs }
        val current = positionMs >= chapter.startMs && !later
        Row(
            Modifier.fillMaxWidth().clickable { onSeek(chapter.startMs) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!chapter.imageUrl.isNullOrBlank()) {
                Artwork(chapter.imageUrl, chapter.title, Modifier.size(40.dp))
                Spacer(Modifier.size(8.dp))
            }
            Text(
                "${formatClock(chapter.startMs)}  ${chapter.title}",
                color = if (current) chrome.accent else chrome.onPage,
                modifier = Modifier.weight(1f),
            )
            if (!chapter.url.isNullOrBlank()) {
                FrameChip("Link", selected = false, onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(chapter.url))) }
                })
            }
        }
    }
}

@Composable
fun TranscriptTab(details: EpisodeDetails, positionMs: Long, onSeek: (Long) -> Unit) {
    val chrome = LocalChrome.current
    var query by remember { mutableStateOf("") }
    if (details.cues.isEmpty() && details.transcripts.isEmpty()) {
        Text("Kein Transkript im Feed.", color = chrome.muted, modifier = Modifier.padding(top = 4.dp))
        return
    }
    if (details.cues.isEmpty()) {
        Text("Transkript wird geladen …", color = chrome.onPage, modifier = Modifier.padding(top = 4.dp))
        return
    }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text("Im Transkript suchen") },
        singleLine = true,
        colors = chromeFieldColors(),
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    )
    val needle = query.trim()
    val shown = if (needle.isEmpty()) {
        val index = details.cues.indexOfFirst { positionMs in it.startMs until it.endMs }.coerceAtLeast(0)
        details.cues.drop((index - 8).coerceAtLeast(0)).take(40)
    } else {
        details.cues.filter { it.text.contains(needle, ignoreCase = true) }.take(80)
    }
    shown.forEach { cue ->
        val active = positionMs in cue.startMs until cue.endMs
        Text(
            cue.text,
            color = if (active) chrome.accent else chrome.onPage,
            modifier = Modifier.fillMaxWidth().clickable { onSeek(cue.startMs) }.padding(vertical = 4.dp),
        )
    }
    if (needle.isEmpty() && details.cues.size > shown.size) {
        Text("${details.cues.size} Zeilen, Ausschnitt um die Wiedergabe.", style = MaterialTheme.typography.bodySmall, color = chrome.muted)
    }
}

@Composable
private fun PeopleTab(details: EpisodeDetails) {
    val chrome = LocalChrome.current
    val context = LocalContext.current
    if (details.persons.isEmpty()) {
        Text("Keine Personen im Feed.", color = chrome.muted, modifier = Modifier.padding(top = 4.dp))
        return
    }
    details.persons.forEach { person ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(person.img, person.name, Modifier.size(48.dp))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(person.name, style = MaterialTheme.typography.titleSmall, color = chrome.onPage)
                Text(listOfNotNull(person.role, person.group).joinToString(" · "), color = chrome.muted)
            }
            if (!person.href.isNullOrBlank()) {
                FrameChip("Link", selected = false, onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(person.href))) }
                })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SupportTab(
    details: EpisodeDetails,
    onSubscribe: (String) -> Unit,
    defaultSats: Long,
    episodeKey: String?,
    boostMessageReset: Int,
    onBoost: (Long, String) -> Unit,
    onOpenBoosts: () -> Unit,
) {
    val chrome = LocalChrome.current
    val context = LocalContext.current
    var amountText by remember(defaultSats) { mutableStateOf(defaultSats.toString()) }
    var boostMessage by remember(episodeKey, boostMessageReset) { mutableStateOf("") }
    val amount = amountText.toLongOrNull()
    val amountValid = amount != null && amount > 0
    if (details.funding.isEmpty() && details.value.isEmpty() && details.podroll.isEmpty()) {
        Text("Keine Funding- oder Value-Angaben.", color = chrome.muted, modifier = Modifier.padding(top = 4.dp))
    }
    details.funding.forEach { link ->
        FrameButton(
            link.title.ifBlank { "Unterstützen" },
            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url))) } },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
    }
    if (details.value.isNotEmpty()) {
        Text("Value4Value", style = MaterialTheme.typography.titleSmall, color = chrome.onPage, modifier = Modifier.padding(top = 16.dp))
        details.valueSuggested?.let { Text("Vorschlag aus dem Feed: $it", color = chrome.onPage) }
        Text(
            if (Payments.enabled) {
                "Empfänger und Splits. Ein Boost geht über Alby Hub (NWC), Streaming-Sats kommen später."
            } else {
                "Empfänger und Splits. Zahlungen sind in dieser Fassung aus."
            },
            color = chrome.muted,
            style = MaterialTheme.typography.bodySmall,
        )
        if (Payments.enabled) {
            FlowRow(modifier = Modifier.padding(top = 12.dp)) {
                listOf(21L, 210L, 1000L, 2100L).forEach { suggestion ->
                    FrameChip(
                        label = "$suggestion",
                        selected = amount == suggestion,
                        onClick = { amountText = suggestion.toString() },
                        modifier = Modifier.padding(end = 8.dp, bottom = 8.dp),
                    )
                }
            }
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it.filter { char -> char.isDigit() }.take(7) },
                label = { Text("Sats") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = chromeFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = boostMessage,
                onValueChange = { boostMessage = it.take(BoostText.MESSAGE_MAX) },
                label = { Text("Nachricht (optional)") },
                colors = chromeFieldColors(),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            FrameButton(
                if (amountValid) "$amount sats boosten" else "Boost senden",
                onClick = { if (amountValid) onBoost(amount!!, boostMessage) },
                enabled = amountValid,
                primary = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            FrameButton("Boost-Verlauf", onClick = onOpenBoosts, primary = false, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        if (details.timeSplits.isNotEmpty()) {
            Text(
                "Zeitfenster ändern die Empfänger an der aktuellen Stelle.",
                style = MaterialTheme.typography.bodySmall,
                color = chrome.muted,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        details.value.forEach { recipient ->
            Text(
                listOfNotNull(recipient.name, recipient.type, recipient.address, recipient.split?.let { "$it %" }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = chrome.onPage,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    val recommendations = details.podrollRows.ifEmpty {
        details.podroll.map { item ->
            PodrollRow(
                title = PodrollNames.displayTitle(item.title, null, null, item.feedUrl, loading = item.title.isNullOrBlank()),
                feedUrl = item.feedUrl,
                subscribed = false,
                loading = item.title.isNullOrBlank() && !item.feedUrl.isNullOrBlank(),
            )
        }
    }
    if (recommendations.isNotEmpty()) {
        Text("Empfehlungen", style = MaterialTheme.typography.titleSmall, color = chrome.onPage, modifier = Modifier.padding(top = 16.dp))
        recommendations.forEach { row ->
            val url = row.feedUrl
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.title,
                    color = if (row.loading) chrome.muted else chrome.onPage,
                    modifier = Modifier.weight(1f),
                )
                when {
                    row.subscribed -> FrameChip("Abonniert", selected = false, onClick = {})
                    !url.isNullOrBlank() -> FrameChip("Abonnieren", selected = true, onClick = { onSubscribe(url) })
                }
            }
        }
    }
}

@Composable
private fun HtmlNotes(html: String) {
    val color = LocalChrome.current.onSurfaceArgb()
    androidx.compose.ui.viewinterop.AndroidView(
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
        factory = { context ->
            android.widget.TextView(context).apply {
                movementMethod = android.text.method.LinkMovementMethod.getInstance()
            }
        },
        update = { view ->
            view.setTextColor(color)
            view.text = androidx.core.text.HtmlCompat.fromHtml(html, androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT)
        },
    )
}

@Composable
private fun ChromeColors.onSurfaceArgb(): Int = onPage.toArgb()
