package org.jellyfin.mobile.player.queue

import android.net.Uri
import androidx.lifecycle.MutableLiveData
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.MediaSourceResolver
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.api.operations.ItemsApi
import org.jellyfin.sdk.api.operations.LibraryApi
import org.jellyfin.sdk.api.operations.LiveTvApi
import org.jellyfin.sdk.model.DateTime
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

/** Changer de chaîne en direct, ou de programme en replay, sans quitter le lecteur. */
class ZapQueueTest {
    private val channelFolder = UUID.randomUUID()
    private val yesterday = UUID.randomUUID()
    private val today = UUID.randomUUID()
    private val channels = List(3) { UUID.randomUUID() }
    private val oldPrograms = List(2) { UUID.randomUUID() }
    private val programs = List(3) { UUID.randomUUID() }

    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    private fun item(uuid: UUID, kind: BaseItemKind, number: String? = null, hour: Int = 0) =
        mockk<BaseItemDto>(relaxed = true).also {
            every { it.id } returns uuid
            every { it.type } returns kind
            every { it.channelNumber } returns number
            every { it.name } returns number
            every { it.premiereDate } returns DateTime.of(2026, 12, 20, hour, 0)
            every { it.seriesId } returns null
            every { it.channelId } returns UUID.randomUUID()
        }

    private fun answer(vararg list: BaseItemDto) = mockk<Response<BaseItemDtoQueryResult>> {
        every { content } returns mockk { every { items } returns list.toList() }
    }

    private fun queue(played: BaseItemDto): QueueManager {
        mockkStatic("org.jellyfin.sdk.api.client.extensions.ApiClientExtensionsKt")
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)

        val apiClient = mockk<ApiClient>()
        every { apiClient.videosApi } returns mockk(relaxed = true)
        every { apiClient.deviceInfo } returns mockk(relaxed = true)

        // La liste du serveur arrive dans le désordre : « 10 » avant « 2 »
        val liveTvApi = mockk<LiveTvApi>()
        coEvery { liveTvApi.getLiveTvChannels(addCurrentProgram = true) } returns answer(
            item(channels[2], BaseItemKind.TV_CHANNEL, "10"),
            item(channels[0], BaseItemKind.TV_CHANNEL, "1"),
            item(channels[1], BaseItemKind.TV_CHANNEL, "2"),
        )
        every { apiClient.liveTvApi } returns liveTvApi

        val libraryApi = mockk<LibraryApi>()
        coEvery { libraryApi.getAncestors(any(), any()) } returns mockk<Response<List<BaseItemDto>>> {
            every { content } returns listOf(
                item(today, BaseItemKind.CHANNEL_FOLDER_ITEM),
                item(channelFolder, BaseItemKind.CHANNEL_FOLDER_ITEM),
            )
        }
        every { apiClient.libraryApi } returns libraryApi

        val itemsApi = mockk<ItemsApi>()
        coEvery { itemsApi.getItems(parentId = today) } returns answer(
            *programs.mapIndexed { index, uuid -> item(uuid, BaseItemKind.VIDEO, hour = 8 + index) }.toTypedArray(),
        )
        coEvery { itemsApi.getItems(parentId = yesterday) } returns answer(
            *oldPrograms.mapIndexed { index, uuid -> item(uuid, BaseItemKind.VIDEO, hour = 20 + index) }.toTypedArray(),
        )
        coEvery { itemsApi.getItems(parentId = channelFolder) } returns answer(
            item(today, BaseItemKind.CHANNEL_FOLDER_ITEM, hour = 12),
            item(yesterday, BaseItemKind.CHANNEL_FOLDER_ITEM, hour = 1),
        )
        every { apiClient.itemsApi } returns itemsApi

        val source = mockk<RemoteJellyfinMediaSource>(relaxed = true)
        every { source.item } returns played
        every { source.itemId } returns played.id
        every { source.playMethod } returns PlayMethod.DIRECT_PLAY
        every { source.sourceInfo.protocol } returns MediaProtocol.FILE
        val resolver = mockk<MediaSourceResolver>()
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
        val manager = QueueManager(mockk<PlayerViewModel>(relaxed = true))
        manager.javaClass.getDeclaredField("_currentMediaSource").apply { isAccessible = true }
            .set(manager, mockk<MutableLiveData<JellyfinMediaSource>>(relaxed = true) { every { value } returns null })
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

    @Suppress("UNCHECKED_CAST")
    private fun ids(manager: QueueManager) =
        manager.javaClass.getDeclaredField("currentQueue").apply { isAccessible = true }.get(manager) as List<UUID>

    @Test
    fun `en direct, la file est la liste des chaines dans l'ordre des numeros`() = runBlocking<Unit> {
        val manager = queue(item(channels[1], BaseItemKind.TV_CHANNEL, "2"))

        manager.initializePlaybackQueue(options(channels[1]))

        ids(manager) shouldBe channels
        manager.hasPrevious() shouldBe true
        manager.hasNext() shouldBe true
        manager.zapKind shouldBe ZapKind.LIVE
    }

    @Test
    fun `en replay, la file est celle des programmes du jour, du plus tot au plus tard`() = runBlocking<Unit> {
        val manager = queue(item(programs[1], BaseItemKind.VIDEO))

        manager.initializePlaybackQueue(options(programs[1]))

        ids(manager) shouldBe programs
        manager.zapKind shouldBe ZapKind.REPLAY
    }

    @Test
    fun `au premier programme du jour, le precedent est le dernier de la veille`() = runBlocking<Unit> {
        val manager = queue(item(programs[0], BaseItemKind.VIDEO))

        manager.initializePlaybackQueue(options(programs[0]))

        ids(manager) shouldBe oldPrograms + programs
        manager.hasPrevious() shouldBe true
    }

    @Test
    fun `un film n'a ni chaine ni programme voisin`() = runBlocking<Unit> {
        val film = item(programs[0], BaseItemKind.MOVIE)
        val manager = queue(film)

        manager.initializePlaybackQueue(options(programs[0]))

        ids(manager) shouldBe listOf(programs[0])
        manager.zapKind shouldBe null
    }
}
