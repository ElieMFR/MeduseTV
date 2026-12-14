package org.jellyfin.mobile.player

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// Demandé le 2026-12-14 : « Toujours en train de regarder ? » quand la série défile toute seule
class StillWatchingTest {
    @Test
    fun `la question arrive à la fin du troisième épisode sans télécommande`() {
        val watching = StillWatching()

        watching.onEpisodeEnded() shouldBe false
        watching.onEpisodeEnded() shouldBe false
        watching.onEpisodeEnded() shouldBe true
    }

    @Test
    fun `une touche de la télécommande repart de zéro`() {
        val watching = StillWatching()
        repeat(2) { watching.onEpisodeEnded() }

        watching.onRemoteKey()

        watching.onEpisodeEnded() shouldBe false
    }
}
