package org.jellyfin.mobile.player

import androidx.lifecycle.viewModelScope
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
import org.jellyfin.mobile.player.queue.QueueManager
import org.jellyfin.mobile.player.queue.ZapKind
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** « Précédent » en direct ou en replay, quand l'élément précédent ne se charge pas. */
class SkipToPreviousTest {
    private val player = mockk<ExoPlayer>(relaxed = true)
    private val viewModel = mockk<PlayerViewModel>()

    @AfterEach
    fun tearDown() = unmockkAll()

    private fun failToZapBack(position: Long) {
        mockkStatic("androidx.lifecycle.ViewModelKt")
        every { viewModel.viewModelScope } returns CoroutineScope(Dispatchers.Unconfined)
        val queueManager = mockk<QueueManager>()
        every { queueManager.zapKind } returns ZapKind.LIVE
        every { queueManager.hasPrevious() } returns true
        coEvery { queueManager.previous() } returns false
        // Le champ sert à la méthode, le getter à sa coroutine
        PlayerViewModel::class.java.getDeclaredField("queueManager").apply { isAccessible = true }
            .set(viewModel, queueManager)
        every { viewModel.queueManager } returns queueManager
        every { player.currentPosition } returns position
        every { viewModel.playerOrNull } returns player
        every { viewModel.mediaSourceOrNull } returns null
        every { viewModel.pause() } just runs
        every { viewModel.play() } just runs
        every { viewModel.skipToPrevious() } answers { callOriginal() }

        viewModel.skipToPrevious()
    }

    @Test
    fun `un changement de chaîne raté reprend où on était`() {
        failToZapBack(position = 600_000)

        verify(exactly = 0) { player.seekTo(any<Long>()) }
        verify(exactly = 1) { viewModel.play() }
    }

    @Test
    fun `au tout début, un précédent raté revient au début`() {
        failToZapBack(position = 2_000)

        verify(exactly = 1) { player.seekTo(0L) }
        verify(exactly = 1) { viewModel.play() }
    }
}
