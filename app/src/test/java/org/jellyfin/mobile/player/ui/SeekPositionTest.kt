package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SeekPositionTest {
    @Test
    fun `la position visée se lit en minutes, puis en heures`() {
        formatPosition(245_000) shouldBe "4:05"
        formatPosition(3_723_000) shouldBe "1:02:03"
        formatPosition(-5) shouldBe "0:00"
    }
}
