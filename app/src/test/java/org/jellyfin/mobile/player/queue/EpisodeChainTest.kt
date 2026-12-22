package org.jellyfin.mobile.player.queue

import androidx.lifecycle.MutableLiveData
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.player.PlayerException
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.MediaSourceResolver
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Passage d'un épisode à un autre. */
class EpisodeChainTest {
    private val starts = mutableListOf<Any?>()
    private val viewModel = mockk<PlayerViewModel>(relaxed = true)

    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    private fun queueWithDeadServer(episodes: List<UUID>): QueueManager {
        mockkStatic("org.jellyfin.sdk.api.client.extensions.ApiClientExtensionsKt")
        val apiClient = mockk<ApiClient>()
        every { apiClient.videosApi } returns mockk()
        val resolver = mockk<MediaSourceResolver>()
        coEvery {
            resolver.resolveMediaSource(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            starts += args[4]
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
        val source = mockk<RemoteJellyfinMediaSource>(relaxed = true)
        every { source.itemId } returns episodes.first()
        every { source.maxStreamingBitrate } returns null
        val manager = QueueManager(viewModel)
        manager.serverRetryDelayMs = 1
        val live = mockk<MutableLiveData<JellyfinMediaSource>>(relaxed = true)
        every { live.value } returns source
        set(manager, "_currentMediaSource", live)
        set(manager, "currentQueue", episodes)
        return manager
    }

    private fun set(target: Any, name: String, value: Any) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)

    @Test
    fun `serveur muet à la fin d'un épisode, il est attendu avant d'abandonner`() = runBlocking<Unit> {
        val manager = queueWithDeadServer(List(3) { UUID.randomUUID() })

        manager.next() shouldBe false

        starts.size shouldBe 5
        verify(exactly = 1) { viewModel.showError(any()) }
    }

    @Test
    fun `depuis la liste des épisodes, la reprise recule comme ailleurs`() = runBlocking<Unit> {
        val season = List(3) { UUID.randomUUID() }
        val manager = queueWithDeadServer(season)
        val episodes = season.map { uuid -> mockk<BaseItemDto> { every { id } returns uuid } }
        every { episodes[2].userData?.playbackPositionTicks } returns 40.seconds.inWholeNanoseconds / 100

        manager.playEpisode(episodes[2], episodes)

        // Duration est une classe valeur : selon l'appel, l'argument arrive emballé ou en nombre brut
        val start = starts.first().let { if (it is Duration) it else it.toString() }
        start.toString() shouldBe 35.seconds.toString()
    }
}
