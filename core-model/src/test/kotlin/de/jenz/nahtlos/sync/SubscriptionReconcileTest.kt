package de.jenz.nahtlos.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SubscriptionReconcileTest {
    @Test
    fun emptyServerWithLocalSubscriptionsUploadsInsteadOfDeleting() {
        assertTrue(SubscriptionReconcile.keepLocalAndUpload(remoteCount = 0, localCount = 3))
        val deleted = SubscriptionReconcile.localUrlsToDelete(
            remoteUrls = emptySet(),
            local = listOf(
                SubscriptionReconcile.LocalSubscription("https://a.example/feed", needsSync = false),
                SubscriptionReconcile.LocalSubscription("https://b.example/feed", needsSync = false),
            ),
            pendingDeletes = emptySet(),
        )
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun missingRemoteSubscriptionIsRemovedWhenServerAlreadyHadSome() {
        assertFalse(SubscriptionReconcile.keepLocalAndUpload(remoteCount = 1, localCount = 2))
        val deleted = SubscriptionReconcile.localUrlsToDelete(
            remoteUrls = setOf("https://a.example/feed"),
            local = listOf(
                SubscriptionReconcile.LocalSubscription("https://a.example/feed", needsSync = false),
                SubscriptionReconcile.LocalSubscription("https://gone.example/feed", needsSync = false),
                SubscriptionReconcile.LocalSubscription("https://fresh.example/feed", needsSync = true),
            ),
            pendingDeletes = emptySet(),
        )
        assertEquals(listOf("https://gone.example/feed"), deleted)
    }

    @Test
    fun pendingLocalDeleteIsNotRemovedByReconcile() {
        val deleted = SubscriptionReconcile.localUrlsToDelete(
            remoteUrls = setOf("https://a.example/feed"),
            local = listOf(
                SubscriptionReconcile.LocalSubscription("https://gone.example/feed", needsSync = false),
            ),
            pendingDeletes = setOf("https://gone.example/feed"),
        )
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun outboxOnlyWhenServerConfigured() {
        assertTrue(OutboxPolicy.shouldQueue(true))
        assertFalse(OutboxPolicy.shouldQueue(false))
        assertTrue(OutboxPolicy.shouldClearOnStart(false))
        assertFalse(OutboxPolicy.shouldClearOnStart(true))
    }
}
