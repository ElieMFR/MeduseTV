package org.jellyfin.mobile.webapp

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import org.jellyfin.mobile.data.entity.ServerEntity
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** Page qui ne répond pas, et Retour pendant le démarrage. */
class PageFailureTest {
    @AfterEach
    fun tearDown() = unmockkAll()

    private var errors = 0
    private var messages = 0

    private fun client(): JellyfinWebViewClient {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk { every { path } returns "" }
        val server = ServerEntity(1, "http://serveur:8096", 0)
        return object : JellyfinWebViewClient(mockk(), server, mockk(), mockk()) {
            override fun onConnectedToWebapp() = Unit
            override fun onRenderProcessGone() = Unit
            override fun onErrorReceived() {
                errors++
            }
            override fun onSecondaryPageFailed() {
                messages++
            }
        }
    }

    private fun JellyfinWebViewClient.fail(chemin: String, view: WebView) {
        val address = mockk<Uri> { every { path } returns chemin }
        val request = mockk<WebResourceRequest> {
            every { isForMainFrame } returns true
            every { url } returns address
        }
        val response = mockk<WebResourceResponse> { every { statusCode } returns 502 }
        onReceivedHttpError(view, request, response)
        onPageFinished(view, chemin)
    }

    private fun webView(history: Boolean) = mockk<WebView> {
        every { canGoBack() } returns history
        every { goBack() } just runs
    }

    @Test
    fun `la recherche muette ramène à la page précédente avec un message`() {
        val view = webView(history = true)

        client().fail("/XFusion/Search/UI", view)

        verify(exactly = 1) { view.goBack() }
        messages shouldBe 1
        errors shouldBe 0
    }

    @Test
    fun `le client web qui ne répond pas ouvre l'écran de connexion`() {
        val view = webView(history = true)

        client().fail("/web/", view)

        verify(exactly = 0) { view.goBack() }
        errors shouldBe 1
    }

    @Test
    fun `sans page précédente, l'écran de connexion s'ouvre`() {
        client().fail("/XFusion/Search/UI", webView(history = false))

        errors shouldBe 1
        messages shouldBe 0
    }

    @Test
    fun `la racine et le client web ne sont pas des pages secondaires, avec ou sans chemin de base`() {
        listOf("", "/", "/web/", "/web/index.html").forEach { isSecondaryPage(it, "") shouldBe false }
        listOf("/jellyfin/", "/jellyfin/web/index.html").forEach { isSecondaryPage(it, "/jellyfin") shouldBe false }
        isSecondaryPage("/jellyfin/XFusion/Search/UI", "/jellyfin") shouldBe true
    }

    @Test
    fun `Retour avant la fin du démarrage ramène au choix du serveur`() {
        val fragment = mockk<WebViewFragment>()
        every { fragment.onInterceptBackPressed() } answers { callOriginal() }
        every { fragment["leaveForServerSelection"]() } returns Unit

        fragment.onInterceptBackPressed() shouldBe true

        verify(exactly = 1) { fragment["leaveForServerSelection"]() }
    }
}
