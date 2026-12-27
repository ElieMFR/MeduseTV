package org.jellyfin.mobile.player

import androidx.lifecycle.Lifecycle
import androidx.media3.common.Player

/** Playback only starts on its own while the app is on screen. */
fun shouldPlayAfterLoad(requested: Boolean, appState: Lifecycle.State): Boolean =
    requested && appState.isAtLeast(Lifecycle.State.STARTED)

/**
 * TV build: recreating the player (decoder change) keeps the speed and the pause of [old].
 *
 * @param recreate releases [old] and returns the new player.
 * @param restart reloads the media, playing or not.
 */
fun recreatePlayer(old: Player?, recreate: () -> Player?, restart: (playWhenReady: Boolean) -> Unit) {
    val playWhenReady = old?.playWhenReady != false
    val speed = old?.playbackParameters?.speed
    val new = recreate()
    if (speed != null) new?.setPlaybackSpeed(speed)
    restart(playWhenReady)
}
