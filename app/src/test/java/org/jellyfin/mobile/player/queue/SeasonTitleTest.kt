package org.jellyfin.mobile.player.queue

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SeasonTitleTest {
    @Test
    fun `les flèches suivent les saisons qu'il reste de chaque côté`() {
        seasonTitle("Saison 1", 0, 3) shouldBe "Saison 1  ›"
        seasonTitle("Saison 2", 1, 3) shouldBe "‹  Saison 2  ›"
        seasonTitle("Saison 3", 2, 3) shouldBe "‹  Saison 3"
    }

    @Test
    fun `une seule saison, ou saison inconnue, pas de flèche`() {
        seasonTitle("Saison 1", 0, 1) shouldBe "Saison 1"
        seasonTitle("Épisodes", -1, 3) shouldBe "Épisodes"
    }
}
