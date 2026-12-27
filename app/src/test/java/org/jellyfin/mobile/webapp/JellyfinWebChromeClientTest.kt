package org.jellyfin.mobile.webapp

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebView
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Une box TV n'a pas toujours de navigateur : sans application pour ouvrir un lien externe, `startActivity` lève
 * `ActivityNotFoundException`. Le lien doit alors être ignoré, pas faire planter l'appli.
 */
class JellyfinWebChromeClientTest {
    private val client = JellyfinWebChromeClient()

    @BeforeEach
    fun setUp() {
        // Dans les tests unitaires les classes Android sont des coquilles vides : Uri.parse doit être simulé
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk<Uri>()
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
    }

    @Test
    fun `sans application pour ouvrir le lien, rien ne plante`() {
        val context = mockk<Context>()
        every { context.startActivity(any()) } throws ActivityNotFoundException("aucun navigateur")

        client.openExternalUrl(context, "https://exemple.org/") shouldBe true
    }

    @Test
    fun `avec une application pour ouvrir le lien, elle est lancee`() {
        val context = mockk<Context>(relaxed = true)

        client.openExternalUrl(context, "https://exemple.org/") shouldBe true
        verify(exactly = 1) { context.startActivity(any()) }
    }

    @Test
    fun `la page qui demande un fichier recoit aucun fichier`() {
        val reponse = mockk<ValueCallback<Array<Uri>>>(relaxed = true)

        client.onShowFileChooser(mockk(), reponse, null) shouldBe true
        verify(exactly = 1) { reponse.onReceiveValue(null) }
    }

    @Test
    fun `une page vide n'ouvre rien`() {
        // Sans « relaxed » : le moindre appel au contexte ferait échouer le test
        val context = mockk<Context>()

        client.openExternalUrl(context, "about:blank") shouldBe false
    }

    @Test
    fun `une fenetre ouverte par un lien est detruite, pas gardee en memoire`() {
        val window = mockk<WebView>(relaxed = true)

        client.releaseWindow(window) { it.run() }

        verify(exactly = 1) { window.stopLoading() }
        verify(exactly = 1) { window.destroy() }
    }

    @Test
    fun `la destruction est reportee, pas faite dans le rappel du WebView`() {
        val window = mockk<WebView>(relaxed = true)
        val file = mutableListOf<Runnable>()

        client.releaseWindow(window) { file += it }

        verify(exactly = 0) { window.destroy() }
        file.single().run()
        verify(exactly = 1) { window.destroy() }
    }

    @Test
    fun `la sauvegarde Android reste coupee, elle emporterait les jetons de connexion`() {
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()

        manifest.contains("android:allowBackup=\"false\"") shouldBe true
    }
}
