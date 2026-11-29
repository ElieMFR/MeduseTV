package org.jellyfin.mobile.player.ui

import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import java.io.File

/** Sur une TV, le lecteur intégré ne propose ni verrouillage de l'écran ni plein écran. */
class PlayerTvButtonsTest {
    private val layout = File("src/main/res/layout/exo_player_control_view.xml").readText()

    /** Attributs de la vue qui porte cet identifiant. */
    private fun view(id: String) = layout.split('<').single { "android:id=\"@+id/$id\"" in it }.substringBefore('>')

    @Test
    fun `cadenas et plein ecran masques`() {
        view("lock_screen_button") shouldContain "android:visibility=\"gone\""
        view("fullscreen_switcher") shouldContain "android:visibility=\"gone\""
    }

    // Modèle A : la rangée commence par Précédent, ancré au bord, et plus au cadenas masqué
    @Test
    fun `le premier bouton garde sa marge sans dependre du cadenas`() {
        view("previous_button") shouldContain "app:layout_constraintStart_toStartOf=\"parent\""
        view("previous_button") shouldContain "android:layout_marginStart=\"@dimen/player_row_margin\""
    }

    @Test
    fun `vitesse, qualite, decodeur et infos sont derriere le bouton des reglages`() {
        listOf("speed_button", "quality_button", "decoder_button", "info_button").forEach { id ->
            layout shouldNotContain "@+id/$id\""
        }
        view("settings_button") shouldContain "android:src=\"@drawable/ic_settings_white_24dp\""
    }
}
