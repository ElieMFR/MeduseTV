package org.jellyfin.mobile.webapp

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ChannelIterator

/**
 * Allows to call functions within the webapp
 */
class WebappFunctionChannel {
    private val internalChannel = Channel<String>()

    operator fun iterator(): ChannelIterator<String> = internalChannel.iterator()

    fun call(action: String) = internalChannel.trySend(action).isSuccess

    /** Attend que la page soit prête à recevoir : rien ne se perd quand plusieurs appels se suivent. */
    suspend fun send(action: String) = internalChannel.send(action)

    // Web component helpers
    fun callPlaybackManagerAction(action: String) = call("$PLAYBACK_MANAGER.$action();")
    fun setVolume(volume: Int) = call(
        "$PLAYBACK_MANAGER.sendCommand({" +
            "Name: 'SetVolume', Arguments: { Volume: $volume }" +
            "});",
    )

    fun seekTo(pos: Long) = call("$PLAYBACK_MANAGER.seekMs($pos);")
    // Fenêtres et panneaux se ferment d'abord : un plugin peut remplacer goBack (voir tvfocus.js). Page pas fini de
    // démarrer (pas encore de goBack) : retour au choix du serveur
    fun goBack() = call(
        "if (!window.TvFocus?.closeTopModal()) " +
            "$NAVIGATION_HELPER ? $NAVIGATION_HELPER.goBack() : window.NativeInterface.openServerSelection();",
    )

    companion object {
        private const val NAVIGATION_HELPER = "window.NavigationHelper"
        private const val PLAYBACK_MANAGER = "$NAVIGATION_HELPER.playbackManager"
    }
}
