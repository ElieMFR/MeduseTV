package org.jellyfin.mobile.player

import androidx.media3.common.C
import io.kotest.matchers.shouldBe
import org.jellyfin.mobile.utils.Constants
import org.junit.jupiter.api.Test

private const val MO = 1024L * 1024

/** Les réglages « Large » et « Très large » étaient arrêtés par la mémoire par défaut de Media3 */
class NetworkBufferTest {
    private fun tampon(reglage: String, memoire: Long) = targetBufferBytes(reglage, memoire)

    @Test
    fun `avec assez de memoire, chaque reglage a sa valeur`() {
        tampon(Constants.NETWORK_BUFFER_LARGE, 1024 * MO) shouldBe (192 * MO).toInt()
        tampon(Constants.NETWORK_BUFFER_EXTRA_LARGE, 1024 * MO) shouldBe (256 * MO).toInt()
    }

    @Test
    fun `jamais plus de la moitie de la memoire de l'appli`() {
        tampon(Constants.NETWORK_BUFFER_EXTRA_LARGE, 384 * MO) shouldBe (192 * MO).toInt()
        tampon(Constants.NETWORK_BUFFER_LARGE, Long.MAX_VALUE) shouldBe (192 * MO).toInt()
    }

    @Test
    fun `peu de memoire, Media3 garde son reglage au lieu d'un tampon plus petit`() {
        tampon(Constants.NETWORK_BUFFER_LARGE, 256 * MO) shouldBe C.LENGTH_UNSET
        tampon(Constants.NETWORK_BUFFER_EXTRA_LARGE, 192 * MO) shouldBe C.LENGTH_UNSET
    }

    @Test
    fun `le reglage automatique ne change pas`() {
        tampon(Constants.NETWORK_BUFFER_AUTO, 1024 * MO) shouldBe C.LENGTH_UNSET
    }
}
