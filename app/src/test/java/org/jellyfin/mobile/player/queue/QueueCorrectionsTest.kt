package org.jellyfin.mobile.player.queue

import android.net.Uri
import androidx.lifecycle.MutableLiveData
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verifyOrder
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
import org.jellyfin.sdk.model.api.BaseItemDto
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
import kotlin.time.Duration.Companion.minutes

/** Relances et changements : position en direct, débit après un refus, chaînes en boucle, attente annoncée. */
class QueueCorrectionsTest {
    private val ids = List(3) { UUID.randomUUID() }
    private val viewModel = mockk<PlayerViewModel>(relaxed = true)
    private val askedItems = mutableListOf<UUID>()
    private val askedBitrates = mutableListOf<Int?>()
    private val askedPositions = mutableListOf<Duration?>()
    private var failing = false
    private var current: RemoteJellyfinMediaSource? = null

    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    private fun source(kind: BaseItemKind, id: UUID, bitrate: Int? = null) =
        mockk<RemoteJellyfinMediaSource>(relaxed = true).also {
            val item = mockk<BaseItemDto>(relaxed = true) { every { type } returns kind }
            every { it.item } returns item
            every { it.itemId } returns id
            every { it.playMethod } returns PlayMethod.DIRECT_PLAY
            every { it.sourceInfo.protocol } returns MediaProtocol.FILE
            every { it.sourceInfo.bitrate } returns 8_000_000
            every { it.maxStreamingBitrate } returns bitrate
        }

    private fun queue(kind: BaseItemKind, index: Int = 0): QueueManager {
        mockkStatic("org.jellyfin.sdk.api.client.extensions.ApiClientExtensionsKt")
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        val apiClient = mockk<ApiClient>()
        every { apiClient.videosApi } returns mockk(relaxed = true)
        every { apiClient.deviceInfo } returns mockk(relaxed = true)
        val resolver = mockk<MediaSourceResolver>()
        coEvery {
            resolver.resolveMediaSource(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            askedItems += firstArg<UUID>()
            askedBitrates += arg<Int?>(3)
            askedPositions += arg<Duration?>(4)
            if (failing) {
                Result.failure(PlayerException.NetworkFailure())
            } else {
                Result.success(source(kind, firstArg(), arg<Int?>(3)))
            }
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
        current = source(kind, ids[index])
        val manager = QueueManager(viewModel)
        manager.serverRetryDelayMs = 1
        val live = mockk<MutableLiveData<JellyfinMediaSource>>(relaxed = true)
        every { live.value } answers { current }
        every { live.value = any() } answers { current = firstArg() }
        set(manager, "_currentMediaSource", live)
        set(manager, "currentQueue", ids)
        set(manager, "currentQueueIndex", index)
        if (kind == BaseItemKind.TV_CHANNEL) set(manager, "zapKind", ZapKind.LIVE)
        every { viewModel.getStateAndPause() } returns PlayState(true, 3.minutes)
        return manager
    }

    private fun set(target: Any, name: String, value: Any) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)

    @Test
    fun `en direct, changer de qualité ne redemande pas l'ancienne position`() = runBlocking<Unit> {
        queue(BaseItemKind.TV_CHANNEL).changeBitrate(3_000_000)

        askedPositions shouldBe listOf(null)
    }

    @Test
    fun `dans un film, changer de qualité garde la position`() = runBlocking<Unit> {
        queue(BaseItemKind.MOVIE).changeBitrate(3_000_000)

        askedPositions shouldBe listOf(3.minutes)
    }

    @Test
    fun `le débit abaissé après un refus ne passe pas à la vidéo suivante`() = runBlocking<Unit> {
        val manager = queue(BaseItemKind.EPISODE)

        manager.restartPlaybackWithFallback(1.minutes, videoDecoderFailed = true)
        manager.next()

        askedBitrates shouldBe listOf(8_000_000, null)
    }

    @Test
    fun `un débit choisi après ce refus reste pour la vidéo suivante`() = runBlocking<Unit> {
        val manager = queue(BaseItemKind.EPISODE)

        manager.restartPlaybackWithFallback(1.minutes, videoDecoderFailed = true)
        manager.changeBitrate(3_000_000)
        manager.next()

        askedBitrates shouldBe listOf(8_000_000, 3_000_000, 3_000_000)
    }

    @Test
    fun `avant la première chaîne vient la dernière`() = runBlocking<Unit> {
        val manager = queue(BaseItemKind.TV_CHANNEL, index = 0)

        manager.hasPrevious() shouldBe true
        manager.previous()

        askedItems shouldBe listOf(ids[2])
    }

    @Test
    fun `après la dernière chaîne vient la première`() = runBlocking<Unit> {
        val manager = queue(BaseItemKind.TV_CHANNEL, index = 2)

        manager.hasNext() shouldBe true
        manager.next()

        askedItems shouldBe listOf(ids[0])
    }

    @Test
    fun `les épisodes ne bouclent pas`() {
        queue(BaseItemKind.EPISODE, index = 0).hasPrevious() shouldBe false
    }

    @Test
    fun `un changement de chaîne sans serveur s'affiche, nouvel essai compris`() = runBlocking<Unit> {
        val manager = queue(BaseItemKind.TV_CHANNEL)
        failing = true

        manager.next()

        verifyOrder {
            viewModel.onSwitching(true)
            viewModel.onSwitchRetry()
            viewModel.onSwitching(false)
        }
    }
}
