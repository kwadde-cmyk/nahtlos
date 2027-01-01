package de.jenz.nahtlos.core.nostr

import de.jenz.nahtlos.nostr.NostrKeys
import de.jenz.nahtlos.nostr.PodcastNostr
import de.jenz.nahtlos.wallet.NostrEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NostrFeedLoaderTest {
    @Test
    fun timeoutKeepsCommentsFromRelaysThatAlreadyAnswered() = runTest {
        val guid = "folge-a"
        val comment = NostrEvent.signed(
            NostrKeys.generateSecret(),
            1,
            listOf(listOf("i", PodcastNostr.itemTag(guid))),
            "Teilstand",
            1_700_000_000,
        )
        val loaded = NostrFeedLoader.load(
            episodeGuid = guid,
            relays = listOf("wss://relay.example"),
            query = { _, filters, _ ->
                when {
                    filters.any { it.contains("\"kinds\":[0]") } -> {
                        delay(60_000)
                        emptyList()
                    }
                    filters.any { it.contains("\"#e\"") } -> emptyList()
                    else -> listOf(comment)
                }
            },
            timeoutMs = 12_000,
        )
        assertEquals(1, loaded.thread.comments.size)
        assertEquals("Teilstand", loaded.thread.comments.single().body)
        assertTrue(loaded.authors.isEmpty())
    }
}
