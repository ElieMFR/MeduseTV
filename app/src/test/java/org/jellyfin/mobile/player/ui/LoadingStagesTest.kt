package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class LoadingStagesTest {
    @Test
    fun `rien pendant la premiere seconde`() {
        LoadingStages.at(0) shouldBe LoadingStage.NOTHING
        LoadingStages.at(999) shouldBe LoadingStage.NOTHING
    }

    @Test
    fun `le rond apres une seconde`() {
        LoadingStages.at(1_000) shouldBe LoadingStage.SPINNER
        LoadingStages.at(4_999) shouldBe LoadingStage.SPINNER
    }

    @Test
    fun `la phrase apres cinq secondes`() {
        LoadingStages.at(5_000) shouldBe LoadingStage.SPINNER_AND_HINT
        LoadingStages.at(60_000) shouldBe LoadingStage.SPINNER_AND_HINT
    }

    @Test
    fun `la phrase ne sert qu'au lancement, pas quand la meme video est rechargee`() {
        val film = "3f2b1c00-0000-0000-0000-000000000001"
        LoadingStages.isLaunching(film, null) shouldBe true
        // Changement de piste, de qualité ou relance après erreur : nouvelle source, même vidéo (autre instance)
        LoadingStages.isLaunching(String(film.toCharArray()), film) shouldBe false
        LoadingStages.isLaunching("3f2b1c00-0000-0000-0000-000000000002", film) shouldBe true
    }
}
