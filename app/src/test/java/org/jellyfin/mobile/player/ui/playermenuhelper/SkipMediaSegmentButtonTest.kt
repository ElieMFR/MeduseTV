package org.jellyfin.mobile.player.ui.playermenuhelper

import android.view.View
import android.widget.Button
import androidx.media3.ui.PlayerView
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.junit.jupiter.api.Test

class SkipMediaSegmentButtonTest {
    private var visibility = View.GONE
    private val button = mockk<Button>(relaxed = true).also { button ->
        every { button.visibility } answers { visibility }
        every { button.visibility = any() } answers { visibility = firstArg() }
    }
    private val playerView = mockk<PlayerView>(relaxed = true)
    private val segment = mockk<MediaSegmentDto>()

    @Test
    fun `le bouton prend la sélection à son apparition seulement`() {
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        skipButton.showSkipSegmentButton(segment)
        skipButton.showSkipSegmentButton(segment)

        verify(exactly = 1) { button.requestFocus() }
    }

    @Test
    fun `masqué avec la sélection, il la rend au lecteur`() {
        every { button.isFocused } returns true
        val skipButton = SkipMediaSegmentButton(button, playerView) {}

        skipButton.hideSkipSegmentButton()

        verify(exactly = 1) { playerView.requestFocus() }
    }
}
