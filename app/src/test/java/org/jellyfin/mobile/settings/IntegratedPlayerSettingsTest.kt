package org.jellyfin.mobile.settings

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Réglages du lecteur intégré : ils servent aussi aux vidéos 4K ouvertes depuis le lecteur web. */
class IntegratedPlayerSettingsTest {
    @Test
    fun `lecteur web avec les videos 4K dans le lecteur integre`() {
        usesIntegratedPlayer(VideoPlayerType.WEB_PLAYER, integratedForUltraHd = true) shouldBe true
    }

    @Test
    fun `lecteur web sans cette option`() {
        usesIntegratedPlayer(VideoPlayerType.WEB_PLAYER, integratedForUltraHd = false) shouldBe false
    }

    @Test
    fun `lecteur integre et lecteur externe`() {
        usesIntegratedPlayer(VideoPlayerType.EXO_PLAYER, integratedForUltraHd = false) shouldBe true
        usesIntegratedPlayer(VideoPlayerType.EXTERNAL_PLAYER, integratedForUltraHd = true) shouldBe false
    }
}
