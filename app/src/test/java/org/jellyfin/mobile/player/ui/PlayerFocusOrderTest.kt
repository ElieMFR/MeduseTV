package org.jellyfin.mobile.player.ui

import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import java.io.File

/** Lecteur intégré à la télécommande : chaque bouton s'atteint dans l'ordre où il est affiché. */
class PlayerFocusOrderTest {
    private val layout = File("src/main/res/layout/exo_player_control_view.xml").readText()
    private val overlay = File("src/main/res/layout/fragment_player.xml").readText()
    private val row = listOf(
        "previous_button",
        "previous_chapter_button",
        "exo_play_pause",
        "next_chapter_button",
        "next_button",
        "subtitles_button",
        "audio_streams_button",
        "settings_button",
    )

    /** Attributs de la vue qui porte cet identifiant. */
    private fun view(id: String, source: String = layout) =
        source.split('<').single { "android:id=\"@+id/$id\"" in it }.substringBefore('>')

    private fun next(direction: String, id: String) = "android:nextFocus$direction=\"@id/$id\""

    @Test
    fun `gauche et droite parcourent la rangee sans en sortir`() {
        row.forEachIndexed { index, id ->
            view(id) shouldContain next("Left", row[(index - 1).coerceAtLeast(0)])
            view(id) shouldContain next("Right", row[(index + 1).coerceAtMost(row.lastIndex)])
        }
    }

    @Test
    fun `bas mene a la barre de temps, haut au bouton Passer`() {
        row.forEach { id ->
            view(id) shouldContain next("Down", "exo_progress")
            view(id) shouldContain next("Up", "skip_segment_button")
        }
    }

    @Test
    fun `bas depuis le bouton Passer revient sur Pause`() {
        view("skip_segment_button", overlay) shouldContain next("Down", "exo_play_pause")
    }
}
