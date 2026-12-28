package de.jenz.nahtlos.core.feed

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.core.playlist.PlaylistRepository
import de.jenz.nahtlos.core.sync.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject
import javax.inject.Singleton

/** Unique connected-network job. Leaving the import screen does not cancel it. */
@Singleton
class FeedRefreshWork @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun schedule() {
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_NAME,
            ExistingWorkPolicy.KEEP,
            request(daily = false),
        )
    }

    /**
     * Full subscription pass. Appends behind a refresh that is already running so an import
     * in flight is not dropped, and waits until WorkManager has stored the job.
     */
    suspend fun scheduleDaily() {
        val operation = WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request(daily = true),
        )
        operation.result.await()
    }

    /** True while a daily pass is queued or running, including while it waits for a network. */
    suspend fun hasDailyPending(): Boolean {
        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(UNIQUE_NAME)
            .await()
        return infos.any { !it.state.isFinished && DAILY_TAG in it.tags }
    }

    private fun request(daily: Boolean) = OneTimeWorkRequestBuilder<FeedRefreshWorker>()
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build(),
        )
        .apply {
            if (daily) {
                addTag(DAILY_TAG)
                setInputData(workDataOf(KEY_DAILY to true))
            }
        }
        .build()

    companion object {
        const val UNIQUE_NAME = "nahtlos-feed-refresh"
        const val DAILY_TAG = "nahtlos-daily-feed-refresh"
        const val KEY_DAILY = "daily"
    }
}

class FeedRefreshWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(
            applicationContext,
            FeedRefreshEntryPoint::class.java,
        )
        val feeds = entry.feedRepository()
        val playlists = entry.playlistRepository()
        val settings = entry.settingsStore()
        val daily = inputData.getBoolean(FeedRefreshWork.KEY_DAILY, false)
        feeds.beginDiscovery()
        feeds.requeueUnplayable()
        feeds.requeueInterrupted()
        val gate = Semaphore(FeedRefresh.CONCURRENCY)
        while (true) {
            val batch = feeds.pendingRefresh()
            if (batch.isEmpty()) break
            coroutineScope {
                batch.map { podcast ->
                    async {
                        gate.withPermit {
                            try {
                                feeds.refresh(podcast.id)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Throwable) {
                                feeds.markFailed(podcast.id, error.message ?: error.javaClass.simpleName)
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        return finish(feeds, playlists, settings, daily)
    }

    private suspend fun finish(
        feeds: FeedRepository,
        playlists: PlaylistRepository,
        settings: SettingsStore,
        daily: Boolean,
    ): Result {
        val discovered = feeds.endDiscovery()
        val playlist = runCatching { playlists.refresh(discovered) }
        val error = playlist.exceptionOrNull()
        if (error is CancellationException) {
            feeds.rememberDiscovered(discovered)
            throw error
        }
        if (playlist.isFailure) {
            feeds.rememberDiscovered(discovered)
            AppLog.record("Playlist", "Aktualisieren nach dem Feed-Lauf fehlgeschlagen.", error)
            if (daily) return Result.retry()
        }
        runCatching { playlists.repairUnplayableEnclosures() }
        if (daily && playlist.isSuccess) {
            settings.markDailyFeedRefreshSucceeded(System.currentTimeMillis())
            AppLog.record("Feed", "Tägliches Abo-Update fertig.")
        }
        return Result.success()
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface FeedRefreshEntryPoint {
    fun feedRepository(): FeedRepository
    fun playlistRepository(): PlaylistRepository
    fun settingsStore(): SettingsStore
}
