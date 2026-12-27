package org.jellyfin.mobile.update

import androidx.appcompat.app.AppCompatActivity
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** La fenêtre de mise à jour ne s'empile pas sur elle-même. */
class OneUpdateDialogTest {
    private val activity = mockk<AppCompatActivity> {
        every { isFinishing } returns false
        every { supportFragmentManager.findFragmentById(any()) } returns null
    }
    private val release = TvUpdateChecker.Release("9.0.0", 9_000_000, "https://exemple.invalid/app.apk", 1, "")

    @BeforeEach
    fun setUp() {
        mockkStatic("org.jellyfin.mobile.update.TvUpdateDialogKt")
        every { showTvUpdateDialog(any(), any(), any(), any()) } just runs
    }

    @AfterEach
    fun tearDown() {
        runCatching { closeDialog() }
        unmockkAll()
    }

    private fun static(name: String) = TvUpdateChecker::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun closeDialog() = static("dialogOpen").setBoolean(null, false)

    private fun propose() {
        static("pendingRelease").set(null, release)
        TvUpdateChecker.resumePending(activity)
    }

    @Test
    fun `une deuxième proposition ne rouvre pas de fenêtre tant que la première est là`() {
        propose()
        propose()

        verify(exactly = 1) { showTvUpdateDialog(any(), any(), any(), any()) }
    }

    @Test
    fun `une fenêtre fermée peut être proposée de nouveau`() {
        propose()
        closeDialog()
        propose()

        verify(exactly = 2) { showTvUpdateDialog(any(), any(), any(), any()) }
    }
}
