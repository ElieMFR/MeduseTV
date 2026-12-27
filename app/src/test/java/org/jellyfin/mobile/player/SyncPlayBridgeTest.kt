package org.jellyfin.mobile.player

import androidx.media3.common.Player
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SyncPlayBridgeTest {
    @Test
    fun `player states carry the names the page expects`() {
        assertEquals("buffering", syncPlayStateName(Player.STATE_BUFFERING))
        assertEquals("ready", syncPlayStateName(Player.STATE_READY))
        assertEquals("ended", syncPlayStateName(Player.STATE_ENDED))
        assertEquals("idle", syncPlayStateName(Player.STATE_IDLE))
    }

    @Test
    fun `state and requests are written as calls to the page`() {
        assertEquals(
            "window.ExoPlayer?.onNativeState({id:2,state:'ready',paused:false,positionMs:1500,rate:1.0,seeked:true});",
            syncPlayStateScript(2, "ready", paused = false, positionMs = 1500, rate = 1f, seeked = true),
        )
        assertEquals("window.ExoPlayer?.onNativeRequest(2,'pause');", syncPlayRequestScript(2, "pause"))
        assertEquals("window.ExoPlayer?.onNativeRequest(2,'seek',900);", syncPlayRequestScript(2, "seek", "900"))
    }

    @Test
    fun `play options carry the group number only in a group`() {
        assertEquals(3, PlayOptions.fromJson("""{"ids":[],"syncPlayId":3}""")?.syncPlayId)
        assertNull(PlayOptions.fromJson("""{"ids":[]}""")?.syncPlayId)
    }
}
