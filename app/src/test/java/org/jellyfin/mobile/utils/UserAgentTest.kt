package org.jellyfin.mobile.utils

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/**
 * Identité envoyée au client web : avec « Version/4.0 », jellyfin-web croit la version du navigateur égale à 4
 * et demande au serveur de reconvertir les vidéos HEVC.
 */
class UserAgentTest {
    private val prefix = "Mozilla/5.0 (Linux; Android 10; Freebox Pop; wv) AppleWebKit/537.36 (KHTML, like Gecko)"

    @Test
    fun `ni Mobile ni Version dans l'identite du navigateur`() {
        tvUserAgent("$prefix Version/4.0 Chrome/141.0.7390.122 Mobile Safari/537.36") shouldBe
            "$prefix Chrome/141.0.7390.122 Safari/537.36"
    }

    @Test
    fun `une identite sans ces jetons reste intacte`() {
        tvUserAgent("$prefix Chrome/141.0.0.0 Safari/537.36") shouldBe "$prefix Chrome/141.0.0.0 Safari/537.36"
    }
}
