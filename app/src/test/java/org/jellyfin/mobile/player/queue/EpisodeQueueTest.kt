package org.jellyfin.mobile.player.queue

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.UUID

class EpisodeQueueTest {
    private val season = List(4) { UUID.randomUUID() }
    private val nextSeason = UUID.randomUUID()

    @Test
    fun `un episode deja dans la file la garde telle quelle`() {
        val queue = listOf(season[1], season[2], season[3], nextSeason)

        queueForEpisode(queue, season, season[3]) shouldBe EpisodeQueue(queue, 2)
    }

    @Test
    fun `un episode anterieur reprend la saison puis la suite de la file`() {
        val queue = listOf(season[2], season[3], nextSeason)

        queueForEpisode(queue, season, season[0]) shouldBe EpisodeQueue(season + nextSeason, 0)
    }

    @Test
    fun `sans file la saison devient la file`() {
        queueForEpisode(emptyList(), season, season[2]) shouldBe EpisodeQueue(season, 2)
    }

    @Test
    fun `le libelle porte le numero, le titre et la coche`() {
        episodeLabel(3, "Titre", played = false) shouldBe "3. Titre"
        episodeLabel(3, "Titre", played = true) shouldBe "3. Titre  ✓"
        episodeLabel(null, "Spécial", played = false) shouldBe "Spécial"
    }
}
