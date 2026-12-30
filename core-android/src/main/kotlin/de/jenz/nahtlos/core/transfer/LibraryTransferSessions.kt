package de.jenz.nahtlos.core.transfer

import de.jenz.nahtlos.core.AppLog
import de.jenz.nahtlos.core.db.NahtlosDatabase
import de.jenz.nahtlos.core.nostr.NostrSockets
import de.jenz.nahtlos.core.playlist.PlaylistRepository
import de.jenz.nahtlos.transfer.LibraryTransfer
import de.jenz.nahtlos.transfer.TransferException
import de.jenz.nahtlos.transfer.TransferKeyPair
import de.jenz.nahtlos.transfer.TransferOffer
import de.jenz.nahtlos.transfer.TransferPayload
import de.jenz.nahtlos.transfer.TransferPlaylistItem
import de.jenz.nahtlos.transfer.TransferReceipt
import de.jenz.nahtlos.transfer.TransferSubscription
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

data class CarTransferOffer(
    val qr: String,
    val createdAtMs: Long,
    val relays: List<String>,
)

/**
 * Wegwerf-Schlüssel nur im Speicher. Weder Geheimnis noch privater Schlüssel
 * werden persistiert oder geloggt.
 */
@Singleton
class CarLibraryTransfer @Inject constructor(
    http: OkHttpClient,
    private val importer: LibraryTransferImporter,
) {
    private val sockets = NostrSockets(http)
    private val gate = Mutex()
    private var keys: TransferKeyPair? = null
    private var secret: String? = null
    private var createdAtMs: Long = 0L
    private var relays: List<String> = LibraryTransfer.RELAYS

    fun start(): CarTransferOffer {
        wipe()
        val pair = LibraryTransfer.newKeyPair()
        val once = LibraryTransfer.newSecretHex()
        keys = pair
        secret = once
        createdAtMs = System.currentTimeMillis()
        relays = LibraryTransfer.RELAYS
        val qr = LibraryTransfer.encodeQr(TransferOffer(pair.pubkeyHex, once, relays))
        AppLog.record("Übertrag", "Auto wartet auf das Telefon. Relays: ${relays.size}.")
        return CarTransferOffer(qr = qr, createdAtMs = createdAtMs, relays = relays)
    }

    fun remainingMs(now: Long = System.currentTimeMillis()): Long =
        LibraryTransfer.remainingMs(createdAtMs, now)

    fun expired(now: Long = System.currentTimeMillis()): Boolean =
        createdAtMs <= 0L || LibraryTransfer.expired(createdAtMs, now)

    suspend fun awaitAndImport(): TransferImportResult {
        val pair = keys ?: throw TransferException("Kein offener Code.")
        val once = secret ?: throw TransferException("Kein offener Code.")
        val chunks = mutableMapOf<Int, ByteArray>()
        var total = -1
        var phonePubkey: String? = null
        val filter = """{"kinds":[${LibraryTransfer.KIND}],"#p":["${pair.pubkeyHex}"]}"""
        val timeout = remainingMs().coerceAtLeast(1_000L)
        val finished = sockets.listen(relays, filter, timeout) { event ->
            gate.withLock {
                if (!LibraryTransfer.addressedTo(event, pair.pubkeyHex)) return@listen false
                val plain = runCatching { LibraryTransfer.decrypt(pair.secretHex, event.pubkey, event.content) }.getOrNull()
                    ?: return@listen false
                val chunk = runCatching { LibraryTransfer.parseChunk(plain) }.getOrNull() ?: return@listen false
                if (!LibraryTransfer.secretMatches(once, chunk.secret)) return@listen false
                if (total < 0) total = chunk.n
                if (chunk.n != total) return@listen false
                chunks[chunk.i] = LibraryTransfer.chunkBytes(chunk)
                phonePubkey = event.pubkey
                chunks.size == total
            }
        }
        if (!finished || total < 1 || chunks.size != total) {
            throw TransferException(if (expired()) "Der Code ist abgelaufen." else "Keine vollständige Sendung vom Telefon.")
        }
        val ordered = (0 until total).map { index ->
            chunks[index] ?: throw TransferException("Ein Teil der Sendung fehlt.")
        }
        val payload = LibraryTransfer.unpack(LibraryTransfer.join(ordered))
        if (!LibraryTransfer.secretMatches(once, payload.secret)) {
            throw TransferException("Das Einmal-Geheimnis stimmt nicht.")
        }
        val result = importer.import(payload)
        val sender = phonePubkey ?: throw TransferException("Absender fehlt.")
        val receipt = TransferReceipt(
            secret = once,
            ok = true,
            subscriptions = result.subscriptions,
            playlist = result.playlist,
        )
        val event = LibraryTransfer.signChunk(
            senderSecret = pair.secretHex,
            recipientPubkey = sender,
            plaintext = LibraryTransfer.receiptJson(receipt),
            createdAtSec = System.currentTimeMillis() / 1000L,
        )
        sockets.publish(relays, event, 12_000)
        AppLog.record("Übertrag", "Quittung gesendet: ${result.subscriptions} Abos, ${result.playlist} Folgen.")
        wipe()
        return result
    }

    fun wipe() {
        keys = null
        secret = null
        createdAtMs = 0L
    }
}

@Singleton
class PhoneLibraryTransfer @Inject constructor(
    http: OkHttpClient,
    private val db: NahtlosDatabase,
    private val playlists: PlaylistRepository,
) {
    private val sockets = NostrSockets(http)

    suspend fun snapshot(): TransferPayload {
        val subscriptions = db.podcasts().all().map { podcast ->
            TransferSubscription(
                feedUrl = podcast.feedUrl,
                title = podcast.title,
                feedGuid = podcast.podcastGuid,
                artworkUrl = podcast.imageUrl,
            )
        }
        val playlist = playlists.current().items.map { entry ->
            val episode = db.episodes().get(entry.episodeKey)
            TransferPlaylistItem(
                episodeKey = entry.episodeKey,
                episodeGuid = episode?.guid,
                feedUrl = entry.feedUrl.ifBlank { episode?.let { db.podcasts().get(it.podcastId)?.feedUrl }.orEmpty() },
                enclosureUrl = entry.enclosureUrl.ifBlank { episode?.enclosureUrl.orEmpty() },
                title = entry.title.ifBlank { episode?.title.orEmpty() },
                podcastTitle = entry.podcastTitle,
                publishedAt = entry.publishedAt,
            )
        }
        return TransferPayload(secret = "", subscriptions = subscriptions, playlist = playlist)
    }

    suspend fun send(
        offer: TransferOffer,
        onProgress: (PhoneSendProgress) -> Unit,
    ): TransferReceipt {
        val phone = LibraryTransfer.newKeyPair()
        try {
            onProgress(PhoneSendProgress.Encrypting)
            val payload = snapshot().copy(secret = offer.secret)
            val packed = LibraryTransfer.pack(payload)
            val slices = LibraryTransfer.split(packed)
            val events = slices.mapIndexed { index, slice ->
                val envelope = LibraryTransfer.chunkEnvelope(offer.secret, index, slices.size, slice)
                LibraryTransfer.signChunk(
                    senderSecret = phone.secretHex,
                    recipientPubkey = offer.pubkey,
                    plaintext = envelope,
                    createdAtSec = System.currentTimeMillis() / 1000L,
                )
            }
            return coroutineScope {
                val receiptWait = async { awaitReceipt(phone, offer) }
                kotlinx.coroutines.delay(400)
                var accepted = 0
                events.forEachIndexed { index, event ->
                    val count = sockets.publish(offer.relays, event, 12_000)
                    if (count > 0) accepted++
                    onProgress(
                        PhoneSendProgress.Published(
                            sent = index + 1,
                            total = events.size,
                            acceptedRelays = count,
                            relayCount = offer.relays.size,
                        ),
                    )
                }
                if (accepted == 0) throw TransferException("Kein Relay hat die Sendung angenommen.")
                onProgress(PhoneSendProgress.WaitingReceipt)
                val receipt = receiptWait.await()
                if (!LibraryTransfer.secretMatches(offer.secret, receipt.secret)) {
                    throw TransferException("Die Quittung gehört nicht zu diesem Code.")
                }
                if (!receipt.ok) throw TransferException(receipt.error ?: "Das Auto hat die Sendung abgelehnt.")
                receipt
            }
        } finally {
            // Wegwerf-Schlüssel fällt mit dem Scope. Kein Log, keine Ablage.
        }
    }

    private suspend fun awaitReceipt(phone: TransferKeyPair, offer: TransferOffer): TransferReceipt {
        var found: TransferReceipt? = null
        val filter = """{"kinds":[${LibraryTransfer.KIND}],"#p":["${phone.pubkeyHex}"]}"""
        sockets.listen(offer.relays, filter, LibraryTransfer.RECEIPT_TIMEOUT_MS) { event ->
            if (!LibraryTransfer.addressedTo(event, phone.pubkeyHex)) return@listen false
            if (!event.pubkey.equals(offer.pubkey, ignoreCase = true)) return@listen false
            val plain = runCatching { LibraryTransfer.decrypt(phone.secretHex, event.pubkey, event.content) }.getOrNull()
                ?: return@listen false
            val receipt = runCatching { LibraryTransfer.parseReceipt(plain) }.getOrNull() ?: return@listen false
            found = receipt
            true
        }
        return found ?: throw TransferException("Das Auto hat nicht bestätigt. Nochmal versuchen.")
    }
}

sealed interface PhoneSendProgress {
    data object Encrypting : PhoneSendProgress
    data class Published(val sent: Int, val total: Int, val acceptedRelays: Int, val relayCount: Int) : PhoneSendProgress
    data object WaitingReceipt : PhoneSendProgress
}
