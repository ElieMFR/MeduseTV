package org.jellyfin.mobile.player.source

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.api.operations.MediaInfoApi
import org.jellyfin.sdk.api.operations.UserLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaProtocol
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.PlaybackInfoResponse
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID

// Le serveur ignore la limite de débit d'une adresse web lue telle quelle : la qualité choisie restait sans effet
class WebFileQualityTest {
    private val requests = mutableListOf<PlaybackInfoDto>()

    @AfterEach
    fun tearDown() = unmockkAll()

    private fun resolver(sourceBitrate: Int?, live: Boolean = false): MediaSourceResolver {
        mockkStatic("org.jellyfin.sdk.api.client.extensions.ApiClientExtensionsKt")
        val source = mockk<MediaSourceInfo>(relaxed = true) {
            every { protocol } returns MediaProtocol.HTTP
            every { path } returns "http://serveur/movie/1.mp4"
            every { container } returns "mp4"
            every { bitrate } returns sourceBitrate
            every { isInfiniteStream } returns live
            every { supportsDirectPlay } returns true
            every { id } returns "1"
            every { liveStreamId } returns null
            every { mediaStreams } returns emptyList()
        }
        val answer = mockk<PlaybackInfoResponse> {
            every { playSessionId } returns "s"
            every { mediaSources } returns listOf(source)
        }
        val response = mockk<Response<PlaybackInfoResponse>> { every { content } returns answer }
        val mediaInfo = mockk<MediaInfoApi> {
            coEvery { getPostedPlaybackInfo(any(), any()) } answers {
                requests += secondArg<PlaybackInfoDto>()
                response
            }
        }
        val userLibrary = mockk<UserLibraryApi> {
            coEvery { getItem(any(), any()) } returns mockk<Response<BaseItemDto>> {
                every { content } returns mockk(relaxed = true)
            }
        }
        val apiClient = mockk<ApiClient>()
        every { apiClient.mediaInfoApi } returns mediaInfo
        every { apiClient.userLibraryApi } returns userLibrary
        val check = mockk<DirectPlayCheck> { coEvery { needsRepackaging(any(), any()) } returns false }
        return MediaSourceResolver(apiClient, check)
    }

    private fun resolve(resolver: MediaSourceResolver, limit: Int?) = runBlocking {
        resolver.resolveMediaSource(UUID.randomUUID(), maxStreamingBitrate = limit)
    }

    @Test
    fun `une qualité sous le débit du fichier demande au serveur de le convertir`() {
        resolve(resolver(sourceBitrate = 4_000_000), 720_000)

        requests.map { it.enableDirectPlay } shouldBe listOf(null, false)
    }

    @Test
    fun `un débit inconnu et une qualité choisie, la limite est respectée`() {
        resolve(resolver(sourceBitrate = null), 720_000)

        requests.map { it.enableDirectPlay } shouldBe listOf(null, false)
    }

    @Test
    fun `sans limite, sous la limite ou en direct, le fichier est lu tel quel`() {
        resolve(resolver(sourceBitrate = 4_000_000), null)
        resolve(resolver(sourceBitrate = 4_000_000), 8_000_000)
        resolve(resolver(sourceBitrate = 4_000_000, live = true), 720_000)

        requests.map { it.enableDirectPlay } shouldBe listOf(null, null, null)
    }
}
