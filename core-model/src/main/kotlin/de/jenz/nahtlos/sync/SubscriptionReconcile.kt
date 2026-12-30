package de.jenz.nahtlos.sync

/**
 * Abgleich der Aboliste mit dem Server.
 *
 * Ist die Serverliste leer und lokal gibt es Abos, gilt das als frischer Server:
 * lokal behalten und hochladen. Hat der Server schon Abos, bleibt das normale
 * Löschen: fehlt eine URL auf dem Server und sie ist nicht zum Löschen vorgemerkt,
 * verschwindet das lokale Abo.
 */
object SubscriptionReconcile {
    fun keepLocalAndUpload(remoteCount: Int, localCount: Int): Boolean =
        remoteCount == 0 && localCount > 0

    fun localUrlsToDelete(
        remoteUrls: Set<String>,
        local: List<LocalSubscription>,
        pendingDeletes: Set<String>,
    ): List<String> {
        if (keepLocalAndUpload(remoteUrls.size, local.size)) return emptyList()
        return local.mapNotNull { podcast ->
            if (podcast.needsSync) return@mapNotNull null
            if (podcast.feedUrl in pendingDeletes) return@mapNotNull null
            if (podcast.feedUrl !in remoteUrls) podcast.feedUrl else null
        }
    }

    data class LocalSubscription(
        val feedUrl: String,
        val needsSync: Boolean,
    )
}

object OutboxPolicy {
    fun shouldQueue(serverConfigured: Boolean): Boolean = serverConfigured

    fun shouldClearOnStart(serverConfigured: Boolean): Boolean = !serverConfigured
}
