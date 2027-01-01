package de.jenz.nahtlos.core.nostr

import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.nostr.CommentAuthor
import de.jenz.nahtlos.nostr.NostrKeys
import de.jenz.nahtlos.nostr.PodcastNostr
import de.jenz.nahtlos.wallet.SignedEvent
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Liest Kommentare, Faden und Profile mit einem Gesamtbudget.
 * Was bis zum Timeout da ist, bleibt als Teilergebnis erhalten.
 */
internal object NostrFeedLoader {
    const val TIMEOUT_MS = 12_000L
    const val COMMENT_QUERY_MS = 6_000L
    const val THREAD_QUERY_MS = 3_500L
    const val AUTHOR_QUERY_MS = 2_500L

    suspend fun load(
        episodeGuid: String,
        relays: List<String>,
        query: suspend (relays: List<String>, filters: List<String>, timeoutMs: Long) -> List<SignedEvent>,
        timeoutMs: Long = TIMEOUT_MS,
    ): LoadedComments {
        if (episodeGuid.isBlank()) return LoadedComments()
        var first = emptyList<SignedEvent>()
        var second = emptyList<SignedEvent>()
        var authors = emptyMap<String, CommentAuthor>()
        AppLog.record("Nostr", "Feed-Abfrage Start, ${relays.size} Relays.")
        val finished = withTimeoutOrNull(timeoutMs) {
            first = query(relays, PodcastNostr.commentFilters(episodeGuid), COMMENT_QUERY_MS)
            val ids = first.filter { it.kind == 1 || it.kind == 1111 }.map { it.id }
            if (ids.isNotEmpty()) {
                second = query(relays, PodcastNostr.threadFilters(ids), THREAD_QUERY_MS)
            }
            val thread = threadOf(first, second, episodeGuid)
            val people = peopleOf(thread)
            if (people.isNotEmpty()) {
                authors = authorsOf(people, relays, query)
            }
            true
        }
        val thread = threadOf(first, second, episodeGuid)
        if (finished == null) {
            AppLog.record(
                "Nostr",
                "Feed-Abfrage Timeout, ${relays.size} Relays, ${thread.comments.size} Kommentare.",
            )
        } else {
            AppLog.record(
                "Nostr",
                "Feed-Abfrage Ende, ${relays.size} Relays, ${thread.comments.size} Kommentare.",
            )
        }
        return LoadedComments(thread, authors)
    }

    private fun threadOf(
        first: List<SignedEvent>,
        second: List<SignedEvent>,
        episodeGuid: String,
    ) = PodcastNostr.thread(
        (first + second).filter { NostrKeys.valid(it) }.distinctBy { it.id },
        episodeGuid,
    )

    private fun peopleOf(thread: de.jenz.nahtlos.nostr.CommentThread): Set<String> =
        thread.comments.flatMap { comment -> listOf(comment.pubkey) + comment.replies.map { it.pubkey } }.toSet()

    private suspend fun authorsOf(
        people: Set<String>,
        relays: List<String>,
        query: suspend (List<String>, List<String>, Long) -> List<SignedEvent>,
    ): Map<String, CommentAuthor> {
        val listed = people.joinToString(",") { "\"$it\"" }
        val found = query(
            relays,
            listOf("""{"kinds":[0],"authors":[$listed],"limit":${people.size}}"""),
            AUTHOR_QUERY_MS,
        )
        return found.filter { it.kind == 0 && it.pubkey in people && NostrKeys.valid(it) }
            .groupBy { it.pubkey }
            .mapValues { (_, events) -> PodcastNostr.profile(events.maxBy { it.createdAt }.content) }
    }
}
