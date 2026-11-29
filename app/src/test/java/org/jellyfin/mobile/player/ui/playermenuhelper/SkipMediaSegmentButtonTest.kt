package org.jellyfin.mobile.player.ui.playermenuhelper

import android.view.View
import android.widget.Button
import androidx.media3.ui.PlayerView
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
    fun `le bouton dit ce qu'il passe`() {
        SkipMediaSegmentButton(button, playerView) {}.showSkipSegmentButton(segment)

        verify { button.setText(R.string.skip_media_segment_intro) }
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
