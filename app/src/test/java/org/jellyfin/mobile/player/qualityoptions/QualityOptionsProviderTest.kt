package org.jellyfin.mobile.player.qualityoptions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class QualityOptionsProviderTest {
    private fun heights(width: Int?, height: Int?) =
        QualityOptionsProvider().getApplicableQualityOptions(width, height).map { it.maxHeight }

    @Test
    fun `un ancien choix absent du menu est oublié`() {
        assertEquals(true, QualityOptionsProvider().isOffered(4_000_000))
        assertEquals(false, QualityOptionsProvider().isOffered(20_000_000))
        assertEquals(false, QualityOptionsProvider().isOffered(0))
    }

    @Test
    fun `un choix par taille d'image, Automatique en premier`() {
        assertEquals(listOf(0, 2160, 1080, 720, 480), heights(3840, 1600))
        assertEquals(listOf(0, 1080, 720, 480), heights(1920, 800))
        assertEquals(listOf(0, 1080, 720, 480), heights(1440, 1080))
        assertEquals(listOf(0, 720, 480), heights(1280, 720))
        assertEquals(listOf(0, 480), heights(640, 360))
        assertEquals(listOf(0, 2160, 1080, 720, 480), heights(null, null))
    }
}
