package org.jellyfin.mobile.update

import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.lifecycle.lifecycleScope
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Job
import org.jellyfin.mobile.R
import org.jellyfin.mobile.player.ui.PlayerFragment
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Proposition automatique pendant une vidéo, et recherche demandée deux fois de suite. */
class TvUpdateProposalTest {
    private val activity = mockk<AppCompatActivity> { every { isFinishing } returns false }
    private val release = TvUpdateChecker.Release("9.0.0", 9_000_000, "https://exemple.invalid/app.apk", 1, "")

    @BeforeEach
    fun setUp() {
        mockkStatic("org.jellyfin.mobile.update.TvUpdateDialogKt")
        every { showTvUpdateDialog(any(), any(), any(), any()) } just runs
    }

    @AfterEach
    fun tearDown() {
        listOf("dialogOpen", "checking", "checkingByUser").forEach { name ->
            runCatching { static(name).setBoolean(null, false) }
        }
        unmockkAll()
    }

    private fun static(name: String) = TvUpdateChecker::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun onScreen(fragment: Fragment) {
        every { activity.supportFragmentManager.findFragmentById(R.id.fragment_container) } returns fragment
    }

    @Test
    fun `la proposition automatique ne s'ouvre pas sur une vidéo`() {
        onScreen(mockk<PlayerFragment>())

        TvUpdateChecker(activity).offer(release, userInitiated = false)

        verify(exactly = 0) { showTvUpdateDialog(any(), any(), any(), any()) }
    }

    @Test
    fun `la recherche demandée reste affichée, vidéo ou non`() {
        onScreen(mockk<PlayerFragment>())

        TvUpdateChecker(activity).offer(release, userInitiated = true)

        verify(exactly = 1) { showTvUpdateDialog(any(), any(), any(), any()) }
    }

    @Test
    fun `hors vidéo, la proposition automatique s'ouvre`() {
        onScreen(mockk<Fragment>())

        TvUpdateChecker(activity).offer(release, userInitiated = false)

        verify(exactly = 1) { showTvUpdateDialog(any(), any(), any(), any()) }
    }

    @Test
    fun `un second appui est ignoré tant que la recherche tourne`() {
        mockkStatic(Toast::class)
        every { Toast.makeText(any(), any<Int>(), any()) } returns mockk(relaxed = true)
        mockkStatic("androidx.lifecycle.LifecycleOwnerKt")
        // Portée annulée : la recherche lancée ne se termine jamais
        val scope = mockk<LifecycleCoroutineScope> { every { coroutineContext } returns Job().apply { cancel() } }
        every { activity.lifecycleScope } returns scope

        TvUpdateChecker(activity).check(userInitiated = true)
        TvUpdateChecker(activity).check(userInitiated = true)

        verify(exactly = 1) { activity.lifecycleScope }
        verify(exactly = 1) { Toast.makeText(activity, R.string.tv_update_checking, any()) }
    }
}
