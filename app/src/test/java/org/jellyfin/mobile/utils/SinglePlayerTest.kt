package org.jellyfin.mobile.utils

import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.jellyfin.mobile.player.ui.PlayerFragment
import org.jellyfin.mobile.utils.extensions.addSingleFragment
import org.jellyfin.mobile.webapp.WebViewFragment
import org.junit.jupiter.api.Test

class SinglePlayerTest {
    private val transaction = mockk<FragmentTransaction>(relaxed = true)
    private val manager = mockk<FragmentManager>(relaxed = true) {
        every { beginTransaction() } returns transaction
    }

    @Test
    fun `une nouvelle vidéo ferme le lecteur en cours avant d'ouvrir le sien`() {
        every { manager.findFragmentById(any()) } returns mockk<PlayerFragment>()

        manager.addSingleFragment<PlayerFragment>()

        verifyOrder {
            manager.executePendingTransactions()
            manager.popBackStackImmediate()
            transaction.commit()
        }
    }

    @Test
    fun `sans lecteur en cours, rien n'est fermé`() {
        every { manager.findFragmentById(any()) } returns mockk<WebViewFragment>()

        manager.addSingleFragment<PlayerFragment>()

        verify(exactly = 0) { manager.popBackStackImmediate() }
        verify(exactly = 1) { transaction.commit() }
    }
}
