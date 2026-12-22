package org.jellyfin.mobile.player.queue

import androidx.lifecycle.MutableLiveData
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.player.PlayerException
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.MediaSourceResolver
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.player.ui.PlayState
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.util.UUID
import kotlin.time.Duration

/** Serveur qui ne répond pas pendant une lecture. */
class QueueManagerOutageTest {
    private var calls = 0
    private val viewModel = mockk<PlayerViewModel>(relaxed = true)

    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    private fun queueWithDeadServer(slow: Long = 0): QueueManager {
        mockkStatic("org.jellyfin.sdk.api.client.extensions.ApiClientExtensionsKt")
        val apiClient = mockk<ApiClient>()
        every { apiClient.videosApi } returns mockk()
        val resolver = mockk<MediaSourceResolver>()
        coEvery {
            resolver.resolveMediaSource(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            calls++
            delay(slow)
            Result.failure<RemoteJellyfinMediaSource>(PlayerException.NetworkFailure())
        }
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
        every { viewModel.getStateAndPause() } returns PlayState(true, Duration.ZERO)
        val source = mockk<RemoteJellyfinMediaSource>(relaxed = true)
        every { source.playMethod } returns PlayMethod.DIRECT_PLAY
        every { source.itemId } returns UUID.randomUUID()
        every { source.maxStreamingBitrate } returns null
        val manager = QueueManager(viewModel)
        manager.serverRetryDelayMs = 1
        val live = mockk<MutableLiveData<JellyfinMediaSource>>(relaxed = true)
        every { live.value } returns source
        set(manager, "_currentMediaSource", live)
        return manager
    }

    private fun set(target: Any, name: String, value: Any) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)

    private fun index(manager: QueueManager): Any? =
        manager.javaClass.getDeclaredField("currentQueueIndex").apply { isAccessible = true }.get(manager)

    private fun stream(type: MediaStreamType) = mockk<MediaStream>(relaxed = true).also {
        every { it.type } returns type
    }

    @Test
    fun `un changement de son, de sous-titres ou de qualité qui échoue le dit et la lecture reprend`() =
        runBlocking<Unit> {
            val manager = queueWithDeadServer()

            manager.selectAudioStreamAndRestartPlayback(stream(MediaStreamType.AUDIO)) shouldBe false
            manager.selectSubtitleStreamAndRestartPlayback(stream(MediaStreamType.SUBTITLE)) shouldBe false
            manager.changeBitrate(1_000_000) shouldBe false

            verify(exactly = 3) { viewModel.showError(any()) }
            verify(exactly = 3) { viewModel.play() }
        }

    @Test
    fun `après une coupure, le serveur est attendu avant d'abandonner`() = runBlocking<Unit> {
        val manager = queueWithDeadServer()

        manager.restartPlaybackWithFallback(Duration.ZERO) shouldBe false

        calls shouldBe 5
    }

    @Test
    fun `deux demandes d'épisode suivant rapprochées n'en sautent aucun`() = runBlocking<Unit> {
        val manager = queueWithDeadServer(slow = 200)
        set(manager, "currentQueue", List(4) { UUID.randomUUID() })

        val first = launch { manager.next() }
        delay(20)
        val second = launch { manager.next() }
        delay(20)

        index(manager) shouldBe 1
        first.join()
        second.join()
        // Une seule des deux demandes a chargé, avec ses cinq essais
        calls shouldBe 5
    }
}
