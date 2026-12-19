package org.jellyfin.mobile.webapp

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.core.net.toUri
import androidx.webkit.WebViewClientCompat
import org.jellyfin.mobile.utils.isWebUrl
import timber.log.Timber

class JellyfinWebChromeClient(
    private val fileChooserListener: FileChooserListener,
) : WebChromeClient() {
    override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
        val logLevel = when (consoleMessage.messageLevel()) {
            ConsoleMessage.MessageLevel.ERROR -> Log.ERROR
            ConsoleMessage.MessageLevel.WARNING -> Log.WARN
            ConsoleMessage.MessageLevel.DEBUG -> Log.DEBUG
            ConsoleMessage.MessageLevel.TIP -> Log.VERBOSE
            else -> Log.INFO
        }

        Timber.tag("WebView").log(
            logLevel,
            "%s, %s (%d)",
            consoleMessage.message(),
            consoleMessage.sourceId(),
            consoleMessage.lineNumber(),
        )

        return true
    }

    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false

        val windowWebView = WebView(view.context)
        windowWebView.webViewClient = object : WebViewClientCompat() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return openExternalUrl(view.context, request.url.toString()).also { if (it) releaseWindow(view) }
            }

            @Deprecated("Deprecated in Android")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                return openExternalUrl(view.context, url).also { if (it) releaseWindow(view) }
            }
        }
        transport.webView = windowWebView
        resultMsg.sendToTarget()

        return true
    }

    override fun onCloseWindow(window: WebView) {
        releaseWindow(window)
    }

    // Chaque fenêtre ouverte par un lien "nouvelle fenêtre" crée un WebView qui n'était jamais détruit : fuite de mémoire.
    // La destruction est reportée d'un tour pour ne pas détruire le WebView depuis son propre rappel.
    // internal : appelée directement par les tests
    internal fun releaseWindow(
        window: WebView,
        postOnMain: (Runnable) -> Unit = { Handler(Looper.getMainLooper()).post(it) },
    ) {
        postOnMain {
            window.stopLoading()
            window.destroy()
        }
    }

    // internal : appelée directement par les tests
    internal fun openExternalUrl(context: Context, url: String): Boolean {
        // Some web views can try to open empty popups, we cannot infer an URL from those easily so ignore them
        if (url == "about:blank") return false

        // Lien qui n'est pas une adresse web : ignoré, jamais confié à une autre appli
        if (!isWebUrl(url)) return true

        // Une box TV n'a pas toujours de navigateur : sans application pour ouvrir le lien, startActivity lève
        // ActivityNotFoundException. Le lien est alors ignoré (et non chargé dans la fenêtre cachée) au lieu de planter l'appli.
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (e: ActivityNotFoundException) {
            Timber.e("openExternalUrl: %s", e.message)
        }
        return true
    }

    override fun onShowFileChooser(
        webView: WebView,
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams?,
    ): Boolean {
        if (fileChooserParams == null) {
            filePathCallback.onReceiveValue(null)
            return true
        }

        val intent = fileChooserParams.createIntent().apply {
            // The file requests from jellyfin-web often use extensions, but Android only allows mime types
            // the default mapping from most webview implementations is too limited so we remove them
            // jellyfin-web validates chosen files to avoid wrong file types from being used
            removeExtra(Intent.EXTRA_MIME_TYPES)
            type = "*/*"
        }

        fileChooserListener.onShowFileChooser(intent, filePathCallback)
        return true
    }

    interface FileChooserListener {
        fun onShowFileChooser(intent: Intent, filePathCallback: ValueCallback<Array<Uri>>)
    }
}
