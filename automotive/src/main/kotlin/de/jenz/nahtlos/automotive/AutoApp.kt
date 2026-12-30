package de.jenz.nahtlos.automotive

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.core.CrashLog
import de.jenz.nahtlos.core.PlaybackLog
import de.jenz.nahtlos.core.Payments
import de.jenz.nahtlos.core.artwork.ArtworkStore
import de.jenz.nahtlos.core.nostr.AmberSigner
import de.jenz.nahtlos.core.nostr.AmberSignerHolder
import de.jenz.nahtlos.core.feed.DailyFeedRefreshScheduler
import de.jenz.nahtlos.core.sync.RealtimeSync
import de.jenz.nahtlos.core.sync.SyncRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class AutoApp : Application() {
    @Inject lateinit var realtime: RealtimeSync
    @Inject lateinit var dailyFeeds: DailyFeedRefreshScheduler
    @Inject lateinit var sync: SyncRepository

    override fun onCreate() {
        Payments.enabled = BuildConfig.PAYMENTS_ENABLED
        CrashLog.install(this)
        AppLog.install(this)
        PlaybackLog.install(this)
        ArtworkStore.installCoil(this)
        super.onCreate()
        AmberSignerHolder.signer = AmberSigner(this)
        realtime.start()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { dailyFeeds.maybeSchedule() }
            runCatching { sync.clearOutboxWithoutServer() }
        }
    }
}
