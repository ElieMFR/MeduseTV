package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class PlayerInfoTextTest {
    @Test
    fun `l'heure de fin ajoute le temps restant, divise par la vitesse`() {
        playbackEndTime(now = 1_000, position = 20_000, duration = 80_000, speed = 1f) shouldBe 61_000L
        playbackEndTime(now = 1_000, position = 20_000, duration = 80_000, speed = 2f) shouldBe 31_000L
    }

    @Test
    fun `pas d'heure de fin sans duree connue`() {
        playbackEndTime(now = 1_000, position = 0, duration = Long.MIN_VALUE + 1, speed = 1f) shouldBe null
        playbackEndTime(now = 1_000, position = 0, duration = 0, speed = 1f) shouldBe null
    }

    @Test
    fun `la ligne d'informations omet ce qui manque`() {
        mediaInfoLine(2024, 23.minutes, "Tout public") shouldBe "2024     23 min     Tout public"
        mediaInfoLine(null, Duration.ZERO, "") shouldBe ""
    }
}
