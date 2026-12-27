package org.jellyfin.mobile.player.queue

import android.media.session.MediaSession
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.player.PlayerException
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.MediaSourceResolver
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.utils.setPlaybackState
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.util.UUID

/** Changement d'épisode, de chaîne ou de programme : la panne ou la fin de la vidéo quittée en cours de route. */
class SwitchFailureTest {
    private val player = mockk<ExoPlayer>(relaxed = true)

    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    /** File de trois éléments dont le serveur ne sait charger aucun. */
    private fun queue(viewModel: PlayerViewModel, kind: BaseItemKind = BaseItemKind.MOVIE): QueueManager {
        mockkStatic("org.jellyfin.sdk.api.client.extensions.ApiClientExtensionsKt")
        val apiClient = mockk<ApiClient>()
        every { apiClient.videosApi } returns mockk()
        val resolver = mockk<MediaSourceResolver>()
        coEvery {
            resolver.resolveMediaSource(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns Result.failure<RemoteJellyfinMediaSource>(PlayerException.NetworkFailure())
        val profileBuilder = mockk<DeviceProfileBuilder>()
        every { profileBuilder.getDeviceProfile() } returns mockk()
        startKoin {
            modules(
                module {
                    single { apiClient }
                    single { resolver }
                    single { profileBuilder }
                },
            )
        }
        val manager = QueueManager(viewModel)
        manager.serverRetryDelayMs = 1
        val source = mockk<RemoteJellyfinMediaSource>(relaxed = true)
        every { source.item } returns mockk<BaseItemDto>(relaxed = true) { every { type } returns kind }
        val live = mockk<MutableLiveData<JellyfinMediaSource>>(relaxed = true) { every { value } returns source }
        set(manager, "_currentMediaSource", live)
        set(manager, "currentQueue", List(3) { UUID.randomUUID() })
        return manager
    }

    private fun set(target: Any, name: String, value: Any) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)

    private fun failingSwitch(
        state: Int,
        kind: BaseItemKind = BaseItemKind.MOVIE,
    ): Pair<PlayerViewModel, ExoPlaybackException> {
        val error = mockk<ExoPlaybackException>()
        every { player.playbackState } returns state
        every { player.playerError } returns error
        val viewModel = mockk<PlayerViewModel>(relaxed = true)
        every { viewModel.playerOrNull } returns player
        every { viewModel.askStillWatching } returns mockk { every { value } returns false }
        val manager = queue(viewModel, kind)
        runBlocking { manager.next() }
        return viewModel to error
    }

    @Test
    fun `un changement raté sur un lecteur en panne relance la reprise de la vidéo en cours`() {
        val (viewModel, error) = failingSwitch(Player.STATE_IDLE)

        verify(exactly = 1) { viewModel.onPlayerError(error) }
    }

    @Test
    fun `un changement raté après la fin de la vidéo quitte le lecteur`() {
        val (viewModel, _) = failingSwitch(Player.STATE_ENDED)

        verify(exactly = 1) { viewModel.stopWatching() }
    }

    @Test
    fun `un changement raté pendant la lecture la laisse continuer`() {
        val (viewModel, _) = failingSwitch(Player.STATE_READY)

        verify(exactly = 0) { viewModel.onPlayerError(any()) }
        verify(exactly = 0) { viewModel.stopWatching() }
    }

    /** Lecteur dont la vidéo se termine, [switching] pendant qu'un autre élément se charge. */
    @Suppress("DEPRECATION")
    private fun endVideo(switching: Boolean, kind: BaseItemKind = BaseItemKind.MOVIE): PlayerViewModel {
        val viewModel = mockk<PlayerViewModel>()
        val manager = queue(viewModel, kind)
        every { viewModel.onChannelLost() } just runs
        set(manager, "switchingItem", switching)
        mockkStatic("androidx.lifecycle.ViewModelKt")
        every { viewModel.viewModelScope } returns CoroutineScope(Dispatchers.Unconfined)
        mockkStatic("org.jellyfin.mobile.utils.MediaExtensionsKt")
        val mediaSession = mockk<MediaSession>(relaxed = true)
        every { mediaSession.setPlaybackState(any<Player>(), any()) } just runs

        fun setViewModel(name: String, value: Any) =
            PlayerViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }.set(viewModel, value)
        setViewModel("queueManager", manager)
        every { viewModel.queueManager } returns manager
        every { viewModel["updateSessionState"](any<Player>()) } returns Unit
        setViewModel("_playerState", mockk<MutableLiveData<Int>>(relaxed = true))
        setViewModel("_askStillWatching", mockk<MutableLiveData<Boolean>> { every { value } returns false })
        every { viewModel.playerOrNull } returns player
        every { viewModel.mediaSession } returns mediaSession
        every { viewModel["followServerWait"](any<Int>()) } returns Unit
        every { viewModel["stopProgressUpdates"]() } returns Unit
        every { viewModel["stopChapterMarkingUpdates"]() } returns Unit
        every { viewModel["stopSkipMediaSegmentUpdates"]() } returns Unit
        every { viewModel["stopNextUpUpdates"]() } returns Unit
        every { viewModel["reportPlaybackStop"]() } returns Unit
        every { viewModel["releasePlayer"]() } returns Unit
        coEvery { viewModel["playNextOrAsk"]() } coAnswers { callOriginal() }
        every { viewModel.onPlayerStateChanged(any(), any()) } answers { callOriginal() }

        viewModel.onPlayerStateChanged(true, Player.STATE_ENDED)
        return viewModel
    }

    @Test
    fun `la fin de la vidéo pendant un changement d'élément ne ferme pas le lecteur`() {
        val viewModel = endVideo(switching = true)

        verify(exactly = 0) { viewModel["releasePlayer"]() }
    }

    @Test
    fun `un flux en direct qui s'arrête garde le lecteur et le dit`() {
        val viewModel = endVideo(switching = false, kind = BaseItemKind.TV_CHANNEL)

        verify(exactly = 0) { viewModel["releasePlayer"]() }
        verify(exactly = 1) { viewModel.onChannelLost() }
    }

    @Test
    fun `une chaîne qui ne répond toujours pas laisse le choix, sans quitter`() {
        val (viewModel, _) = failingSwitch(Player.STATE_ENDED, BaseItemKind.TV_CHANNEL)

        verify(exactly = 1) { viewModel.onChannelLost() }
        verify(exactly = 0) { viewModel.stopWatching() }
    }

    @Test
    fun `la fin d'un film ferme le lecteur`() {
        val viewModel = endVideo(switching = false)

        verify(exactly = 1) { viewModel["releasePlayer"]() }
    }
}
