package org.jellyfin.mobile.player

import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.DefaultAnalyticsCollector
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.jellyfin.mobile.player.queue.QueueManager
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.player.ui.PlayState
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class PlayerViewModelCorrectionsTest {
    private val viewModel = mockk<PlayerViewModel>()
    private val queueManager = mockk<QueueManager>(relaxed = true)

    @AfterEach
    fun tearDown() = unmockkAll()

    private fun set(name: String, value: Any) =
        PlayerViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }.set(viewModel, value)

    private fun pick(playing: Boolean) {
        mockkStatic("androidx.lifecycle.ViewModelKt")
        every { viewModel.viewModelScope } returns CoroutineScope(Dispatchers.Unconfined)
        set("queueManager", queueManager)
        every { viewModel.queueManager } returns queueManager
        coEvery { queueManager.playEpisode(any(), any()) } returns playing
        every { viewModel.mediaSourceOrNull } returns mockk<RemoteJellyfinMediaSource>()
        every { viewModel.getStateAndPause() } returns PlayState(true, 10.seconds)
        every { viewModel.play() } just runs
        every { viewModel["reportPlaybackStop"]() } returns Unit
        coEvery { viewModel["reportElementLeft"](any<JellyfinMediaSource>(), any<Long>()) } returns Unit
        every { viewModel.playEpisode(any(), any()) } answers { callOriginal() }

        viewModel.playEpisode(mockk(), emptyList())
    }

    @Test
    fun `un choix raté dans la liste n'est pas signalé au serveur`() {
        pick(playing = false)

        verify(exactly = 0) { viewModel["reportPlaybackStop"]() }
        coVerify(exactly = 0) { viewModel["reportElementLeft"](any<JellyfinMediaSource>(), any<Long>()) }
        verify(exactly = 1) { viewModel.play() }
    }

    @Test
    fun `un choix réussi signale l'arrêt de la vidéo quittée`() {
        pick(playing = true)

        coVerify(exactly = 1) { viewModel["reportElementLeft"](any<JellyfinMediaSource>(), 10_000L) }
    }

    @Test
    fun `après un décodeur son en échec, la vitesse et la pause sont gardées`() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 0L
        val old = mockk<ExoPlayer>(relaxed = true) {
            every { playWhenReady } returns false
            every { playbackParameters } returns PlaybackParameters(1.5f)
        }
        val new = mockk<ExoPlayer>(relaxed = true)
        var player: ExoPlayer = old
        every { viewModel.playerOrNull } answers { player }
        every { viewModel.setupPlayer() } answers { player = new }
        every { viewModel["buildAnalyticsCollector"]() } returns mockk<DefaultAnalyticsCollector>()
        set("queueManager", queueManager)
        every { viewModel.queueManager } returns queueManager
        every { viewModel.onPlayerError(any()) } answers { callOriginal() }

        viewModel.onPlayerError(
            PlaybackException("son", mockk<MediaCodecDecoderException>(), PlaybackException.ERROR_CODE_DECODING_FAILED),
        )

        verify { new.setPlaybackSpeed(1.5f) }
        verify(exactly = 1) { queueManager.tryRestartPlayback(false) }
    }

    private fun item(kind: BaseItemKind) = mockk<BaseItemDto> { every { type } returns kind }

    @Test
    fun `un direct rechargé repart au direct, un film à sa position`() {
        seekOnLoad(item(BaseItemKind.TV_CHANNEL), 3.minutes).shouldBeNull()
        seekOnLoad(item(BaseItemKind.MOVIE), 3.minutes) shouldBe 180_000L
    }

    @Test
    fun `une chaîne dont le flux s'arrête n'est pas marquée vue`() {
        hasFinished(Player.STATE_ENDED, item(BaseItemKind.TV_CHANNEL)) shouldBe false
        hasFinished(Player.STATE_ENDED, item(BaseItemKind.MOVIE)) shouldBe true
    }
}
