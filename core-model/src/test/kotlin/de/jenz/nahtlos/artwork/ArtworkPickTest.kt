package de.jenz.nahtlos.artwork

import kotlin.test.Test
import kotlin.test.assertEquals

class ArtworkPickTest {
    @Test
    fun prefersCachedEpisodeThenCachedPodcastCover() {
        val cached = setOf("https://cdn.example/show.jpg")
        assertEquals(
            "https://cdn.example/ep.jpg",
            ArtworkPick.browserUrl("https://cdn.example/ep.jpg", "https://cdn.example/show.jpg") { it in cached + "https://cdn.example/ep.jpg" },
        )
        assertEquals(
            "https://cdn.example/show.jpg",
            ArtworkPick.browserUrl("https://cdn.example/ep.jpg", "https://cdn.example/show.jpg") { it in cached },
        )
        assertEquals(
            "https://cdn.example/show.jpg",
            ArtworkPick.browserUrl("https://cdn.example/ep.jpg", "https://cdn.example/show.jpg") { false },
        )
        assertEquals(
            "https://cdn.example/show.jpg",
            ArtworkPick.browserUrl(null, "https://cdn.example/show.jpg") { false },
        )
    }
}
