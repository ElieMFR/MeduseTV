package org.jellyfin.mobile.player

import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Notification du lecteur intégré. Elle voyage jusqu'au service dans un message d'Android limité en taille :
 * avec la vignette d'un épisode, ce message était refusé et l'appli tuée (Android 8).
 */
class PlayerNotificationTest {
    private val source =
        File("src/main/java/org/jellyfin/mobile/player/interaction/PlayerNotificationHelper.kt").readText()

    @Test
    fun `la notification ne porte aucune image`() {
        source shouldNotContain "setLargeIcon"
        source shouldNotContain "Bitmap"
    }

    @Test
    fun `un lecteur libere avant l'envoi ne demarre pas le service`() {
        source shouldContain "launch(Dispatchers.Main)"
        source shouldContain "if (viewModel.playerOrNull !== player) return@launch"
    }
}
