package org.jellyfin.mobile.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.mobile.webapp.WebappFunctionChannel
import java.util.UUID

private const val POSITION_REPORT_MS = 1000L

/** État du lecteur sous le nom qu'attend ExoPlayerPlugin.js. */
internal fun syncPlayStateName(playbackState: Int): String = when (playbackState) {
    Player.STATE_BUFFERING -> "buffering"
    Player.STATE_READY -> "ready"
    Player.STATE_ENDED -> "ended"
    else -> "idle"
}

@Suppress("LongParameterList")
internal fun syncPlayStateScript(
    id: Int,
    state: String,
    paused: Boolean,
    positionMs: Long,
    rate: Float,
    seeked: Boolean,
): String = "window.ExoPlayer?.onNativeState(" +
    "{id:$id,state:'$state',paused:$paused,positionMs:$positionMs,rate:$rate,seeked:$seeked});"

internal fun syncPlayRequestScript(id: Int, action: String, value: String? = null): String =
    "window.ExoPlayer?.onNativeRequest($id,'$action'${value?.let { ",$it" }.orEmpty()});"

/**
 * TV build: liaison entre le lecteur et le visionnage en groupe (SyncPlay) de la page. L'état du lecteur part vers
 * elle, et les commandes de l'utilisateur lui sont demandées au lieu d'être appliquées : le groupe répond par les
 * ordres habituels. N'existe que pendant une lecture en groupe.
 */
class SyncPlayBridge(private val webapp: WebappFunctionChannel, private val id: Int) : Player.Listener {
    // Portée à part : « arrêté » doit encore partir quand celle du ViewModel est annulée
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val scripts = Channel<String>(Channel.UNLIMITED)
    private var player: Player? = null
    private var positionReports: Job? = null

    init {
        scope.launch { for (script in scripts) webapp.send(script) }
    }

    /** Aussi quand le lecteur est recréé (changement de décodeur). */
    fun attach(player: Player) {
        this.player?.removeListener(this)
        this.player = player
        player.addListener(this)
        positionReports?.cancel()
        positionReports = scope.launch {
            while (true) {
                delay(POSITION_REPORT_MS)
                if (player.isPlaying) report(player, seeked = false)
            }
        }
    }

    override fun onEvents(player: Player, events: Player.Events) =
        report(player, seeked = events.contains(Player.EVENT_POSITION_DISCONTINUITY))

    private fun report(player: Player, seeked: Boolean) = send(
        syncPlayStateScript(
            id = id,
            state = syncPlayStateName(player.playbackState),
            paused = !player.playWhenReady,
            positionMs = player.currentPosition,
            rate = player.playbackParameters.speed,
            seeked = seeked,
        ),
    )

    fun close(positionMs: Long) {
        positionReports?.cancel()
        player?.removeListener(this)
        player = null
        send(syncPlayStateScript(id, "stopped", paused = true, positionMs, rate = 1f, seeked = false))
        scripts.close()
    }

    fun next() = send(syncPlayRequestScript(id, "next"))

    fun previous() = send(syncPlayRequestScript(id, "previous"))

    fun playEpisodes(ids: List<UUID>) =
        // Sans tirets : la page compare ces identifiants à ceux du serveur
        send(syncPlayRequestScript(id, "episode", ids.joinToString(",", "[", "]") { "'${it.toString().replace("-", "")}'" }))

    /** Le lecteur que voient les boutons : pause, reprise et saut deviennent des demandes au groupe. */
    fun wrap(player: Player): Player = object : ForwardingPlayer(player) {
        override fun play() = send(syncPlayRequestScript(id, "unpause"))

        override fun pause() = send(syncPlayRequestScript(id, "pause"))

        override fun setPlayWhenReady(playWhenReady: Boolean) = if (playWhenReady) play() else pause()

        override fun seekTo(positionMs: Long) =
            send(syncPlayRequestScript(id, "seek", positionMs.coerceAtLeast(0).toString()))

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) = seekTo(positionMs)

        override fun seekBack() = seekTo(currentPosition - seekBackIncrement)

        override fun seekForward() = seekTo(currentPosition + seekForwardIncrement)
    }

    private fun send(script: String) {
        scripts.trySend(script)
    }
}
