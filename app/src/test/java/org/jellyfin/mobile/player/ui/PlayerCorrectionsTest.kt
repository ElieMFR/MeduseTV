package org.jellyfin.mobile.player.ui

import android.view.View
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

/** Lecteur intégré à la télécommande. */
class PlayerCorrectionsTest {
    // Android ne passe au voisin suivant que si le bouton visé ne prend pas la sélection : grisé mais sélectionnable,
    // « suivant » bloquait Droite sur un film et cachait le son, les sous-titres et les réglages.
    @Test
    fun `un bouton suivant grise est saute par la selection`() {
        val button = mockk<View>(relaxed = true)

        button.showSkipAvailability(false)

        verify { button.isEnabled = false }
        verify { button.isFocusable = false }
    }

    @Test
    fun `un bouton suivant actif reprend la selection`() {
        val button = mockk<View>(relaxed = true)

        button.showSkipAvailability(true)

        verify { button.isEnabled = true }
        verify { button.isFocusable = true }
    }

    @Test
    fun `retour ferme les informations de lecture sans quitter la video, commandes masquees`() {
        var shown = true

        val handled = closePlayerOverlay(
            dismissNextUp = { false },
            dismissPlaybackInfo = { shown.also { shown = false } },
            hideControls = { false },
        )

        handled shouldBe true
        shown shouldBe false
    }

    @Test
    fun `retour quitte la video quand il ne reste rien a fermer`() {
        closePlayerOverlay({ false }, { false }, { false }) shouldBe false
    }
}
