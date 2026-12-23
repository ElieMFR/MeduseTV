package org.jellyfin.mobile.player.ui

import android.view.KeyEvent
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// Demandé le 2026-12-14 : OK met en pause du premier coup quand les commandes sont masquées
class OkPausesTest {
    @Test
    fun `OK met en pause seulement si rien d'autre n'attend la touche`() {
        listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER).forEach { key ->
            playerKeyAction(key, timeBarFocused = false, okPauses = true) shouldBe PlayerKeyAction.TOGGLE_PAUSE
            playerKeyAction(key, timeBarFocused = false) shouldBe null
        }
    }

    @Test
    fun `OK sur la barre de temps met en pause ou reprend`() {
        listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER).forEach { key ->
            playerKeyAction(key, timeBarFocused = true) shouldBe PlayerKeyAction.TOGGLE_PAUSE
        }
    }
}
