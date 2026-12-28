package org.jellyfin.mobile.webapp

import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import androidx.webkit.WebResourceErrorCompat
import androidx.webkit.WebViewAssetLoader.AssetsPathHandler
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jellyfin.mobile.MainViewModel
import org.jellyfin.mobile.data.entity.ServerEntity
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.initLocale
import org.jellyfin.mobile.utils.inject
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

abstract class JellyfinWebViewClient(
    private val coroutineScope: CoroutineScope,
    private val server: ServerEntity,
    private val assetsPathHandler: AssetsPathHandler,
    private val mainViewModel: MainViewModel,
) : WebViewClientCompat() {

    private val serverUri: Uri = Uri.parse(server.hostname)

    abstract fun onConnectedToWebapp()

    abstract fun onErrorReceived()

    /** Une page secondaire du serveur (ex. la recherche XFusion) n'a pas répondu : la précédente est revenue */
    abstract fun onSecondaryPageFailed()

    // On revient en arrière une fois la page d'erreur posée (onPageFinished), pas avant
    private var secondaryPageFailed = false

    private fun onMainFrameError(url: Uri) {
        if (isSecondaryPage(url.path, serverUri.path)) secondaryPageFailed = true else onErrorReceived()
    }

    override fun onPageFinished(view: WebView, url: String) {
        if (!secondaryPageFailed) return
        secondaryPageFailed = false
        if (view.canGoBack()) {
            view.goBack()
            onSecondaryPageFailed()
        } else {
            onErrorReceived()
        }
    }

    /** TV build: le processus de rendu de la WebView a été tué (mémoire) ou a planté ; la vue doit être recréée */
    abstract fun onRenderProcessGone()

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        Timber.e("WebView render process gone (crashed=%s)", detail.didCrash())
        // true : l'appli ne se ferme pas ; la page détruite est remplacée par une nouvelle
        onRenderProcessGone()
        return true
    }

    override fun shouldInterceptRequest(webView: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        val path = url.path?.lowercase(Locale.ROOT) ?: return null
        if (request.isForMainFrame && isWebAppIndex(path)) TvPlugins.onWebAppLoad()
        // TV build: plugins turned off on this TV are not loaded
        TvPlugins.intercept(webView.context, serverUri, url)?.let { return it }
        return when {
            path.matches(Constants.MAIN_BUNDLE_PATH_REGEX) && "deferred" !in url.query.orEmpty() -> {
                onConnectedToWebapp()
                assetsPathHandler.inject("native/injectionScript.js")
            }
            // Load injected scripts from application assets
            path.contains("/native/") -> assetsPathHandler.inject("native/${url.lastPathSegment}")
            // Load the chrome.cast.js library instead
            path.endsWith(Constants.CAST_SDK_PATH) -> assetsPathHandler.inject("native/chrome.cast.js")
            // TV build: full resolution images are too heavy for TVs, get a 1920px version
            TvImageResizer.shouldResize(request, serverUri) -> TvImageResizer.fetchResized(request)
            path.endsWith(Constants.SESSION_CAPABILITIES_PATH) -> {
                coroutineScope.launch {
                    val credentials = suspendCoroutine { continuation ->
                        webView.evaluateJavascript(
                            "JSON.parse(window.localStorage.getItem('jellyfin_credentials'))",
                        ) { result ->
                            try {
                                continuation.resume(Json.parseToJsonElement(result).jsonObject)
                            } catch (e: Exception) {
                                val message = "Failed to extract credentials"
                                Timber.e(e, message)
                                continuation.resumeWithException(Exception(message, e))
                            }
                        }
                    }

                    val storedServer = credentials["Servers"]?.jsonArray?.get(0)?.jsonObject
                    val user = storedServer?.get("UserId")?.jsonPrimitive?.contentOrNull?.toUUIDOrNull()
                    val token = storedServer?.get("AccessToken")?.jsonPrimitive?.contentOrNull

                    if (user == null || token == null) {
                        Timber.e("Unable to find user in webview credentials")
                        onErrorReceived()
                        return@launch
                    }

                    mainViewModel.setupUser(server.id, user, token)
                    webView.initLocale(user)
                }
                null
            }
            else -> null
        }
    }

    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        errorResponse: WebResourceResponse,
    ) {
        // Ni le corps de la réponse ni l'adresse complète (jeton, paramètres) ne vont dans les journaux
        Timber.e("Received WebView HTTP %d error at %s", errorResponse.statusCode, request.url.path)

        if (request.isForMainFrame) onMainFrameError(request.url)
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceErrorCompat,
    ) {
        val description = when {
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_RESOURCE_ERROR_GET_DESCRIPTION) -> error.description
            else -> null
        }
        val errorCode = when {
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_RESOURCE_ERROR_GET_CODE) -> error.errorCode
            else -> ERROR_UNKNOWN
        }
        Timber.e("Received WebView error %d at %s: %s", errorCode, request.url.path, description)

        // Abort on some specific error codes or when the request url matches the server url
        if (request.isForMainFrame) onMainFrameError(request.url)
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        // Comme pour les autres erreurs : error.toString() écrit l'adresse complète (jeton, paramètres)
        Timber.e("Received SSL error %d at %s", error.primaryError, error.url?.toUri()?.path)
        handler.cancel()
    }
}

/** Une page du serveur hors du client web (ni sa racine, ni /web/) */
/** La page du client web elle-même, pas une page de plugin. [path] en minuscules. */
internal fun isWebAppIndex(path: String) = path.endsWith("/web/") || path.endsWith("/web/index.html")

internal fun isSecondaryPage(path: String?, serverPath: String?): Boolean {
    val page = path.orEmpty().trimEnd('/').removeSuffix("/index.html")
    return page != serverPath.orEmpty().trimEnd('/') && !page.endsWith("/web")
}
