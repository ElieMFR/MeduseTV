package org.jellyfin.mobile.player.queue

import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.player.PlayerException
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.mobile.player.source.MediaSourceResolver
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.util.UUID

class QueueManagerErrorTest {
    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    @Test
    fun `un échec au lancement de la lecture est remonté à l'écran`() {
        mockkStatic("org.jellyfin.sdk.api.client.extensions.ApiClientExtensionsKt")
        val apiClient = mockk<ApiClient>()
        every { apiClient.videosApi } returns mockk()
        val resolver = mockk<MediaSourceResolver>()
        coEvery {
            resolver.resolveMediaSource(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers { Result.failure<RemoteJellyfinMediaSource>(PlayerException.NetworkFailure()) }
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
        val queueManager = QueueManager(mockk<PlayerViewModel>(relaxed = true))
        val playOptions = PlayOptions(
            ids = listOf(UUID.randomUUID()),
            mediaSourceId = null,
            startIndex = 0,
            startPosition = null,
            audioStreamIndex = null,
            subtitleStreamIndex = null,
        )

        val error = runBlocking { queueManager.initializePlaybackQueue(playOptions) }

        error.shouldBeInstanceOf<PlayerException.NetworkFailure>()
    }
}
