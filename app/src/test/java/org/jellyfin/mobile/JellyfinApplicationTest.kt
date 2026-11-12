package org.jellyfin.mobile

import android.net.http.HttpResponseCache
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.io.IOException

/**
 * Le cache disque des images est facultatif : si `HttpResponseCache.install` échoue (stockage plein ou illisible),
 * l'appli doit démarrer quand même au lieu de planter à chaque lancement.
 */
class JellyfinApplicationTest {
    private val directory = File("tv-images")

    @BeforeEach
    fun setUp() {
        // Dans les tests unitaires les classes Android sont des coquilles vides : HttpResponseCache doit être simulé
        mockkStatic(HttpResponseCache::class)
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(HttpResponseCache::class)
    }

    @Test
    fun `un stockage plein ou illisible ne fait pas planter le demarrage`() {
        every { HttpResponseCache.install(any(), any()) } throws IOException("stockage plein")

        installTvImageCache(directory, 1024L)
    }

    @Test
    fun `le cache est installe avec le dossier et la taille demandes`() {
        every { HttpResponseCache.install(any(), any()) } returns mockk()

        installTvImageCache(directory, 1024L)

        verify(exactly = 1) { HttpResponseCache.install(directory, 1024L) }
    }
}
