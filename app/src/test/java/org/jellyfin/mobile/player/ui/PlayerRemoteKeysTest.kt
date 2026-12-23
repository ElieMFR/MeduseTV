package org.jellyfin.mobile.player.ui

import android.view.KeyEvent
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PlayerRemoteKeysTest {
    @Test
    fun `les pas par défaut sont ceux du lecteur web`() {
        DisplayPreferences().skipBackLength shouldBe 10_000L
        DisplayPreferences().skipForwardLength shouldBe 30_000L
    }

    @Test
    fun `les touches avance, recul, suivant et précédent sont reconnues`() {
        playerKeyAction(KeyEvent.KEYCODE_MEDIA_REWIND, false) shouldBe PlayerKeyAction.REWIND
        playerKeyAction(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, false) shouldBe PlayerKeyAction.FAST_FORWARD
        playerKeyAction(KeyEvent.KEYCODE_MEDIA_NEXT, false) shouldBe PlayerKeyAction.NEXT
        playerKeyAction(KeyEvent.KEYCODE_MEDIA_PREVIOUS, false) shouldBe PlayerKeyAction.PREVIOUS
    }

    @Test
    fun `gauche et droite font un pas seulement sur la barre de temps`() {
        playerKeyAction(KeyEvent.KEYCODE_DPAD_LEFT, true) shouldBe PlayerKeyAction.REWIND
        playerKeyAction(KeyEvent.KEYCODE_DPAD_RIGHT, true) shouldBe PlayerKeyAction.FAST_FORWARD
        playerKeyAction(KeyEvent.KEYCODE_DPAD_LEFT, false) shouldBe null
        playerKeyAction(KeyEvent.KEYCODE_DPAD_RIGHT, false) shouldBe null
    }

    // D24
    @Test
    fun `commandes masquees, gauche et droite font un pas sans les afficher`() {
        playerKeyAction(KeyEvent.KEYCODE_DPAD_LEFT, false, true) shouldBe PlayerKeyAction.QUIET_REWIND
        playerKeyAction(KeyEvent.KEYCODE_DPAD_RIGHT, false, true) shouldBe PlayerKeyAction.QUIET_FAST_FORWARD
        playerKeyAction(KeyEvent.KEYCODE_DPAD_UP, false, true) shouldBe null
        playerKeyAction(KeyEvent.KEYCODE_DPAD_CENTER, false, true) shouldBe null
    }

    @Test
    fun `la pastille additionne les appuis de meme sens`() {
        accumulatedSeek(0, 30_000) shouldBe 30_000L
        accumulatedSeek(30_000, 30_000) shouldBe 60_000L
        accumulatedSeek(60_000, -10_000) shouldBe -10_000L
        accumulatedSeek(-10_000, -10_000) shouldBe -20_000L
    }

    @Test
    fun `les autres touches restent au lecteur`() {
        playerKeyAction(KeyEvent.KEYCODE_DPAD_CENTER, true) shouldBe null
        playerKeyAction(KeyEvent.KEYCODE_DPAD_UP, true) shouldBe null
        playerKeyAction(KeyEvent.KEYCODE_BACK, false) shouldBe null
    }

    @Test
    fun `chaine plus et chaine moins font comme suivant et precedent`() {
        playerKeyAction(KeyEvent.KEYCODE_CHANNEL_UP, timeBarFocused = false) shouldBe PlayerKeyAction.NEXT
        playerKeyAction(KeyEvent.KEYCODE_CHANNEL_DOWN, timeBarFocused = false) shouldBe PlayerKeyAction.PREVIOUS
    }
}
