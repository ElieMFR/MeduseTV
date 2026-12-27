package org.jellyfin.mobile.setup

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.sdk.discovery.RecommendedServerInfo
import org.jellyfin.sdk.discovery.RecommendedServerInfoScore
import org.junit.jupiter.api.Test

class PickServerTest {
    private fun server(url: String, rating: RecommendedServerInfoScore) = mockk<RecommendedServerInfo> {
        every { address } returns url
        every { score } returns rating
    }

    private val http = server("http://tv.example", RecommendedServerInfoScore.GREAT)
    private val https = server("https://tv.example", RecommendedServerInfoScore.GOOD)

    @Test
    fun `sans schéma saisi, l'adresse chiffrée passe devant une adresse simple mieux notée`() {
        pickServer("tv.example", listOf(http, https)) shouldBe https
    }

    @Test
    fun `l'adresse simple reste prise quand elle répond seule`() {
        pickServer("tv.example", listOf(http)) shouldBe http
    }

    @Test
    fun `http saisi à la main est respecté`() {
        pickServer("http://tv.example", listOf(http, https)) shouldBe http
    }

    @Test
    fun `aucun serveur utilisable`() {
        pickServer("tv.example", emptyList()) shouldBe null
    }
}
