package org.jellyfin.mobile.utils

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Nom sous lequel l'appli s'annonce au serveur : celui de l'appli, sans accent car il voyage dans les en-têtes. */
class ClientNameTest {
    @Test
    fun `l'appli s'annonce sous son nom, lisible dans un en-tete HTTP`() {
        Constants.APP_INFO_NAME shouldBe "Meduse TV"
        Constants.APP_INFO_NAME.all { it.code in 32..126 } shouldBe true
    }
}
