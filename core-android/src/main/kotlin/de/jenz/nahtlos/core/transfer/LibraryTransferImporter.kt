package de.jenz.nahtlos.core.transfer

import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.core.db.EpisodeEntity
import de.jenz.nahtlos.core.db.NahtlosDatabase
import de.jenz.nahtlos.core.db.PodcastEntity
import de.jenz.nahtlos.core.feed.FeedRefresh
import de.jenz.nahtlos.core.feed.FeedRefreshWork
import de.jenz.nahtlos.core.feed.FeedRepository
import de.jenz.nahtlos.core.playlist.PlaylistRepository
import de.jenz.nahtlos.core.sync.SettingsStore
import de.jenz.nahtlos.core.sync.SyncRepository
import de.jenz.nahtlos.feed.EpisodeKeys
import de.jenz.nahtlos.opml.OpmlOutline
import de.jenz.nahtlos.playlist.PlaylistEntry
import de.jenz.nahtlos.transfer.LibraryTransfer
import de.jenz.nahtlos.transfer.LibraryTransferMerge
import de.jenz.nahtlos.transfer.TransferPayload
import javax.inject.Inject
import javax.inject.Singleton

data class TransferImportResult(
    val subscriptions: Int,
    val playlist: Int,
)

/**
 * Übernimmt Abos und Playlist ergänzend. Vorhandenes bleibt, nichts wird gelöscht.
 */
@Singleton
class LibraryTransferImporter @Inject constructor(
    private val db: NahtlosDatabase,
    private val feeds: FeedRepository,
    private val playlists: PlaylistRepository,
    private val feedRefresh: FeedRefreshWork,
    private val settings: SettingsStore,
    private val sync: SyncRepository,
) {
    suspend fun import(payload: TransferPayload): TransferImportResult {
        val existingUrls = db.podcasts().all().map { it.feedUrl }.toSet()
        val fresh = LibraryTransferMerge.newSubscriptions(payload.subscriptions, existingUrls)
        if (fresh.isNotEmpty()) {
            feeds.rememberOutlines(fresh.map { OpmlOutline(it.title.ifBlank { it.feedUrl }, it.feedUrl) })
            for (sub in fresh) {
                val stored = db.podcasts().byFeedUrl(EpisodeKeys.normalizeFeedUrl(sub.feedUrl)) ?: continue
                if (!sub.feedGuid.isNullOrBlank() || !sub.artworkUrl.isNullOrBlank() || sub.title.isNotBlank()) {
                    db.podcasts().upsert(
                        stored.copy(
                            title = sub.title.ifBlank { stored.title },
                            podcastGuid = sub.feedGuid?.ifBlank { null } ?: stored.podcastGuid,
                            imageUrl = sub.artworkUrl?.ifBlank { null } ?: stored.imageUrl,
                        ),
                    )
                }
            }
        }
        for (item in payload.playlist) {
            ensureEpisode(item.feedUrl, item.podcastTitle, item.episodeGuid, item.enclosureUrl, item.title, item.publishedAt, LibraryTransfer.episodeKey(item))
        }
        val current = playlists.current()
        val append = LibraryTransferMerge.playlistToAppend(
            payload.playlist,
            current.items.map { it.episodeKey }.toSet(),
        )
        if (append.isNotEmpty()) {
            playlists.add(
                append.map { item ->
                    PlaylistEntry(
                        episodeKey = item.episodeKey.ifBlank { LibraryTransfer.episodeKey(item) },
                        publishedAt = item.publishedAt,
                        title = item.title,
                        podcastTitle = item.podcastTitle,
                        feedUrl = item.feedUrl,
                        enclosureUrl = item.enclosureUrl,
                    )
                },
            )
        }
        feedRefresh.schedule()
        AppLog.record(
            "Übertrag",
            "Vom Telefon übernommen: ${payload.subscriptions.size} Abos, ${payload.playlist.size} Playlist-Folgen. Ergänzt, nichts gelöscht.",
        )
        if (settings.read().configured) {
            runCatching { sync.pullAndMerge(force = true) }
        }
        return TransferImportResult(payload.subscriptions.size, payload.playlist.size)
    }

    private suspend fun ensureEpisode(
        feedUrl: String,
        podcastTitle: String,
        episodeGuid: String?,
        enclosureUrl: String,
        title: String,
        publishedAt: Long,
        episodeKey: String,
    ) {
        val url = EpisodeKeys.normalizeFeedUrl(feedUrl)
        if (url.isBlank() || enclosureUrl.isBlank() || episodeKey.isBlank()) return
        var podcast = db.podcasts().byFeedUrl(url)
        if (podcast == null) {
            feeds.rememberOutlines(listOf(OpmlOutline(podcastTitle.ifBlank { url }, url)))
            podcast = db.podcasts().byFeedUrl(url) ?: PodcastEntity(
                id = EpisodeKeys.podcastId(null, url),
                feedUrl = url,
                title = podcastTitle.ifBlank { url },
                description = "",
                imageUrl = null,
                podcastGuid = null,
                author = null,
                link = null,
                personsJson = "[]",
                lastFetchedAt = 0,
                needsSync = true,
                refreshStatus = FeedRefresh.PENDING,
            ).also { db.podcasts().upsert(it) }
        }
        if (db.episodes().get(episodeKey) != null) return
        db.episodes().upsertAll(
            listOf(
                EpisodeEntity(
                    episodeKey = episodeKey,
                    podcastId = podcast.id,
                    title = title.ifBlank { "Folge" },
                    description = "",
                    enclosureUrl = enclosureUrl,
                    mimeType = null,
                    guid = episodeGuid,
                    durationMs = null,
                    publishedAt = publishedAt.takeIf { it > 0L },
                    imageUrl = podcast.imageUrl,
                    chaptersJson = "[]",
                    chaptersUrl = null,
                    transcriptsJson = "[]",
                    personsJson = "[]",
                ),
            ),
        )
    }
}
