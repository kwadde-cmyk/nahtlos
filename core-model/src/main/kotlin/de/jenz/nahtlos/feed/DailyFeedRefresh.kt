package de.jenz.nahtlos.feed

/**
 * Subscription feeds are refreshed at most once per 24 hours.
 *
 * [isDue] looks only at the last successful run. A job that is still queued
 * (for example while the device is offline) is not a success: [shouldEnqueue] stays
 * false while that job is pending so a later start does not fetch every feed again,
 * and the success timestamp is written only after the worker finishes.
 * If the queued job disappears without succeeding, the next start may enqueue again.
 */
object DailyFeedRefresh {
    const val INTERVAL_MS = 24L * 60L * 60L * 1000L

    fun isDue(lastSuccessAt: Long, now: Long): Boolean {
        if (lastSuccessAt <= 0L) return true
        return now - lastSuccessAt >= INTERVAL_MS
    }

    fun shouldEnqueue(lastSuccessAt: Long, workStillPending: Boolean, now: Long): Boolean =
        isDue(lastSuccessAt, now) && !workStillPending
}
