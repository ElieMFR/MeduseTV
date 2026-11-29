package org.jellyfin.mobile.player.ui.playermenuhelper

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class NextUpTimingTest {
    private val episode = 23.minutes.inWholeMilliseconds

    private fun timing() = NextUpTiming().apply { onItemChanged(UUID.randomUUID()) }

    private fun NextUpTiming.showsWithLeft(secondsLeft: Int, duration: Long = episode) =
        shouldShow(duration - secondsLeft.seconds.inWholeMilliseconds, duration)

    @Test
    fun `memes seuils que le lecteur web`() {
        timing().showsWithLeft(31) shouldBe false
        timing().showsWithLeft(30) shouldBe true
        timing().showsWithLeft(35, 45.minutes.inWholeMilliseconds) shouldBe true
        timing().showsWithLeft(40, 55.minutes.inWholeMilliseconds) shouldBe true
        timing().showsWithLeft(25, 9.minutes.inWholeMilliseconds) shouldBe false
    }

    @Test
    fun `n'apparait plus dans les 20 dernieres secondes mais reste jusqu'a la fin`() {
        timing().showsWithLeft(19) shouldBe false
        val shown = timing()
        shown.showsWithLeft(30) shouldBe true
        shown.showsWithLeft(5) shouldBe true
    }

    @Test
    fun `fermee, elle ne revient pas sur le meme episode meme relance`() {
        val id = UUID.randomUUID()
        val timing = NextUpTiming().apply { onItemChanged(id) }
        timing.dismiss()
        timing.onItemChanged(id) shouldBe false
        timing.showsWithLeft(30) shouldBe false
        timing.onItemChanged(UUID.randomUUID()) shouldBe true
        timing.showsWithLeft(30) shouldBe true
    }
}
