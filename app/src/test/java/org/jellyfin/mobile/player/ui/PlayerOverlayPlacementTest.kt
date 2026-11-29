package org.jellyfin.mobile.player.ui

import android.view.View
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import org.jellyfin.mobile.R
import org.junit.jupiter.api.Test

/** Lecteur intégré : le bouton Passer reste dégagé des sous-titres, et la flèche retour rend la sélection. */
class PlayerOverlayPlacementTest {
    // Bas du bouton Passer à 172 dp, 52 dp de haut, 8 dp d'écart, sur un écran de 540 dp
    private val skipButtonTop = (172f + 52f + 8f) / 540f

    @Test
    fun `les sous-titres passent au-dessus du bouton Passer quand les commandes sont affichees`() {
        subtitleBottomPadding(true, false, skipButtonTop) shouldBeGreaterThanOrEqual skipButtonTop
    }

    @Test
    fun `les sous-titres passent au-dessus du bouton Passer quand la carte est affichee`() {
        subtitleBottomPadding(false, true, skipButtonTop) shouldBeGreaterThanOrEqual skipButtonTop
    }

    @Test
    fun `sans bouton Passer les sous-titres gardent leur place`() {
        subtitleBottomPadding(true, false, 0f) shouldBe 0.31f
        subtitleBottomPadding(false, true, 0f) shouldBe 0.44f
    }

    @Test
    fun `commandes affichees les sous-titres passent au-dessus de la carte reduite`() {
        // Carte réduite : bas à 148 dp (au-dessus des commandes, 141 dp), 94 dp de haut
        val cardTop = (148f + 94f) / 540f
        subtitleBottomPadding(true, true, 0f) shouldBeGreaterThanOrEqual cardTop
        subtitleBottomPadding(true, true, skipButtonTop) shouldBeGreaterThanOrEqual cardTop
    }

    @Test
    fun `commandes masquees les sous-titres passent au-dessus de la carte au titre sur deux lignes`() {
        // Carte entière : bas à 22 dp, 210 dp de haut avec un titre sur deux lignes
        val cardTop = (22f + 210f) / 540f
        subtitleBottomPadding(false, true, 0f) shouldBeGreaterThanOrEqual cardTop
        subtitleBottomPadding(false, true, skipButtonTop) shouldBeGreaterThanOrEqual cardTop
    }

    @Test
    fun `commandes masquees les sous-titres restent en bas, sous le bouton Passer`() {
        subtitleBottomPadding(false, false, skipButtonTop) shouldBe 0.08f
    }

    @Test
    fun `bas depuis la fleche retour revient au bouton d'origine`() {
        focusBelowBackArrow(R.id.settings_button) shouldBe R.id.settings_button
    }

    @Test
    fun `sans origine connue bas depuis la fleche retour mene a Pause`() {
        focusBelowBackArrow(null) shouldBe R.id.exo_play_pause
        focusBelowBackArrow(View.NO_ID) shouldBe R.id.exo_play_pause
    }
}
