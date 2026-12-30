package de.jenz.nahtlos.transfer

import de.jenz.nahtlos.feed.EpisodeKeys
import de.jenz.nahtlos.model.NahtlosJson
import de.jenz.nahtlos.nostr.NostrKeys
import de.jenz.nahtlos.wallet.Bytes
import de.jenz.nahtlos.wallet.Nip44
import de.jenz.nahtlos.wallet.NostrEvent
import de.jenz.nahtlos.wallet.SignedEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Einmaliger Übertrag Telefon → Auto über Nostr, ohne Sync-Server.
 *
 * Getrennt von Konto, Amber und Kommentaren. Event-Kind [KIND] (24701) liegt im
 * ephemeren Bereich 20000–29999. Relays speichern solche Events nicht dauerhaft.
 *
 * QR enthält nur Prefix, Version, öffentlichen Wegwerf-Schlüssel, 2–3 Relays und
 * ein Einmal-Geheimnis. Niemals einen privaten Schlüssel.
 */
object LibraryTransfer {
    const val KIND = 24701
    const val VERSION = 1
    const val PREFIX = "nahtlos-xfer"
    const val SESSION_TTL_MS = 5L * 60L * 1000L
    const val EVENT_TTL_SEC = 10L * 60L
    const val RECEIPT_TIMEOUT_MS = 90_000L
    const val NIP44_PLAINTEXT_MAX = 65_535
    /** Gzip-Stück vor Base64. Hält JSON plus NIP-44 unter üblichen Relay-Limits (~64–128 KiB). */
    const val CHUNK_GZIP_BYTES = 24_000
    const val SECRET_BYTES = 32

    val RELAYS = listOf(
        "wss://relay.damus.io",
        "wss://nos.lol",
        "wss://relay.primal.net",
    )

    fun newSecretHex(): String = Bytes.hex(Bytes.random(SECRET_BYTES))

    fun newKeyPair(): TransferKeyPair {
        val secret = NostrKeys.generateSecret()
        return TransferKeyPair(secretHex = secret, pubkeyHex = NostrKeys.pubkey(secret))
    }

    fun encodeQr(offer: TransferOffer): String {
        require(offer.pubkey.matches(HEX_64)) { "Öffentlicher Schlüssel ungültig" }
        require(offer.secret.matches(HEX_64)) { "Einmal-Geheimnis ungültig" }
        val relays = offer.relays.map { it.trim().trimEnd('/') }.filter { it.startsWith("wss://") || it.startsWith("ws://") }
        require(relays.size in 2..3) { "QR braucht 2 oder 3 Relays" }
        return "$PREFIX:$VERSION:${offer.pubkey.lowercase()}:${offer.secret.lowercase()}:${relays.joinToString(",")}"
    }

    fun decodeQr(raw: String): TransferOffer {
        val text = raw.trim()
        val parts = text.split(':')
        if (parts.size < 5 || parts[0] != PREFIX) {
            throw TransferException("Das ist kein Übertragungs-Code vom Auto.")
        }
        val version = parts[1].toIntOrNull() ?: throw TransferException("Unbekannte Version im Code.")
        if (version != VERSION) throw TransferException("Diese App-Fassung versteht den Code nicht.")
        val pubkey = parts[2].lowercase()
        val secret = parts[3].lowercase()
        if (!pubkey.matches(HEX_64) || !secret.matches(HEX_64)) {
            throw TransferException("Der Code ist unvollständig.")
        }
        val relays = parts.drop(4).joinToString(":").split(',')
            .map { it.trim().trimEnd('/') }
            .filter { it.startsWith("wss://") || it.startsWith("ws://") }
            .distinct()
        if (relays.size < 2) throw TransferException("Im Code fehlen Relays.")
        return TransferOffer(pubkey = pubkey, secret = secret, relays = relays.take(3), version = version)
    }

    fun payloadJson(payload: TransferPayload): String = NahtlosJson.json.encodeToString(payload)

    fun parsePayload(json: String): TransferPayload {
        val payload = NahtlosJson.json.decodeFromString<TransferPayload>(json)
        if (payload.v != VERSION) throw TransferException("Unbekannte Übertragungs-Version.")
        return payload
    }

    fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    fun gunzip(bytes: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }

    fun pack(payload: TransferPayload): ByteArray = gzip(payloadJson(payload).toByteArray(Charsets.UTF_8))

    fun unpack(gzipped: ByteArray): TransferPayload =
        parsePayload(String(gunzip(gzipped), Charsets.UTF_8))

    fun split(gzipped: ByteArray, chunkSize: Int = CHUNK_GZIP_BYTES): List<ByteArray> {
        require(chunkSize in 1..NIP44_PLAINTEXT_MAX)
        if (gzipped.isEmpty()) return listOf(ByteArray(0))
        val parts = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < gzipped.size) {
            val end = minOf(gzipped.size, offset + chunkSize)
            parts += gzipped.copyOfRange(offset, end)
            offset = end
        }
        return parts
    }

    fun join(chunks: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream(chunks.sumOf { it.size })
        chunks.forEach { out.write(it) }
        return out.toByteArray()
    }

    fun chunkEnvelope(secret: String, index: Int, total: Int, slice: ByteArray): String {
        val envelope = TransferChunk(
            v = VERSION,
            secret = secret,
            i = index,
            n = total,
            data = Base64.getEncoder().encodeToString(slice),
        )
        val json = NahtlosJson.json.encodeToString(envelope)
        if (json.toByteArray(Charsets.UTF_8).size > NIP44_PLAINTEXT_MAX) {
            throw TransferException("Ein Teil ist zu groß für NIP-44.")
        }
        return json
    }

    fun parseChunk(json: String): TransferChunk {
        val chunk = NahtlosJson.json.decodeFromString<TransferChunk>(json)
        if (chunk.v != VERSION) throw TransferException("Unbekannte Übertragungs-Version.")
        if (chunk.n < 1 || chunk.i < 0 || chunk.i >= chunk.n) throw TransferException("Teilnummer ungültig.")
        return chunk
    }

    fun chunkBytes(chunk: TransferChunk): ByteArray = Base64.getDecoder().decode(chunk.data)

    fun receiptJson(receipt: TransferReceipt): String = NahtlosJson.json.encodeToString(receipt)

    fun parseReceipt(json: String): TransferReceipt {
        val receipt = NahtlosJson.json.decodeFromString<TransferReceipt>(json)
        if (receipt.v != VERSION) throw TransferException("Unbekannte Übertragungs-Version.")
        return receipt
    }

    fun secretMatches(expected: String, actual: String): Boolean {
        val left = expected.lowercase().toByteArray(Charsets.UTF_8)
        val right = actual.lowercase().toByteArray(Charsets.UTF_8)
        if (left.size != right.size) return false
        return MessageDigest.isEqual(left, right)
    }

    fun expired(createdAtMs: Long, nowMs: Long, ttlMs: Long = SESSION_TTL_MS): Boolean =
        nowMs - createdAtMs >= ttlMs

    fun remainingMs(createdAtMs: Long, nowMs: Long, ttlMs: Long = SESSION_TTL_MS): Long =
        (ttlMs - (nowMs - createdAtMs)).coerceAtLeast(0L)

    fun encrypt(senderSecret: String, recipientPubkey: String, plaintext: String): String =
        Nip44.encryptTo(senderSecret, recipientPubkey, plaintext)

    fun decrypt(recipientSecret: String, senderPubkey: String, payload: String): String =
        Nip44.decryptFrom(recipientSecret, senderPubkey, payload)

    fun signChunk(
        senderSecret: String,
        recipientPubkey: String,
        plaintext: String,
        createdAtSec: Long,
        expirationSec: Long = createdAtSec + EVENT_TTL_SEC,
    ): SignedEvent {
        val content = encrypt(senderSecret, recipientPubkey, plaintext)
        return NostrEvent.signed(
            secretHex = senderSecret,
            kind = KIND,
            tags = listOf(
                listOf("p", recipientPubkey.lowercase()),
                listOf("expiration", expirationSec.toString()),
            ),
            content = content,
            createdAt = createdAtSec,
        )
    }

    fun addressedTo(event: SignedEvent, pubkey: String): Boolean =
        event.kind == KIND && event.tags.any { it.size >= 2 && it[0] == "p" && it[1].equals(pubkey, ignoreCase = true) }

    fun episodeKey(item: TransferPlaylistItem): String {
        if (item.episodeKey.isNotBlank()) return item.episodeKey
        return EpisodeKeys.episodeKey(null, item.feedUrl, item.episodeGuid, item.enclosureUrl)
    }

    private val HEX_64 = Regex("[0-9a-f]{64}")
}

class TransferException(message: String) : Exception(message)

data class TransferKeyPair(
    val secretHex: String,
    val pubkeyHex: String,
) {
    override fun toString(): String = "TransferKeyPair(pubkey=${pubkeyHex.take(8)}…)"
}

data class TransferOffer(
    val pubkey: String,
    val secret: String,
    val relays: List<String>,
    val version: Int = LibraryTransfer.VERSION,
) {
    override fun toString(): String = "TransferOffer(pubkey=${pubkey.take(8)}…, relays=${relays.size})"
}

@Serializable
data class TransferSubscription(
    val feedUrl: String,
    val title: String = "",
    val feedGuid: String? = null,
    val artworkUrl: String? = null,
)

@Serializable
data class TransferPlaylistItem(
    val episodeKey: String = "",
    val episodeGuid: String? = null,
    val feedUrl: String,
    val enclosureUrl: String,
    val title: String = "",
    val podcastTitle: String = "",
    val publishedAt: Long = 0,
)

@Serializable
data class TransferPayload(
    val v: Int = LibraryTransfer.VERSION,
    val secret: String,
    val subscriptions: List<TransferSubscription> = emptyList(),
    val playlist: List<TransferPlaylistItem> = emptyList(),
) {
    override fun toString(): String =
        "TransferPayload(v=$v, subscriptions=${subscriptions.size}, playlist=${playlist.size})"
}

@Serializable
data class TransferChunk(
    val v: Int = LibraryTransfer.VERSION,
    val secret: String,
    val i: Int,
    val n: Int,
    val data: String,
) {
    override fun toString(): String = "TransferChunk(i=$i, n=$n)"
}

@Serializable
data class TransferReceipt(
    val v: Int = LibraryTransfer.VERSION,
    val secret: String,
    val ok: Boolean,
    val subscriptions: Int = 0,
    val playlist: Int = 0,
    val error: String? = null,
) {
    override fun toString(): String = "TransferReceipt(ok=$ok, subscriptions=$subscriptions, playlist=$playlist)"
}

/**
 * Ergänzt Abos und Playlist. Vorhandenes bleibt. Nichts wird gelöscht.
 */
object LibraryTransferMerge {
    fun newSubscriptions(
        incoming: List<TransferSubscription>,
        existingFeedUrls: Set<String>,
    ): List<TransferSubscription> {
        val known = existingFeedUrls.map { EpisodeKeys.normalizeFeedUrl(it) }.toSet()
        val seen = mutableSetOf<String>()
        return incoming.mapNotNull { sub ->
            val url = EpisodeKeys.normalizeFeedUrl(sub.feedUrl)
            if (url.isBlank() || url in known || url in seen) null
            else {
                seen += url
                sub.copy(feedUrl = url)
            }
        }
    }

    fun playlistToAppend(
        incoming: List<TransferPlaylistItem>,
        existingEpisodeKeys: Set<String>,
    ): List<TransferPlaylistItem> {
        val known = existingEpisodeKeys.toMutableSet()
        val appended = mutableListOf<TransferPlaylistItem>()
        for (item in incoming) {
            val key = LibraryTransfer.episodeKey(item)
            if (key.isBlank() || key in known) continue
            known += key
            appended += item.copy(episodeKey = key)
        }
        return appended
    }
}
