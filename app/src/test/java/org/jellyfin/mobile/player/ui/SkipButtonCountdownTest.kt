package org.jellyfin.mobile.player.ui

import android.widget.Button
import androidx.media3.ui.PlayerView
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.jellyfin.mobile.player.ui.playermenuhelper.SKIP_BUTTON_SHOWN_MS
import org.jellyfin.mobile.player.ui.playermenuhelper.SkipMediaSegmentButton
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.junit.jupiter.api.Test

// Demandé le 2026-12-14 : « Passer l'intro » reste 8 secondes puis s'efface, comme dans le lecteur web
class SkipButtonCountdownTest {
    private var visibility = android.view.View.GONE
    private var controlsShown = false
    private var fills = 0
    private val timeOut = slot<Runnable>()

    private val button = mockk<Button>(relaxed = true) {
        every { visibility = any() } answers { this@SkipButtonCountdownTest.visibility = firstArg() }
        every { visibility } answers { this@SkipButtonCountdownTest.visibility }
        every { postDelayed(capture(timeOut), SKIP_BUTTON_SHOWN_MS) } returns true
    }
    private val playerView = mockk<PlayerView>(relaxed = true) {
        every { isControllerFullyVisible } answers { controlsShown }
    }
    private val skip = SkipMediaSegmentButton(button, playerView, callback = {}, startFill = { fills++ })
    private val intro = mockk<MediaSegmentDto> { every { type } returns MediaSegmentType.INTRO }
    private val shown get() = visibility == android.view.View.VISIBLE

    @Test
    fun `le bouton s'efface après le délai et ne revient pas tout seul`() {
        skip.showSkipSegmentButton(intro)
        skip.showSkipSegmentButton(intro)
        shown shouldBe true

        timeOut.captured.run()
        shown shouldBe false
        skip.showSkipSegmentButton(intro)

        shown shouldBe false
        fills shouldBe 1
    }

    @Test
    fun `passé le délai, il suit les commandes`() {
        skip.showSkipSegmentButton(intro)
        timeOut.captured.run()

        skip.onControlsVisibilityChanged(true)
        shown shouldBe true
        skip.onControlsVisibilityChanged(false)
        shown shouldBe false
    }

    @Test
    fun `commandes affichées, il reste, et il repart pour un passage suivant`() {
        skip.showSkipSegmentButton(intro)
        controlsShown = true
        timeOut.captured.run()
        shown shouldBe true

        skip.hideSkipSegmentButton()
        skip.showSkipSegmentButton(intro)

        shown shouldBe true
        fills shouldBe 2
    }
}
