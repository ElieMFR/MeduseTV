package org.jellyfin.mobile.player

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

/** Lecteur recréé quand le décodeur change. */
class PlayerRecreationTest {
    @Test
    fun `la vitesse et la pause passent au nouveau lecteur`() {
        val old = mockk<Player> {
            every { playWhenReady } returns false
            every { playbackParameters } returns PlaybackParameters(1.5f)
        }
        val new = mockk<Player>(relaxed = true)
        var restartedPlaying: Boolean? = null

        recreatePlayer(old, recreate = { new }) { restartedPlaying = it }

        verify { new.setPlaybackSpeed(1.5f) }
        restartedPlaying shouldBe false
    }

    @Test
    fun `sans ancien lecteur, la lecture démarre`() {
        var restartedPlaying: Boolean? = null

        recreatePlayer(null, recreate = { null }) { restartedPlaying = it }

        restartedPlaying shouldBe true
    }
}
