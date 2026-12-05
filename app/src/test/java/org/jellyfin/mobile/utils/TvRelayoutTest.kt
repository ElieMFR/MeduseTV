package org.jellyfin.mobile.utils

import android.view.View
import android.view.ViewGroup
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Test

/** Écran natif ouvert après une vidéo : la mise en page est redemandée depuis le haut de la fenêtre. */
class TvRelayoutTest {
    private val root = mockk<ViewGroup>(relaxed = true) {
        every { parent } returns mockk()
    }
    private val container = mockk<ViewGroup>(relaxed = true)
    private val screen = mockk<View>(relaxed = true)

    @Test
    fun `toute la chaine est marquee puis la demande part du sommet`() {
        every { screen.parent } returns container
        every { container.parent } returns root

        screen.relayoutFromRoot()

        verifyOrder {
            screen.forceLayout()
            container.forceLayout()
            root.forceLayout()
            root.requestLayout()
        }
        verify(exactly = 0) {
            screen.requestLayout()
            container.requestLayout()
        }
    }
}
