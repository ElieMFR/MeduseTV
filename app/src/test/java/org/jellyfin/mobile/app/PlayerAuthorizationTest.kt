package org.jellyfin.mobile.app

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.jellyfin.sdk.api.client.ApiClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

/** Le jeton ne part qu'à l'adresse exacte du serveur : protocole, nom et port. */
class PlayerAuthorizationTest {
    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    private fun uri(protocol: String, name: String, explicitPort: Int = -1) = mockk<Uri> {
        every { scheme } returns protocol
        every { host } returns name
        every { port } returns explicitPort
        every { authority } returns if (explicitPort == -1) name else "$name:$explicitPort"
    }

    private fun isSigned(request: Uri): Boolean {
        mockkStatic(Uri::class)
        every { Uri.parse("https://serveur.invalid") } returns uri("https", "serveur.invalid")
        val apiClient = mockk<ApiClient>(relaxed = true)
        every { apiClient.baseUrl } returns "https://serveur.invalid"
        every { apiClient.accessToken } returns "jeton"
        val context = mockk<Context>(relaxed = true)
        val koin = startKoin {
            modules(
                applicationModule,
                module {
                    single<Context> { context }
                    single<ApiClient> { apiClient }
                },
            )
        }.koin
        val factory = koin.get<DataSource.Factory>() as ResolvingDataSource.Factory
        val resolver = ResolvingDataSource.Factory::class.java.getDeclaredField("resolver")
            .apply { isAccessible = true }
            .get(factory) as ResolvingDataSource.Resolver
        val resolved = resolver.resolveDataSpec(DataSpec.Builder().setUri(request).build())
        return "Authorization" in resolved.httpRequestHeaders
    }

    @Test
    fun `le serveur reçoit le jeton`() {
        isSigned(uri("https", "serveur.invalid")) shouldBe true
    }

    @Test
    fun `le même nom sans chiffrement ne le reçoit pas`() {
        isSigned(uri("http", "serveur.invalid")) shouldBe false
    }

    @Test
    fun `un autre port ne le reçoit pas`() {
        isSigned(uri("https", "serveur.invalid", 8443)) shouldBe false
    }
}
