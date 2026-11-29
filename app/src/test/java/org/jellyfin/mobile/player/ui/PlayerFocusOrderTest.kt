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
    fun `bas mene a la barre de temps`() {
        row.forEach { id -> view(id) shouldContain next("Down", "exo_progress") }
    }

    // La carte de l'épisode suivant est en bas à droite, le bouton Passer en bas à gauche.
    // Carte cachée, la sélection suit la chaîne : le haut de son bouton mène au bouton Passer.
    @Test
    fun `haut mene au bouton Passer a gauche, a la carte a droite`() {
        row.take(5).forEach { id -> view(id) shouldContain next("Up", "skip_segment_button") }
        row.drop(5).forEach { id -> view(id) shouldContain next("Up", "next_up_play_button") }
        view("next_up_play_button", overlay) shouldContain next("Up", "skip_segment_button")
    }

    @Test
    fun `la carte de l'episode suivant se parcourt avec gauche et droite`() {
        view("next_up_play_button", overlay) shouldContain next("Right", "next_up_hide_button")
        view("next_up_hide_button", overlay) shouldContain next("Left", "next_up_play_button")
    }

    @Test
    fun `bas depuis le bouton Passer revient sur Pause`() {
        view("skip_segment_button", overlay) shouldContain next("Down", "exo_play_pause")
    }
}
