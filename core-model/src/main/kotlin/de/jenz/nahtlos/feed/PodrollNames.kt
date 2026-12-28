package de.jenz.nahtlos.feed

import de.jenz.nahtlos.model.RemoteItem
import java.net.URI

/** Lokal gespeicherter Podcast, gegen den eine Podroll-Empfehlung aufgelöst wird. */
data class PodrollLocal(
    val title: String,
    val feedUrl: String,
    val podcastGuid: String?,
)

/**
 * Anzeigename und Abo-Stand einer `<podcast:remoteItem>`-Empfehlung.
 * Die rohe feedGuid erscheint nie als Titel.
 */
object PodrollNames {
    fun match(item: RemoteItem, locals: List<PodrollLocal>): PodrollLocal? {
        val guid = item.feedGuid?.trim()?.takeIf { it.isNotEmpty() }
        if (guid != null) {
            locals.firstOrNull { local ->
                local.podcastGuid?.trim()?.equals(guid, ignoreCase = true) == true
            }?.let { return it }
        }
        val url = normalizedUrl(item.feedUrl) ?: return null
        return locals.firstOrNull { local ->
            normalizedUrl(local.feedUrl)?.equals(url, ignoreCase = true) == true
        }
    }

    fun displayTitle(
        itemTitle: String?,
        localTitle: String?,
        fetchedTitle: String?,
        feedUrl: String?,
        loading: Boolean,
    ): String {
        localTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        itemTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        fetchedTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        hostOf(feedUrl)?.let { return it }
        return if (loading) "…" else "Podcast"
    }

    fun hostOf(feedUrl: String?): String? {
        val raw = feedUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val host = runCatching { URI(raw).host }.getOrNull()?.trim().orEmpty()
        if (host.isNotEmpty()) return host
        return raw.substringAfter("://", raw)
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore("#")
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    fun normalizedUrl(feedUrl: String?): String? =
        feedUrl?.let { EpisodeKeys.normalizeFeedUrl(it) }?.takeIf { it.isNotEmpty() }
}
