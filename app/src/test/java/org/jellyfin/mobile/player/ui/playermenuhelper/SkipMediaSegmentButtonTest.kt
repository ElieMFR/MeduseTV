package org.jellyfin.mobile.player.ui.playermenuhelper

import android.view.View
import android.widget.Button
import androidx.media3.ui.PlayerView
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jellyfin.mobile.R
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.junit.jupiter.api.Test

class SkipMediaSegmentButtonTest {
    private var visibility = View.GONE
    private val button = mockk<Button>(relaxed = true).also { button ->
        every { button.visibility } answers { visibility }
        every { button.visibility = any() } answers { visibility = firstArg() }
    }
    private val playerView = mockk<PlayerView>(relaxed = true)
    private val segment = mockk<MediaSegmentDto> {
        every { type } returns MediaSegmentType.INTRO
    }

    @Test
    fun `le bouton prend la sélection à son apparition seulement`() {
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        skipButton.showSkipSegmentButton(segment)
        skipButton.showSkipSegmentButton(segment)

        verify(exactly = 1) { button.requestFocus() }
    }

    @Test
    fun `apparu pendant qu'on avance sur la barre, il n'y prend pas la sélection`() {
        val seekBar = mockk<View> { every { isFocused } returns true }
        every { playerView.findViewById<View>(R.id.exo_progress) } returns seekBar
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        skipButton.showSkipSegmentButton(segment)

        verify(exactly = 0) { button.requestFocus() }
    }

    @Test
    fun `le bouton dit ce qu'il passe`() {
        SkipMediaSegmentButton(button, playerView) {}.showSkipSegmentButton(segment)

        verify { button.setText(R.string.skip_media_segment_intro) }
    }

    // Comme Media3 : afficher des commandes masquées donne la sélection à Pause
    private fun showControlsOnce(): () -> String {
        var selected = ""
        var controlsShown = false
        every { button.requestFocus() } answers { true.also { selected = "Passer" } }
        every { playerView.isControllerFullyVisible } answers { controlsShown }
        every { playerView.showController() } answers {
            if (!controlsShown) selected = "Pause"
            controlsShown = true
        }
        return { selected }
    }

    @Test
    fun `arrivé dans l'intro par Avance, commandes masquées, la sélection reste sur Passer`() {
        val selected = showControlsOnce()
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        // Le saut affiche le bouton avant que la touche n'affiche les commandes
        skipButton.showSkipSegmentButton(segment)
        skipButton.showControls()

        selected() shouldBe "Passer"
    }

    @Test
    fun `commandes déjà affichées, Avance ne déplace pas la sélection`() {
        every { playerView.isControllerFullyVisible } returns true
        visibility = View.VISIBLE
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        skipButton.showControls()

        verify(exactly = 1) { playerView.showController() }
        verify(exactly = 0) { button.requestFocus() }
    }

    @Test
    fun `sans bouton Passer, la sélection va sur Pause`() {
        val selected = showControlsOnce()
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        skipButton.showControls()

        selected() shouldBe "Pause"
        verify(exactly = 0) { button.requestFocus() }
    }

    @Test
    fun `masqué avec la sélection, il la rend au lecteur`() {
        every { button.isFocused } returns true
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        skipButton.hideSkipSegmentButton()

        verify(exactly = 1) { playerView.requestFocus() }
    }

    @Test
    fun `commandes affichées, la sélection va sur Pause et non sur le retour`() {
        val playPause = mockk<View>()
        every { playPause.requestFocus() } returns true
        every { playerView.findViewById<View>(R.id.exo_play_pause) } returns playPause
        every { playerView.isControllerFullyVisible } returns true
        every { button.isFocused } returns true
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        skipButton.hideSkipSegmentButton()

        verify(exactly = 1) { playPause.requestFocus() }
        verify(exactly = 0) { playerView.requestFocus() }
    }

    @Test
    fun `masqué sans la sélection, elle ne bouge pas`() {
        every { playerView.isControllerFullyVisible } returns true
        every { button.isFocused } returns false
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        skipButton.hideSkipSegmentButton()

        verify(exactly = 0) { playerView.findViewById<View>(R.id.exo_play_pause) }
        verify(exactly = 0) { playerView.requestFocus() }
    }
}
