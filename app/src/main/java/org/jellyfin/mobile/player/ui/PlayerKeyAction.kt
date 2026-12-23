package org.jellyfin.mobile.player.ui

import android.view.KeyEvent

/**
 * Ce qu'une touche de la télécommande fait dans le lecteur intégré, à la place du comportement de Media3.
 * Les actions « QUIET » avancent ou reculent sans afficher les commandes.
 */
enum class PlayerKeyAction { REWIND, FAST_FORWARD, NEXT, PREVIOUS, QUIET_REWIND, QUIET_FAST_FORWARD, TOGGLE_PAUSE }

/**
 * @param timeBarFocused la barre de temps est sélectionnée, commandes affichées
 * @param quietSeek les commandes sont masquées et aucun bouton à l'écran ne tient la sélection
 * @param okPauses les commandes sont masquées et aucun bouton à l'écran ne tient la sélection
 */
fun playerKeyAction(
    keyCode: Int,
    timeBarFocused: Boolean,
    quietSeek: Boolean = false,
    okPauses: Boolean = false,
): PlayerKeyAction? =
    when (keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
            PlayerKeyAction.TOGGLE_PAUSE.takeIf { okPauses || timeBarFocused }
        KeyEvent.KEYCODE_MEDIA_REWIND -> PlayerKeyAction.REWIND
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> PlayerKeyAction.FAST_FORWARD
        KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> PlayerKeyAction.NEXT
        KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> PlayerKeyAction.PREVIOUS
        KeyEvent.KEYCODE_DPAD_LEFT ->
            arrowAction(timeBarFocused, quietSeek, PlayerKeyAction.REWIND, PlayerKeyAction.QUIET_REWIND)
        KeyEvent.KEYCODE_DPAD_RIGHT ->
            arrowAction(timeBarFocused, quietSeek, PlayerKeyAction.FAST_FORWARD, PlayerKeyAction.QUIET_FAST_FORWARD)
        else -> null
    }

private fun arrowAction(
    timeBarFocused: Boolean,
    quietSeek: Boolean,
    shown: PlayerKeyAction,
    quiet: PlayerKeyAction,
): PlayerKeyAction? = when {
    timeBarFocused -> shown
    quietSeek -> quiet
    else -> null
}
