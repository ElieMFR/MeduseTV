package org.jellyfin.mobile.player.ui

import android.view.KeyEvent

/**
 * Ce qu'une touche de la télécommande fait dans le lecteur intégré, à la place du comportement de Media3.
 * Les actions « QUIET » avancent ou reculent sans afficher les commandes.
 */
enum class PlayerKeyAction { REWIND, FAST_FORWARD, NEXT, PREVIOUS, QUIET_REWIND, QUIET_FAST_FORWARD }

/**
 * @param timeBarFocused la barre de temps est sélectionnée, commandes affichées
 * @param quietSeek les commandes sont masquées et aucun bouton à l'écran ne tient la sélection
 */
fun playerKeyAction(keyCode: Int, timeBarFocused: Boolean, quietSeek: Boolean = false): PlayerKeyAction? =
    when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_REWIND -> PlayerKeyAction.REWIND
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> PlayerKeyAction.FAST_FORWARD
        KeyEvent.KEYCODE_MEDIA_NEXT -> PlayerKeyAction.NEXT
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> PlayerKeyAction.PREVIOUS
        KeyEvent.KEYCODE_DPAD_LEFT -> when {
            timeBarFocused -> PlayerKeyAction.REWIND
            quietSeek -> PlayerKeyAction.QUIET_REWIND
            else -> null
        }
        KeyEvent.KEYCODE_DPAD_RIGHT -> when {
            timeBarFocused -> PlayerKeyAction.FAST_FORWARD
            quietSeek -> PlayerKeyAction.QUIET_FAST_FORWARD
            else -> null
        }
        else -> null
    }
