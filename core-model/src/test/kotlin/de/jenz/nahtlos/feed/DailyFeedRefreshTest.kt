package de.jenz.nahtlos.feed

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DailyFeedRefreshTest {
    private val now = 1_700_000_000_000L

    @Test
    fun firstRunAndADayOldSuccessAreDue() {
        assertTrue(DailyFeedRefresh.isDue(lastSuccessAt = 0L, now = now))
        assertTrue(DailyFeedRefresh.isDue(lastSuccessAt = -1L, now = now))
        assertTrue(DailyFeedRefresh.isDue(lastSuccessAt = now - DailyFeedRefresh.INTERVAL_MS, now = now))
        assertTrue(DailyFeedRefresh.shouldEnqueue(lastSuccessAt = 0L, workStillPending = false, now = now))
    }

    @Test
    fun aSuccessInsideTheSameDayDoesNotFetchAgain() {
        val last = now - DailyFeedRefresh.INTERVAL_MS + 1
        assertFalse(DailyFeedRefresh.isDue(last, now))
        assertFalse(DailyFeedRefresh.shouldEnqueue(last, workStillPending = false, now = now))
        assertFalse(DailyFeedRefresh.shouldEnqueue(last, workStillPending = true, now = now))
    }

    @Test
    fun aQueuedJobIsNotASuccessAndDoesNotStartASecondFetch() {
        assertTrue(DailyFeedRefresh.isDue(lastSuccessAt = 0L, now = now))
        assertFalse(DailyFeedRefresh.shouldEnqueue(lastSuccessAt = 0L, workStillPending = true, now = now))
        val stale = now - DailyFeedRefresh.INTERVAL_MS - 1
        assertTrue(DailyFeedRefresh.isDue(stale, now))
        assertFalse(DailyFeedRefresh.shouldEnqueue(stale, workStillPending = true, now = now))
        assertTrue(DailyFeedRefresh.shouldEnqueue(stale, workStillPending = false, now = now))
    }
}
