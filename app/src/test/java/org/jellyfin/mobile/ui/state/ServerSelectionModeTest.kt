package org.jellyfin.mobile.ui.state

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Touche Retour de l'écran de connexion : la liste « Choisir un serveur » revient à l'adresse, l'adresse laisse faire l'activité. */
class ServerSelectionModeTest {
    @Test
    fun `retour depuis la liste des serveurs, on revient a l'ecran d'adresse`() {
        ServerSelectionMode.AUTO_DISCOVERY.modeAfterBack() shouldBe ServerSelectionMode.ADDRESS
    }

    @Test
    fun `retour depuis l'ecran d'adresse, rien n'est intercepte`() {
        ServerSelectionMode.ADDRESS.modeAfterBack() shouldBe null
    }
}
