package de.jenz.nahtlos.core.nostr

import de.jenz.nahtlos.nostr.CommentThread
import de.jenz.nahtlos.nostr.EpisodeComment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class NostrViewModelTest {
    @Test
    fun episodeChangeClearsNoticeAndEpisodeFields() = runTest {
        val session = NostrFeedSession(this) { guid -> loaded(guid, likes = if (guid == "folge-a") 4 else 1) }
        var notice = ""
        var noticeIsError = false
        session.onEpisodeReset = {
            notice = ""
            noticeIsError = false
        }
        session.load("folge-a")
        advanceUntilIdle()
        notice = "Like gesendet."
        assertEquals(4, session.state.value.episodeLikes)
        assertEquals("folge-a", session.state.value.loadedGuid)

        session.load("folge-b")
        assertEquals("", notice)
        assertFalse(noticeIsError)
        assertEquals(0, session.state.value.episodeLikes)
        assertEquals(0, session.state.value.comments.size)
        assertEquals("", session.state.value.loadedGuid)
        advanceUntilIdle()
        assertEquals(1, session.state.value.episodeLikes)
        assertEquals("folge-b", session.state.value.loadedGuid)
        assertEquals("", notice)
    }

    @Test
    fun blankGuidResetsEpisodeFieldsAndNotice() = runTest {
        val session = NostrFeedSession(this) { loaded(it, likes = 3) }
        var notice = ""
        session.onEpisodeReset = { notice = "" }
        session.load("folge-a")
        advanceUntilIdle()
        notice = "Kommentar gesendet."
        session.load(null)
        assertEquals("", notice)
        assertEquals(0, session.state.value.episodeLikes)
        assertEquals("", session.state.value.loadedGuid)
        assertEquals("", session.state.value.boundGuid)
        session.load("   ")
        assertEquals("", session.state.value.boundGuid)
    }

    @Test
    fun sameEpisodeWithoutForceDoesNotReload() = runTest {
        var fetches = 0
        val session = NostrFeedSession(this) {
            fetches += 1
            loaded(it, likes = fetches)
        }
        session.load("folge-a")
        advanceUntilIdle()
        session.load("folge-a")
        advanceUntilIdle()
        assertEquals(1, fetches)
        assertEquals(1, session.state.value.episodeLikes)
    }

    @Test
    fun forceReloadFetchesAgainEvenWhenGuidIsUnchanged() = runTest {
        var fetches = 0
        val session = NostrFeedSession(this) {
            fetches += 1
            loaded(it, likes = fetches)
        }
        session.load("folge-a")
        advanceUntilIdle()
        session.load("folge-a", force = true)
        advanceUntilIdle()
        assertEquals(2, fetches)
        assertEquals(2, session.state.value.episodeLikes)
        assertEquals("folge-a", session.state.value.loadedGuid)
    }

    @Test
    fun staleResultIsIgnoredAfterEpisodeChange() = runTest {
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
        assertEquals(0, session.state.value.episodeLikes)
        assertTrue(session.state.value.comments.isEmpty())
        assertEquals("folge-b", session.state.value.boundGuid)
        assertTrue(session.state.value.loading)
        second.complete(loaded("folge-b", likes = 2, body = "neu"))
        advanceUntilIdle()
        assertEquals(2, session.state.value.episodeLikes)
        assertEquals("neu", session.state.value.comments.single().body)
        assertEquals("folge-b", session.state.value.loadedGuid)
        assertFalse(session.state.value.loading)
    }

    @Test
    fun staleErrorDoesNotSurfaceAfterEpisodeChange() = runTest {
        val first = CompletableDeferred<LoadedComments>()
        val session = NostrFeedSession(this) { guid ->
            if (guid == "folge-a") first.await() else loaded(guid, likes = 1)
        }
        var error: String? = null
        session.onLoadError = { error = it.message }
        session.load("folge-a")
        runCurrent()
        session.load("folge-b")
        advanceUntilIdle()
        first.completeExceptionally(IllegalStateException("Relay weg"))
        runCurrent()
        assertEquals(null, error)
        assertEquals("folge-b", session.state.value.loadedGuid)
        assertEquals(1, session.state.value.episodeLikes)
        assertFalse(session.state.value.loading)
    }

    @Test
    fun loadSetsLoadingUntilCurrentJobFinishes() = runTest {
        val pending = CompletableDeferred<LoadedComments>()
        val session = NostrFeedSession(this) { pending.await() }
        assertFalse(session.state.value.loading)
        session.load("folge-a")
        assertTrue(session.state.value.loading)
        runCurrent()
        assertTrue(session.state.value.loading)
        pending.complete(loaded("folge-a", likes = 2))
        advanceUntilIdle()
        assertFalse(session.state.value.loading)
        assertEquals("folge-a", session.state.value.loadedGuid)
        assertEquals(2, session.state.value.episodeLikes)
    }

    @Test
    fun loadErrorClearsLoadingForCurrentEpisode() = runTest {
        val pending = CompletableDeferred<LoadedComments>()
        val session = NostrFeedSession(this) { pending.await() }
        var error: String? = null
        session.onLoadError = { error = it.message }
        session.load("folge-a")
        runCurrent()
        assertTrue(session.state.value.loading)
        pending.completeExceptionally(IllegalStateException("Relay weg"))
        advanceUntilIdle()
        assertEquals("Relay weg", error)
        assertFalse(session.state.value.loading)
        assertEquals("", session.state.value.loadedGuid)
    }

    @Test
    fun guidChangeKeepsLoadingUntilTheNewLoadFinishes() = runTest {
        val first = CompletableDeferred<LoadedComments>()
        val second = CompletableDeferred<LoadedComments>()
        val session = NostrFeedSession(this) { guid ->
            if (guid == "folge-a") first.await() else second.await()
        }
        session.load("folge-a")
        runCurrent()
        assertTrue(session.state.value.loading)
        session.load("folge-b")
        assertTrue(session.state.value.loading)
        assertEquals("folge-b", session.state.value.boundGuid)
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
    fun staleErrorDoesNotClearLoadingOfTheNewLoad() = runTest {
        val first = CompletableDeferred<LoadedComments>()
        val second = CompletableDeferred<LoadedComments>()
        val session = NostrFeedSession(this) { guid ->
            if (guid == "folge-a") first.await() else second.await()
        }
        var error: String? = null
        session.onLoadError = { error = it.message }
        session.load("folge-a")
        runCurrent()
        session.load("folge-b")
        runCurrent()
        first.completeExceptionally(IllegalStateException("Relay weg"))
        runCurrent()
        assertEquals(null, error)
        assertTrue(session.state.value.loading)
        assertEquals("folge-b", session.state.value.boundGuid)
        second.complete(loaded("folge-b", likes = 1))
        advanceUntilIdle()
        assertFalse(session.state.value.loading)
        assertEquals("folge-b", session.state.value.loadedGuid)
    }

    @Test
    fun forceReloadKeepsCommentsVisibleWhileLoading() = runTest {
        val first = CompletableDeferred<LoadedComments>()
        val second = CompletableDeferred<LoadedComments>()
        var fetches = 0
        val session = NostrFeedSession(this) {
            fetches += 1
            if (fetches == 1) first.await() else second.await()
        }
        session.load("folge-a")
        runCurrent()
        first.complete(loaded("folge-a", likes = 3, body = "alt"))
        advanceUntilIdle()
        assertFalse(session.state.value.loading)
        assertEquals("alt", session.state.value.comments.single().body)

        session.load("folge-a", force = true)
        assertTrue(session.state.value.loading)
        assertEquals("alt", session.state.value.comments.single().body)
        runCurrent()
        second.complete(loaded("folge-a", likes = 4, body = "neu"))
        advanceUntilIdle()
        assertFalse(session.state.value.loading)
        assertEquals("neu", session.state.value.comments.single().body)
        assertEquals(4, session.state.value.episodeLikes)
    }

    @Test
    fun blankGuidClearsLoading() = runTest {
        val pending = CompletableDeferred<LoadedComments>()
        val session = NostrFeedSession(this) { pending.await() }
        session.load("folge-a")
        runCurrent()
        assertTrue(session.state.value.loading)
        session.load(null)
        assertFalse(session.state.value.loading)
        assertEquals("", session.state.value.boundGuid)
        pending.complete(loaded("folge-a", likes = 1))
        runCurrent()
        assertFalse(session.state.value.loading)
        assertTrue(session.state.value.comments.isEmpty())
    }

    @Test
    fun blockingLoadHidesWhenThisEpisodeAlreadyHasAStand() {
        val loaded = NostrUi(loading = true, loadedGuid = "folge-a")
        assertFalse(loaded.showsBlockingLoad("folge-a"))
        assertTrue(NostrUi(loading = true).showsBlockingLoad("folge-a"))
        assertFalse(NostrUi(loading = false, loadedGuid = "folge-a").showsBlockingLoad("folge-a"))
        assertTrue(loaded.showsBlockingLoad("folge-b"))
    }

    @Test
    fun ostrichDrawableUsesTheApprovedPath() {
        val xml = listOf(
            File("src/main/res/drawable/ic_nostr_ostrich.xml"),
            File("core-android/src/main/res/drawable/ic_nostr_ostrich.xml"),
        ).first { it.isFile }.readText()
        assertTrue(xml.contains("android:viewportWidth=\"24\""))
        assertTrue(xml.contains("android:viewportHeight=\"24\""))
        assertTrue(xml.contains("android:fillColor=\"#FFFFFFFF\""))
        assertTrue(
            xml.contains(
                "M 16.0 2.0 C 17.1 2.0 17.9 2.6 18.1 3.5 L 20.4 4.0 L 18.1 4.8 C 17.9 5.5 17.3 5.9 16.7 6.0 C 16.5 7.6 16.4 9.5 16.6 11.4 C 16.8 13.4 15.6 15.2 13.5 15.8 L 14.3 18.4 L 13.6 21.4 L 15.4 21.8 L 15.1 22.6 L 12.4 22.3 L 13.0 18.6 L 12.1 16.1 C 11.4 16.2 10.6 16.3 9.9 16.2 L 9.5 18.7 L 10.3 21.6 L 11.8 22.0 L 11.5 22.7 L 9.1 22.4 L 8.2 18.7 L 8.4 16.0 C 6.0 15.6 4.1 14.2 3.1 12.3 C 2.5 11.1 2.8 10.2 3.9 10.0 C 3.5 9.1 4.3 8.4 5.5 8.5 C 6.8 7.8 8.7 7.6 10.6 8.1 C 12.3 8.5 13.6 9.5 14.4 10.7 C 14.5 9.1 14.7 7.1 14.8 5.5 C 14.3 5.0 14.1 4.2 14.2 3.5 C 14.4 2.6 15.1 2.0 16.0 2.0 Z",
            ),
        )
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
