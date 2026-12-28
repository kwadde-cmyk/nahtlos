package de.jenz.nahtlos.feed

import de.jenz.nahtlos.model.RemoteItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class PodrollNamesTest {
    private val parser = RssFeedParser()

    @Test
    fun matchesLocalPodcastByGuidIgnoringCase() {
        val item = RemoteItem(feedGuid = "GUID-1", feedUrl = "https://other.example/feed.xml")
        val local = PodrollLocal("Kabine", "https://example.com/feed.xml", "guid-1")
        assertEquals(local, PodrollNames.match(item, listOf(local)))
    }

    @Test
    fun matchesLocalPodcastByNormalizedFeedUrl() {
        val item = RemoteItem(feedUrl = "https://example.com/feed.xml/")
        val local = PodrollLocal("Kabine", "https://example.com/feed.xml", null)
        assertEquals(local, PodrollNames.match(item, listOf(local)))
    }

    @Test
    fun displayTitleNeverUsesTheRawFeedGuid() {
        val guid = "e7b3c1d0-1111-2222-3333-444455556666"
        assertEquals(
            "Kabine",
            PodrollNames.displayTitle(null, "Kabine", "Andere", "https://feeds.example/rss", loading = false),
        )
        assertEquals(
            "Aus dem Feed",
            PodrollNames.displayTitle("Aus dem Feed", null, "Andere", "https://feeds.example/rss", loading = false),
        )
        assertEquals(
            "Andere Show",
            PodrollNames.displayTitle(null, null, "Andere Show", "https://feeds.example/rss", loading = false),
        )
        assertEquals(
            "feeds.example",
            PodrollNames.displayTitle(null, null, null, "https://feeds.example/rss.xml", loading = true),
        )
        assertEquals("…", PodrollNames.displayTitle(null, null, null, null, loading = true))
        assertEquals("Podcast", PodrollNames.displayTitle(null, null, null, null, loading = false))
        val shown = PodrollNames.displayTitle(null, null, null, null, loading = false)
        assertFalse(shown.contains(guid))
    }

    @Test
    fun channelTitleReadsTheShowNameAndStopsBeforeItems() {
        val xml = """
            <rss><channel>
              <title>Echter Name</title>
              <item><title>Folge 1</title></item>
            </channel></rss>
        """.trimIndent()
        assertEquals("Echter Name", parser.channelTitle(xml))
        assertNull(parser.channelTitle("<rss><channel></channel></rss>"))
    }
}
