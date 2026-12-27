package org.jellyfin.mobile.player.ui.playermenuhelper

import android.view.View
import android.widget.Button
import androidx.media3.ui.PlayerView
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jellyfin.mobile.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.junit.jupiter.api.Test

/** La carte « Épisode suivant » et la sélection de la télécommande. */
class NextUpCardTest {
    private var visibility = View.GONE
    private val card = mockk<View>(relaxed = true).also { card ->
        every { card.visibility } answers { visibility }
        every { card.visibility = any() } answers { visibility = firstArg() }
    }
    private val playButton = mockk<Button>(relaxed = true)
    private val playerView = mockk<PlayerView>(relaxed = true)
    private val views = NextUpViews(
        card = card,
        countdown = mockk(relaxed = true),
        title = mockk(relaxed = true),
        details = mockk(relaxed = true),
        playButton = playButton,
        hideButton = mockk(relaxed = true),
    )

    private fun showCard(onTimeBar: Boolean) {
        val timeBar = mockk<View> { every { isFocused } returns onTimeBar }
        every { playerView.findViewById<View>(R.id.exo_progress) } returns timeBar
        val episode = mockk<BaseItemDto>(relaxed = true)
        NextUpCard(views, playerView, {}, {}).update(episode, 1_175_000, 1_200_000, 1f)
    }

    @Test
    fun `la carte prend la sélection à son apparition`() {
        showCard(onTimeBar = false)

        verify(exactly = 1) { playButton.requestFocus() }
    }

    @Test
    fun `apparue pendant qu'on avance sur la barre, elle n'y prend pas la sélection`() {
        showCard(onTimeBar = true)

        verify(exactly = 0) { playButton.requestFocus() }
    }
}
