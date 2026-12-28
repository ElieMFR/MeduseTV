package org.jellyfin.mobile.player.queue

import android.net.Uri
import androidx.lifecycle.MutableLiveData
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.MediaSourceResolver
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.player.ui.PlayState
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.api.operations.ItemsApi
import org.jellyfin.sdk.api.operations.LibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaProtocol
import org.jellyfin.sdk.model.api.PlayMethod
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.util.UUID
import kotlin.time.Duration

/** Épisode d'une chaîne (XFusion) : la page web ne donne que lui, sans série ni saison. */
class ChannelSeasonQueueTest {
    private val season = List(3) { UUID.randomUUID() }
    private val folderId = UUID.randomUUID()
    private lateinit var resolver: MediaSourceResolver
    private val viewModel = mockk<PlayerViewModel>(relaxed = true)

    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    private fun episode(uuid: UUID, number: Int) = mockk<BaseItemDto>(relaxed = true).also {
        every { it.id } returns uuid
        every { it.type } returns BaseItemKind.EPISODE
        every { it.indexNumber } returns number
        every { it.seriesId } returns null
        every { it.channelId } returns UUID.randomUUID()
    }

    private fun queue(played: BaseItemDto, published: Boolean = false): QueueManager {
        mockkStatic("org.jellyfin.sdk.api.client.extensions.ApiClientExtensionsKt")
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)

        val apiClient = mockk<ApiClient>()
        every { apiClient.videosApi } returns mockk(relaxed = true)
        every { apiClient.deviceInfo } returns mockk(relaxed = true)
        val folder = mockk<BaseItemDto> { every { id } returns folderId }
        val libraryApi = mockk<LibraryApi>()
        coEvery { libraryApi.getAncestors(any(), any()) } returns mockk<Response<List<BaseItemDto>>> {
            every { content } returns listOf(folder)
        }
        every { apiClient.libraryApi } returns libraryApi
        val result = mockk<BaseItemDtoQueryResult> {
            every { items } returns season.mapIndexed { index, uuid -> episode(uuid, index + 1) }
        }
        val itemsApi = mockk<ItemsApi>()
        coEvery { itemsApi.getItems(parentId = folderId) } returns mockk<Response<BaseItemDtoQueryResult>> {
            every { content } returns result
        }
        every { apiClient.itemsApi } returns itemsApi

        val source = mockk<RemoteJellyfinMediaSource>(relaxed = true)
        every { source.item } returns played
        every { source.itemId } returns played.id
        every { source.playMethod } returns PlayMethod.DIRECT_PLAY
        every { source.sourceInfo.protocol } returns MediaProtocol.FILE
        resolver = mockk()
        coEvery {
            resolver.resolveMediaSource(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns Result.success(source)
        val profileBuilder = mockk<DeviceProfileBuilder>()
        every { profileBuilder.getDeviceProfile() } returns mockk()
        startKoin {
            modules(
                module {
                    single { apiClient }
                    single { resolver }
                    single { profileBuilder }
                    factory<androidx.media3.exoplayer.source.MediaSource.Factory> { mockk(relaxed = true) }
                },
            )
        }
        val manager = QueueManager(viewModel)
        // Sans Android, une vraie LiveData ne peut pas recevoir de valeur
        manager.javaClass.getDeclaredField("_currentMediaSource").apply { isAccessible = true }
            .set(manager, mockk<MutableLiveData<JellyfinMediaSource>>(relaxed = true) { every { value } returns source.takeIf { published } })
        return manager
    }

    private fun options(id: UUID) = PlayOptions(
        ids = listOf(id),
        mediaSourceId = null,
        startIndex = 0,
        startPosition = null,
        audioStreamIndex = null,
        subtitleStreamIndex = null,
    )

    // Vu à la revue du 2026-12-28 : écran noir sans rond pendant que le serveur prépare la vidéo
    @Test
    fun `l'attente est signalée au lancement et au changement de qualité, de son et de sous-titres`() = runBlocking<Unit> {
        val manager = queue(episode(season[1], 2), published = true)
        coEvery { viewModel.getStateAndPause() } returns PlayState(true, Duration.ZERO)
        val audio = mockk<org.jellyfin.sdk.model.api.MediaStream> {
            every { type } returns org.jellyfin.sdk.model.api.MediaStreamType.AUDIO
            every { index } returns 1
        }

        manager.initializePlaybackQueue(options(season[1]))
        manager.changeBitrate(1_000_000)
        manager.selectAudioStreamAndRestartPlayback(audio)
        manager.selectSubtitleStreamAndRestartPlayback(null)

        verify(exactly = 4) { viewModel.onSwitching(true) }
        verify(exactly = 4) { viewModel.onSwitching(false) }
    }

    @Test
    fun `un épisode de chaîne a un précédent et un suivant dans sa saison`() = runBlocking<Unit> {
        val manager = queue(episode(season[1], 2))

        manager.initializePlaybackQueue(options(season[1]))

        manager.hasPrevious() shouldBe true
        manager.hasNext() shouldBe true
    }

    @Test
    fun `la liste des épisodes d'un épisode de chaîne donne sa saison`() = runBlocking<Unit> {
        val manager = queue(episode(season[1], 2), published = true)

        manager.getSeasonEpisodes().map { it.id } shouldBe season
    }

    @Test
    fun `la qualité choisie dans le lecteur sert à la vidéo suivante`() = runBlocking<Unit> {
        val manager = queue(episode(season[1], 2))

        manager.initializePlaybackQueue(options(season[1]), chosenBitrate = 8_000_000)

        coVerify { resolver.resolveMediaSource(any(), any(), any(), 8_000_000, any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `le dernier épisode de la saison n'a pas de suivant`() = runBlocking<Unit> {
        val manager = queue(episode(season[2], 3))

        manager.initializePlaybackQueue(options(season[2]))

        manager.hasPrevious() shouldBe true
        manager.hasNext() shouldBe false
    }

    @Test
    fun `un serveur qui refuse d'arrêter la conversion ne fait pas tomber le changement de qualité`() =
        runBlocking<Unit> {
            val manager = queue(episode(season[1], 2), published = true)
            coEvery { viewModel.stopTranscoding(any()) } throws InvalidStatusException(500)
            every { viewModel.getStateAndPause() } returns PlayState(true, Duration.ZERO)

            manager.changeBitrate(8_000_000) shouldBe true

            verify { viewModel.load(any(), any(), true) }
        }
}
