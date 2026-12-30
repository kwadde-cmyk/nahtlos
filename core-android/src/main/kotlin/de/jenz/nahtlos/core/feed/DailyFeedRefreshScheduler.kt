package de.jenz.nahtlos.core.feed

import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.core.sync.SettingsStore
import de.jenz.nahtlos.feed.DailyFeedRefresh
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Höchstens ein voller Abo-Lauf pro 24 Stunden, unabhängig vom Sync-Server. */
@Singleton
class DailyFeedRefreshScheduler @Inject constructor(
    private val feeds: FeedRepository,
    private val feedRefresh: FeedRefreshWork,
    private val settings: SettingsStore,
) {
    private val gate = Mutex()

    suspend fun maybeSchedule() {
        gate.withLock {
            try {
                val now = System.currentTimeMillis()
                if (!DailyFeedRefresh.shouldEnqueue(
                        settings.lastDailyFeedRefreshAt(),
                        feedRefresh.hasDailyPending(),
                        now,
                    )
                ) {
                    return
                }
                feeds.requeueAll()
                feedRefresh.scheduleDaily()
                AppLog.record("Feed", "Tägliches Abo-Update eingeplant.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppLog.record("Feed", "Tägliches Abo-Update nicht eingeplant.", error)
            }
        }
    }
}
