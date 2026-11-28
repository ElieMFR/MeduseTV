package org.jellyfin.mobile.player.ui

import io.kotest.matchers.string.shouldContain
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

    @Test
    fun `le premier bouton garde sa marge sans le cadenas`() {
        view("audio_streams_button") shouldContain "app:layout_goneMarginStart=\"@dimen/exo_bottom_controls_margin\""
    }
}
