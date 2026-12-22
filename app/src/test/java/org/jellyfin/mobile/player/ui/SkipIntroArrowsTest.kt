package org.jellyfin.mobile.player.ui

import android.view.KeyEvent
import android.widget.Button
import androidx.media3.ui.PlayerView
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jellyfin.mobile.databinding.ExoPlayerControlViewBinding
import org.jellyfin.mobile.databinding.FragmentPlayerBinding
import org.jellyfin.mobile.player.PlayerViewModel
import org.junit.jupiter.api.Test

// Pendant « Passer l'intro », Gauche et Droite ne faisaient qu'afficher les commandes, sans avancer
class SkipIntroArrowsTest {
    private val viewModel = mockk<PlayerViewModel>(relaxed = true) {
        every { playerOrNull?.isCurrentMediaItemSeekable } returns true
    }
    private val skipButton = mockk<Button>(relaxed = true)
    private val nextUp = mockk<android.widget.LinearLayout>(relaxed = true)
    private val view = mockk<PlayerView>(relaxed = true) {
        every { isControllerFullyVisible } returns false
    }
    // Un fragment sans son constructeur Android : seuls les champs lus par les touches sont remplis
    private val fragment = emptyFragment().also { fragment ->
        val binding = mockk<FragmentPlayerBinding>()
        set(binding, "playerView", view)
        set(binding, "skipSegmentButton", skipButton)
        set(binding, "nextUpCard", nextUp)
        set(fragment, "_playerBinding", binding)
        set(fragment, "_playerControlsBinding", mockk<ExoPlayerControlViewBinding>())
        set(fragment, "viewModel\$delegate", lazyOf(viewModel))
    }

    private fun emptyFragment(): PlayerFragment {
        val type = Class.forName("sun.misc.Unsafe")
        val unsafe = type.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val allocate = type.getMethod("allocateInstance", Class::class.java)
        return allocate.invoke(unsafe, PlayerFragment::class.java) as PlayerFragment
    }

    private fun set(target: Any, name: String, value: Any) {
        var type: Class<in Any> = target.javaClass
        while (type.declaredFields.none { it.name == name }) type = type.superclass
        type.getDeclaredField(name).apply { isAccessible = true }.set(target, value)
    }

    private fun press(code: Int) = fragment.onRemoteKey(
        mockk<KeyEvent> {
            every { keyCode } returns code
            every { action } returns KeyEvent.ACTION_DOWN
            every { repeatCount } returns 0
        },
    )

    @Test
    fun `le bouton Passer sélectionné, Gauche et Droite avancent quand même`() {
        every { skipButton.hasFocus() } returns true

        press(KeyEvent.KEYCODE_DPAD_RIGHT) shouldBe true
        press(KeyEvent.KEYCODE_DPAD_LEFT) shouldBe true

        verify(exactly = 1) { viewModel.fastForward() }
        verify(exactly = 1) { viewModel.rewind() }
    }

    @Test
    fun `OK, Haut et Bas restent au bouton Passer`() {
        every { skipButton.hasFocus() } returns true

        press(KeyEvent.KEYCODE_DPAD_CENTER) shouldBe false
        press(KeyEvent.KEYCODE_DPAD_UP) shouldBe false
        press(KeyEvent.KEYCODE_DPAD_DOWN) shouldBe false
    }

    @Test
    fun `sur la carte de l'épisode suivant, Gauche et Droite restent à la carte`() {
        every { nextUp.hasFocus() } returns true

        press(KeyEvent.KEYCODE_DPAD_RIGHT) shouldBe false
    }
}
