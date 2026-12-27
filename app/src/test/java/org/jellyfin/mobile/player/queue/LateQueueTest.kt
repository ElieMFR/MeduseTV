package org.jellyfin.mobile.player.queue

import android.net.Uri
import android.util.Log
import androidx.lifecycle.MutableLiveData
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.MediaSourceResolver
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.api.operations.LiveTvApi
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
import timber.log.Timber
import java.util.UUID

/** La liste des chaînes arrive après la vidéo : un serveur lent à la donner ne retarde pas le lancement. */
class LateQueueTest {
    private val channels = List(3) { UUID.randomUUID() }
    private val film = UUID.randomUUID()
    private val events = mutableListOf<String>()
    private val viewModel = mockk<PlayerViewModel>(relaxed = true)

    @AfterEach
    fun tearDown() {
        Timber.uprootAll()
        stopKoin()
        unmockkAll()
    }

    private fun item(uuid: UUID, kind: BaseItemKind, number: String? = null) =
        mockk<BaseItemDto>(relaxed = true).also {
            every { it.id } returns uuid
            every { it.type } returns kind
            every { it.channelNumber } returns number
            every { it.seriesId } returns null
            every { it.channelId } returns null
        }

    private fun source(played: BaseItemDto) = mockk<RemoteJellyfinMediaSource>(relaxed = true).also {
        every { it.item } returns played
        every { it.itemId } returns played.id
        every { it.playMethod } returns PlayMethod.DIRECT_PLAY
        every { it.sourceInfo.protocol } returns MediaProtocol.FILE
    }

    private fun channelList() = mockk<Response<BaseItemDtoQueryResult>> {
        every { content } returns mockk {
            every { items } returns channels.mapIndexed { index, uuid ->
                item(uuid, BaseItemKind.TV_CHANNEL, "${index + 1}")
            }
        }
    }

    /** @param channelAnswer ce que fait le serveur quand on lui demande les chaînes */
    private fun queue(channelAnswer: suspend () -> Unit = {}): QueueManager {
        mockkStatic("org.jellyfin.sdk.api.client.extensions.ApiClientExtensionsKt")
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)

        val apiClient = mockk<ApiClient>()
        every { apiClient.videosApi } returns mockk(relaxed = true)
        every { apiClient.deviceInfo } returns mockk(relaxed = true)
        val liveTvApi = mockk<LiveTvApi>()
        coEvery { liveTvApi.getLiveTvChannels(addCurrentProgram = true) } coAnswers {
            events += "liste"
            channelAnswer()
            channelList()
        }
        every { apiClient.liveTvApi } returns liveTvApi

        val channelSource = source(item(channels[1], BaseItemKind.TV_CHANNEL, "2"))
        val filmSource = source(item(film, BaseItemKind.MOVIE))
        val resolver = mockk<MediaSourceResolver>()
        coEvery {
            resolver.resolveMediaSource(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            Result.success(if (firstArg<UUID>() == film) filmSource else channelSource)
        }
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
        every { viewModel.load(any(), any(), any()) } answers { events += "vidéo" }
        val manager = QueueManager(viewModel)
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
    fun `la vidéo est chargée avant que la liste des chaînes soit demandée`() = runBlocking<Unit> {
        val manager = queue()

        manager.initializePlaybackQueue(options(channels[1]))

        events shouldBe listOf("vidéo", "liste")
        ids(manager) shouldBe channels
        // Les boutons précédent, suivant et liste sont redessinés
        verify(exactly = 1) { viewModel.onQueueCompleted() }
    }

    @Test
    fun `une liste arrivée après un changement de vidéo est ignorée`() = runBlocking<Unit> {
        val asked = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        val manager = queue {
            asked.complete(Unit)
            answer.await()
        }

        val channel = launch { manager.initializePlaybackQueue(options(channels[1])) }
        asked.await()
        manager.initializePlaybackQueue(options(film))
        answer.complete(Unit)
        channel.join()

        ids(manager) shouldBe listOf(film)
        manager.zapKind shouldBe null
    }

    @Test
    fun `une liste arrivée après plus de 5 secondes active quand même les boutons`() = runBlocking<Unit> {
        val manager = queue { delay(5_500) }

        manager.initializePlaybackQueue(options(channels[1]))

        ids(manager) shouldBe channels
        verify(exactly = 1) { viewModel.onQueueCompleted() }
    }

    @Test
    fun `une liste qui n'arrive pas à temps est notée au journal`() = runBlocking<Unit> {
        val warnings = mutableListOf<Int>()
        Timber.plant(
            object : Timber.Tree() {
                override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                    warnings += priority
                }
            },
        )
        val manager = queue { awaitCancellation() }
        manager.queueTimeoutMs = 10

        manager.initializePlaybackQueue(options(channels[1]))

        warnings shouldContain Log.WARN
    }
}
