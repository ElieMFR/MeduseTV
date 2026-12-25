package org.jellyfin.mobile.player

import androidx.lifecycle.viewModelScope
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** Lecteur recréé après un changement de décodeur : l'envoi précédent de la position doit s'arrêter. */
class ProgressUpdatesTest {
    private val viewModel = mockk<PlayerViewModel>()

    @AfterEach
    fun tearDown() = unmockkAll()

    private fun restart(starter: String, field: String) {
        mockkStatic("androidx.lifecycle.ViewModelKt")
        every { viewModel.viewModelScope } returns CoroutineScope(Job().apply { cancel() })
        every { viewModel.mediaSourceOrNull } returns null
        every { viewModel invoke starter withArguments emptyList<Any>() } answers { callOriginal() }
        val previous = mockk<Job>(relaxed = true)
        PlayerViewModel::class.java.getDeclaredField(field).apply { isAccessible = true }.set(viewModel, previous)

        PlayerViewModel::class.java.getDeclaredMethod(starter).apply { isAccessible = true }.invoke(viewModel)

        verify(exactly = 1) { previous.cancel(any()) }
    }

    @Test
    fun `l'envoi précédent de la position est arrêté`() = restart("startProgressUpdates", "progressUpdateJob")

    @Test
    fun `le suivi précédent des chapitres est arrêté`() = restart("startChapterMarkingUpdates", "chapterMarkingUpdateJob")
}
