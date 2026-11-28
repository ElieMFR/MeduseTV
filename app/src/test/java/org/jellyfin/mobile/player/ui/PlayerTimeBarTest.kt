package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.jellyfin.mobile.utils.Constants
import org.junit.jupiter.api.Test
import java.io.File

/** Lecteur intégré à la télécommande : accès à la barre de temps et durée d'affichage des commandes. */
class PlayerTimeBarTest {
    private val layout = File("src/main/res/layout/exo_player_control_view.xml").readText()

    /** Attributs de la vue qui porte cet identifiant. */
    private fun view(id: String) = layout.split('<').single { "android:id=\"@+id/$id\"" in it }.substringBefore('>')

    @Test
    fun `bas depuis Pause mene a la barre de temps, haut en revient`() {
        view("exo_play_pause") shouldContain "android:nextFocusDown=\"@id/exo_progress\""
        view("exo_progress") shouldContain "android:nextFocusUp=\"@id/exo_play_pause\""
    }

    @Test
    fun `les commandes restent affichees 5 secondes`() {
        Constants.DEFAULT_CONTROLS_TIMEOUT_MS shouldBe 5000
    }
}
