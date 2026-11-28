package org.jellyfin.mobile.player

import androidx.lifecycle.Lifecycle
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jellyfin.mobile.player.interaction.PlayerLifecycleObserver
import org.junit.jupiter.api.Test

class PlayerBackgroundTest {
    @Test
    fun `quitter l'appli met la lecture en pause sans consulter de réglage`() {
        // Strict mock: reading anything else than pause() (such as an old preference) fails the test
        val viewModel = mockk<PlayerViewModel>()
        every { viewModel.pause() } returns Unit

        PlayerLifecycleObserver(viewModel).onStop(mockk())

        verify(exactly = 1) { viewModel.pause() }
    }

    @Test
    fun `une vidéo chargée après le départ de l'appli ne démarre pas`() {
        shouldPlayAfterLoad(true, Lifecycle.State.CREATED) shouldBe false
        shouldPlayAfterLoad(true, Lifecycle.State.STARTED) shouldBe true
        shouldPlayAfterLoad(true, Lifecycle.State.RESUMED) shouldBe true
        shouldPlayAfterLoad(false, Lifecycle.State.RESUMED) shouldBe false
    }
}
