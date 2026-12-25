package de.jenz.nahtlos.artwork

/**
 * Cover-Wahl für AAOS: zuerst ein lokal gecachtes Bild, sonst das Podcast-Cover
 * vor einer noch nicht geladenen Folgen-URL.
 */
object ArtworkPick {
    fun browserUrl(
        episodeUrl: String?,
        podcastUrl: String?,
        cached: (String) -> Boolean,
    ): String? {
        val episode = episodeUrl?.trim()?.takeIf { it.isNotEmpty() }
        val podcast = podcastUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (episode != null && cached(episode)) return episode
        if (podcast != null && cached(podcast)) return podcast
        return podcast ?: episode
    }
}
