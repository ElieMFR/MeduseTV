package org.jellyfin.mobile.player.ui

import android.view.KeyEvent

/** Ce qu'une touche de la télécommande fait dans le lecteur intégré, à la place du comportement de Media3. */
enum class PlayerKeyAction { REWIND, FAST_FORWARD, NEXT, PREVIOUS }

fun playerKeyAction(keyCode: Int, timeBarFocused: Boolean): PlayerKeyAction? = when (keyCode) {
    KeyEvent.KEYCODE_MEDIA_REWIND -> PlayerKeyAction.REWIND
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> PlayerKeyAction.FAST_FORWARD
    KeyEvent.KEYCODE_MEDIA_NEXT -> PlayerKeyAction.NEXT
    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> PlayerKeyAction.PREVIOUS
    KeyEvent.KEYCODE_DPAD_LEFT -> PlayerKeyAction.REWIND.takeIf { timeBarFocused }
    KeyEvent.KEYCODE_DPAD_RIGHT -> PlayerKeyAction.FAST_FORWARD.takeIf { timeBarFocused }
    else -> null
}
