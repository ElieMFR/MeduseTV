package org.jellyfin.mobile.player.source

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** D25 : le titre d'un épisode tient sur une ligne, sans répéter la série. */
class EpisodeHeadingTest {
    @Test
    fun `le nom de la serie n'est pas repete`() {
        episodeHeading("1923", "Saison 1, épisode 1", "1923") shouldBe "1923  ·  Saison 1, épisode 1"
    }

    @Test
    fun `le titre de l'episode est ajoute quand il existe`() {
        episodeHeading("Severance", "Saison 1, épisode 2", "Demi-boucle") shouldBe
            "Severance  ·  Saison 1, épisode 2  ·  Demi-boucle"
    }

    @Test
    fun `un nom par defaut n'est pas un titre`() {
        episodeHeading("Dark", "Saison 1, épisode 3", "Épisode 3") shouldBe "Dark  ·  Saison 1, épisode 3"
        episodeHeading("Dark", "Saison 1, épisode 3", "Episode 03") shouldBe "Dark  ·  Saison 1, épisode 3"
        episodeHeading("Dark", null, "") shouldBe "Dark"
    }
}
