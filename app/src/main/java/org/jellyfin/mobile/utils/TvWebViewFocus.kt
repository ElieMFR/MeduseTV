package org.jellyfin.mobile.utils

import android.app.Activity
import android.view.ViewGroup
import android.webkit.WebView
import org.jellyfin.mobile.R

/**
 * TV build: native screens (player, settings) are shown over the WebView, which stays in the
 * window. Android gives the remote focus back to it whenever the focused view goes away (e.g.
 * the player controls hide), and it then swallows the keys. Keep it out of reach while such a
 * screen is shown; the returned function gives it back.
 */
fun Activity.blockWebViewFocus(): () -> Unit {
    val webView = findViewById<WebView>(R.id.web_view) ?: return {}
    webView.isFocusable = false
    webView.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    return restore@{
        // La page peut avoir été recréée entre-temps (moteur web arrêté) : c'est la vue actuelle qui reprend
        val webView = findViewById<WebView>(R.id.web_view) ?: return@restore
        // WebView déjà détaché et détruit (changement de serveur pendant l'écran natif) : rien à rendre
        if (webView.parent != null) {
            webView.isFocusable = true
            webView.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
            webView.requestFocus()
            // La page a pu perdre sa sélection derrière l'écran natif : tvfocus.js la remet
            webView.evaluateJavascript("window.TvFocus?.restoreSelection()", null)
        }
    }
}
