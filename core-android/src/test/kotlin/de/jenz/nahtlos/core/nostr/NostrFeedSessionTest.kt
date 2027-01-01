package de.jenz.nahtlos.core.nostr

import de.jenz.nahtlos.nostr.CommentThread
import de.jenz.nahtlos.nostr.EpisodeComment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NostrFeedSessionTest {
    @Test
    fun cancelledLoadClearsLoading() = runTest {
        val pending = CompletableDeferred<LoadedComments>()
        val parent = Job()
        val scope = CoroutineScope(coroutineContext + parent)
        val session = NostrFeedSession(scope, fetch = { pending.await() })
        session.load("folge-a")
        runCurrent()
        assertTrue(session.state.value.loading)
        parent.cancel()
        runCurrent()
        assertFalse(session.state.value.loading)
        pending.complete(loaded("folge-a", likes = 1))
        runCurrent()
        assertFalse(session.state.value.loading)
        assertTrue(session.state.value.comments.isEmpty())
    }

    @Test
    fun timeoutClearsLoadingAndKeepsPartialComments() = runTest {
        var fetches = 0
        val hang = CompletableDeferred<LoadedComments>()
        val session = NostrFeedSession(this, timeoutMs = 12_000) {
            fetches += 1
            if (fetches == 1) loaded(it, likes = 3, body = "teil") else hang.await()
        }
        session.load("folge-a")
        advanceUntilIdle()
        assertFalse(session.state.value.loading)
        assertEquals("teil", session.state.value.comments.single().body)

        session.load("folge-a", force = true)
        runCurrent()
        assertTrue(session.state.value.loading)
        assertEquals("teil", session.state.value.comments.single().body)
        advanceTimeBy(12_000)
        runCurrent()
        assertFalse(session.state.value.loading)
        assertEquals("teil", session.state.value.comments.single().body)
        assertEquals("folge-a", session.state.value.loadedGuid)
        hang.complete(loaded("folge-a", likes = 9, body = "spaet"))
        runCurrent()
        assertEquals("teil", session.state.value.comments.single().body)
        assertFalse(session.state.value.loading)
    }

    @Test
    fun staleJobDoesNotOverwriteNewerLoad() = runTest {
        val first = CompletableDeferred<LoadedComments>()
        val second = CompletableDeferred<LoadedComments>()
        val session = NostrFeedSession(this) { guid ->
            if (guid == "folge-a") first.await() else second.await()
        }
        session.load("folge-a")
        runCurrent()
        session.load("folge-b")
        runCurrent()
        first.complete(loaded("folge-a", likes = 9, body = "alt"))
        runCurrent()
        assertTrue(session.state.value.loading)
        assertTrue(session.state.value.comments.isEmpty())
        assertEquals("folge-b", session.state.value.boundGuid)
        second.complete(loaded("folge-b", likes = 2, body = "neu"))
        advanceUntilIdle()
        assertFalse(session.state.value.loading)
        assertEquals("neu", session.state.value.comments.single().body)
        assertEquals("folge-b", session.state.value.loadedGuid)
    }

    @Test
    fun forceReloadWhenOpeningTheTabEndsWithLoadingFalse() = runTest {
        var fetches = 0
        val session = NostrFeedSession(this) {
            fetches += 1
            loaded(it, likes = fetches, body = "stand-$fetches")
        }
        session.load("folge-a")
        advanceUntilIdle()
        assertFalse(session.state.value.loading)
        session.load("folge-a", force = true)
        advanceUntilIdle()
        assertEquals(2, fetches)
        assertFalse(session.state.value.loading)
        assertEquals("stand-2", session.state.value.comments.single().body)
        assertEquals("folge-a", session.state.value.loadedGuid)
    }

    @Test
    fun hangingFirstLoadTimesOutWithLoadingFalse() = runTest {
        val session = NostrFeedSession(this, timeoutMs = 12_000) {
            delay(60_000)
            loaded(it, likes = 1)
        }
        session.load("folge-a")
        runCurrent()
        assertTrue(session.state.value.loading)
        advanceTimeBy(12_000)
        runCurrent()
        assertFalse(session.state.value.loading)
        assertTrue(session.state.value.comments.isEmpty())
    }

    private fun loaded(guid: String, likes: Int, body: String = guid): LoadedComments = LoadedComments(
        thread = CommentThread(
            comments = listOf(
                EpisodeComment(
                    id = guid,
                    pubkey = "aa",
                    createdAt = 1,
                    body = body,
                    kind = 1,
                    likes = emptySet(),
                    zappedSats = 0,
                    replies = emptyList(),
                ),
            ),
            episodeLikes = likes,
            episodeZaps = likes.toLong(),
        ),
    )
}
