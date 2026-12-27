package org.jellyfin.mobile.player

import androidx.lifecycle.Lifecycle
import androidx.media3.common.Player
import org.jellyfin.mobile.player.ui.isLiveChannel
import org.jellyfin.sdk.model.api.BaseItemDto
import kotlin.time.Duration

/** TV build: où aller au chargement, en millisecondes. En direct le flux est neuf : l'ancienne position n'y est pas. */
fun seekOnLoad(item: BaseItemDto?, startTime: Duration): Long? =
    startTime.takeIf { it > Duration.ZERO && !isLiveChannel(item) }?.inWholeMilliseconds

/** TV build: une chaîne en direct ne se finit pas, un flux qui s'arrête ne la marque pas « vue ». */
fun hasFinished(playbackState: Int, item: BaseItemDto?): Boolean =
    playbackState == Player.STATE_ENDED && !isLiveChannel(item)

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
