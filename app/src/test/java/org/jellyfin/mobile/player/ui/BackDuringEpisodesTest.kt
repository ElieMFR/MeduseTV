package org.jellyfin.mobile.player.ui

import androidx.media3.ui.PlayerView
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Job
import org.jellyfin.mobile.databinding.FragmentPlayerBinding
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** Retour pendant que la liste des épisodes ou des chaînes se charge. */
class BackDuringEpisodesTest {
    @AfterEach
    fun tearDown() = unmockkAll()

    @Test
    fun `Retour annule la liste en cours de chargement et les commandes se masquent de nouveau`() {
        val fragment = mockk<PlayerFragment>()
        val loading = Job()
        fun set(name: String, value: Any) =
            PlayerFragment::class.java.getDeclaredField(name).apply { isAccessible = true }.set(fragment, value)
        set("_playerBinding", mockk<FragmentPlayerBinding>())
        set("episodesJob", loading)
        every { fragment getProperty "playerView" } returns mockk<PlayerView>(relaxed = true)
        every { fragment.suppressControllerAutoHide(any()) } just runs
        every { fragment.onInterceptBackPressed() } answers { callOriginal() }

        fragment.onInterceptBackPressed()

        loading.isCancelled shouldBe true
        verify(exactly = 1) { fragment.suppressControllerAutoHide(false) }
    }
}
