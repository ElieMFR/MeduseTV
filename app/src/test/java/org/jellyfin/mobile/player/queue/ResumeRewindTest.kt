package org.jellyfin.mobile.player.queue

import io.kotest.matchers.shouldBe
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// Demandé le 2026-12-14 : reculer de quelques secondes à la reprise
class ResumeRewindTest {
    @Test
    fun `une reprise repart 5 secondes plus tôt, jamais avant le début`() {
        resumePosition(10.minutes) shouldBe 10.minutes - 5.seconds
        resumePosition(3.seconds) shouldBe Duration.ZERO
        resumePosition(null) shouldBe null
    }

    // Revue du 2026-12-28 : un chapitre choisi démarrait 5 secondes trop tôt
    @Test
    fun `un chapitre choisi démarre à sa place, une reprise recule`() {
        val json = { plus: String -> PlayOptions.fromJson("""{"ids":[],"startPositionTicks":6000000000$plus}""")!! }
        initialPosition(json("")) shouldBe 10.minutes - 5.seconds
        initialPosition(json(""","exactStart":true""")) shouldBe 10.minutes
    }
}
