package org.jellyfin.mobile.utils

import android.app.Activity
import android.view.ViewGroup
import android.webkit.WebView
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.jellyfin.mobile.R
import org.junit.jupiter.api.Test

/** Fermeture d'un écran natif (lecteur, réglages) : la page reprend la télécommande et retrouve sa sélection. */
class TvWebViewFocusTest {
    private val webView = mockk<WebView>(relaxed = true)
    private val activity = mockk<Activity> {
        every { findViewById<WebView>(R.id.web_view) } returns webView
    }
    private val restore = "window.TvFocus?.restoreSelection()"

    @Test
    fun `a la fermeture la page reprend le focus puis retrouve sa selection`() {
        every { webView.parent } returns mockk<ViewGroup>()
        val restoreFocus = activity.blockWebViewFocus()
        verify(exactly = 0) { webView.evaluateJavascript(any(), any()) }

        restoreFocus()

        verifyOrder {
            webView.requestFocus()
            webView.evaluateJavascript(restore, null)
        }
    }

    @Test
    fun `page deja detruite, rien ne lui est demande`() {
        every { webView.parent } returns null

        activity.blockWebViewFocus()()

        verify(exactly = 0) { webView.evaluateJavascript(any(), any()) }
    }

    @Test
    fun `page recree pendant l'ecran natif, c'est la nouvelle qui reprend la telecommande`() {
        val recreated = mockk<WebView>(relaxed = true)
        every { recreated.parent } returns mockk<ViewGroup>()
        every { webView.parent } returns null
        val restoreFocus = activity.blockWebViewFocus()
        every { activity.findViewById<WebView>(R.id.web_view) } returns recreated

        restoreFocus()

        verify { recreated.requestFocus() }
    }
}
