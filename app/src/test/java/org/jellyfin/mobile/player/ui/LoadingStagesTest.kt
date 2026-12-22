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
    fun `la phrase ne sert qu'au lancement, pas apres une coupure en cours de film`() {
        val film = Any()
        LoadingStages.isLaunching(film, null) shouldBe true
        LoadingStages.isLaunching(film, film) shouldBe false
        LoadingStages.isLaunching(Any(), film) shouldBe true
    }
}
