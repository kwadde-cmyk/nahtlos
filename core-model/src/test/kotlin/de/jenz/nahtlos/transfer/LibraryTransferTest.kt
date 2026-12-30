package de.jenz.nahtlos.transfer

import de.jenz.nahtlos.nostr.NostrKeys
import de.jenz.nahtlos.wallet.Nip44
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryTransferTest {
    private val subscriptions = listOf(
        TransferSubscription("https://example.com/feed.xml", "Beispiel", "guid-1", "https://example.com/art.jpg"),
        TransferSubscription("https://other.example/rss", "Andere"),
    )
    private val playlist = listOf(
        TransferPlaylistItem(
            episodeKey = "guid-1|ep-1",
            episodeGuid = "ep-1",
            feedUrl = "https://example.com/feed.xml",
            enclosureUrl = "https://cdn.example/1.mp3",
            title = "Folge 1",
            podcastTitle = "Beispiel",
        ),
        TransferPlaylistItem(
            episodeGuid = "ep-2",
            feedUrl = "https://other.example/rss",
            enclosureUrl = "https://cdn.example/2.mp3",
            title = "Folge 2",
        ),
    )

    @Test
    fun payloadRoundtripKeepsSubscriptionsAndPlaylist() {
        val secret = LibraryTransfer.newSecretHex()
        val payload = TransferPayload(secret = secret, subscriptions = subscriptions, playlist = playlist)
        val packed = LibraryTransfer.pack(payload)
        val opened = LibraryTransfer.unpack(packed)
        assertEquals(secret, opened.secret)
        assertEquals(2, opened.subscriptions.size)
        assertEquals("guid-1", opened.subscriptions[0].feedGuid)
        assertEquals("https://example.com/art.jpg", opened.subscriptions[0].artworkUrl)
        assertEquals(2, opened.playlist.size)
        assertEquals("ep-2", opened.playlist[1].episodeGuid)
        assertTrue(opened.playlist[1].episodeKey.isBlank())
        assertFalse(LibraryTransfer.payloadJson(payload).contains("progress"))
        assertFalse(LibraryTransfer.payloadJson(payload).contains("nsec"))
    }

    @Test
    fun gzipShrinksAndSplitJoinRestores() {
        val payload = TransferPayload(
            secret = LibraryTransfer.newSecretHex(),
            subscriptions = subscriptions,
            playlist = playlist,
        )
        val json = LibraryTransfer.payloadJson(payload).toByteArray()
        val packed = LibraryTransfer.gzip(json)
        assertTrue(packed.size < json.size)
        val parts = LibraryTransfer.split(packed, chunkSize = 16)
        assertTrue(parts.size > 1)
        val restored = LibraryTransfer.unpack(LibraryTransfer.join(parts))
        assertEquals(payload.secret, restored.secret)
        assertEquals(payload.playlist.map { it.title }, restored.playlist.map { it.title })
    }

    @Test
    fun numberedChunksStayUnderNip44Limit() {
        val bigPlaylist = (1..400).map { index ->
            TransferPlaylistItem(
                episodeGuid = "ep-$index",
                feedUrl = "https://example.com/feed.xml",
                enclosureUrl = "https://cdn.example/$index.mp3",
                title = "Folge $index mit etwas längerem Titel für die Stückelung",
            )
        }
        val packed = LibraryTransfer.pack(
            TransferPayload(secret = LibraryTransfer.newSecretHex(), subscriptions = subscriptions, playlist = bigPlaylist),
        )
        val parts = LibraryTransfer.split(packed)
        parts.forEachIndexed { index, slice ->
            val json = LibraryTransfer.chunkEnvelope("ab".repeat(32), index, parts.size, slice)
            assertTrue(json.toByteArray().size <= LibraryTransfer.NIP44_PLAINTEXT_MAX)
            val parsed = LibraryTransfer.parseChunk(json)
            assertEquals(index, parsed.i)
            assertEquals(parts.size, parsed.n)
        }
        val joined = LibraryTransfer.join(parts.mapIndexed { index, slice ->
            LibraryTransfer.chunkBytes(LibraryTransfer.parseChunk(LibraryTransfer.chunkEnvelope("ab".repeat(32), index, parts.size, slice)))
        })
        assertEquals(400, LibraryTransfer.unpack(joined).playlist.size)
    }

    @Test
    fun nip44RoundtripBetweenThrowawayKeys() {
        val car = LibraryTransfer.newKeyPair()
        val phone = LibraryTransfer.newKeyPair()
        val plain = LibraryTransfer.chunkEnvelope(LibraryTransfer.newSecretHex(), 0, 1, byteArrayOf(1, 2, 3, 4))
        val cipher = LibraryTransfer.encrypt(phone.secretHex, car.pubkeyHex, plain)
        val opened = LibraryTransfer.decrypt(car.secretHex, phone.pubkeyHex, cipher)
        assertEquals(plain, opened)
        assertEquals(plain, Nip44.decryptFrom(car.secretHex, phone.pubkeyHex, cipher))
    }

    @Test
    fun oneTimeSecretMustMatch() {
        val secret = LibraryTransfer.newSecretHex()
        assertTrue(LibraryTransfer.secretMatches(secret, secret.uppercase()))
        assertFalse(LibraryTransfer.secretMatches(secret, LibraryTransfer.newSecretHex()))
        assertFalse(LibraryTransfer.secretMatches(secret, secret.dropLast(1) + "0"))
    }

    @Test
    fun qrContainsPubkeyRelaysAndSecretButNeverAPrivateKey() {
        val car = LibraryTransfer.newKeyPair()
        val secret = LibraryTransfer.newSecretHex()
        val qr = LibraryTransfer.encodeQr(TransferOffer(car.pubkeyHex, secret, LibraryTransfer.RELAYS))
        assertTrue(qr.startsWith("nahtlos-xfer:1:"))
        assertTrue(qr.contains(car.pubkeyHex))
        assertTrue(qr.contains(secret))
        LibraryTransfer.RELAYS.forEach { assertTrue(qr.contains(it)) }
        assertFalse(qr.contains(car.secretHex))
        assertFalse(qr.contains("nsec"))
        val parsed = LibraryTransfer.decodeQr(qr)
        assertEquals(car.pubkeyHex, parsed.pubkey)
        assertEquals(secret, parsed.secret)
        assertEquals(LibraryTransfer.RELAYS, parsed.relays)
    }

    @Test
    fun sessionExpiresAfterFiveMinutes() {
        val start = 1_000_000L
        assertFalse(LibraryTransfer.expired(start, start + LibraryTransfer.SESSION_TTL_MS - 1))
        assertTrue(LibraryTransfer.expired(start, start + LibraryTransfer.SESSION_TTL_MS))
        assertEquals(0L, LibraryTransfer.remainingMs(start, start + LibraryTransfer.SESSION_TTL_MS + 5))
        assertEquals(60_000L, LibraryTransfer.remainingMs(start, start + LibraryTransfer.SESSION_TTL_MS - 60_000L))
    }

    @Test
    fun signedEventUsesEphemeralKindAndExpiration() {
        val car = LibraryTransfer.newKeyPair()
        val phone = LibraryTransfer.newKeyPair()
        val event = LibraryTransfer.signChunk(
            senderSecret = phone.secretHex,
            recipientPubkey = car.pubkeyHex,
            plaintext = """{"v":1}""",
            createdAtSec = 1_700_000_000L,
        )
        assertEquals(LibraryTransfer.KIND, event.kind)
        assertTrue(event.kind in 20000..29999)
        assertTrue(LibraryTransfer.addressedTo(event, car.pubkeyHex))
        assertTrue(event.tags.any { it == listOf("expiration", (1_700_000_000L + LibraryTransfer.EVENT_TTL_SEC).toString()) })
        assertTrue(NostrKeys.valid(event))
        val opened = LibraryTransfer.decrypt(car.secretHex, phone.pubkeyHex, event.content)
        assertEquals("""{"v":1}""", opened)
    }

    @Test
    fun mergeAddsOnlyMissingAndDeletesNothing() {
        val existingUrls = setOf("https://example.com/feed.xml")
        val added = LibraryTransferMerge.newSubscriptions(subscriptions, existingUrls)
        assertEquals(listOf("https://other.example/rss"), added.map { it.feedUrl })
        val existingKeys = setOf("guid-1|ep-1")
        val appended = LibraryTransferMerge.playlistToAppend(playlist, existingKeys)
        assertEquals(1, appended.size)
        assertEquals("Folge 2", appended.single().title)
        assertTrue(appended.single().episodeKey.isNotBlank())
        val none = LibraryTransferMerge.playlistToAppend(playlist, existingKeys + appended.single().episodeKey)
        assertTrue(none.isEmpty())
    }

    @Test
    fun foreignQrIsRejected() {
        assertFailsWith<TransferException> { LibraryTransfer.decodeQr("nahtlos://pair?server=http://x&code=AB") }
        assertFailsWith<TransferException> { LibraryTransfer.decodeQr("nahtlos-xfer:9:${"ab".repeat(32)}:${"cd".repeat(32)}:wss://a,wss://b") }
    }
}
