package org.jellyfin.mobile.webapp

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import timber.log.Timber
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Version TV : les images d'éléments demandées sans limite de taille (ex. les fonds et logos de la
 * bannière d'accueil) arrivent en pleine résolution, plusieurs Mo chacune, que les TV modestes
 * mettent des secondes à télécharger et décoder. On demande au serveur une version de 1920 px de
 * large, tout ce qu'une interface 1080p peut afficher.
 */
object TvImageResizer {
    private const val MAX_WIDTH = "1920"
    private const val QUALITY = "85"
    private const val TIMEOUT_MS = 30_000
    private const val MAX_STALE_SECONDS = 30 * 24 * 3600

    // ex. /Items/<id>/Images/Backdrop/0 (en minuscules)
    private val ITEM_IMAGE_PATH = Regex(""".*/items/[^/]+/images/[^/]+(/\d+)?/?""")
    private val SIZE_PARAMETERS = setOf("maxwidth", "maxheight", "fillwidth", "fillheight", "width", "height")

    fun shouldResize(request: WebResourceRequest): Boolean {
        if (request.method != "GET") return false
        val url = request.url
        val path = url.path?.lowercase(Locale.ROOT) ?: return false
        if (!path.matches(ITEM_IMAGE_PATH)) return false
        return url.queryParameterNames.none { it.lowercase(Locale.ROOT) in SIZE_PARAMETERS }
    }

    /** @return l'image redimensionnée, ou null pour laisser le WebView charger l'originale */
    fun fetchResized(request: WebResourceRequest): WebResourceResponse? {
        val builder = request.url.buildUpon().appendQueryParameter("maxWidth", MAX_WIDTH)
        if (request.url.getQueryParameter("quality") == null) builder.appendQueryParameter("quality", QUALITY)
        val url = builder.build().toString()
        return try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                request.requestHeaders.forEach { (name, value) -> setRequestProperty(name, value) }
                // Le paramètre « tag » change avec l'image : une copie en cache (HttpResponseCache,
                // voir JellyfinApplication) reste donc valable, on l'utilise sans redemander au serveur
                if (request.url.getQueryParameter("tag") != null) {
                    setRequestProperty("Cache-Control", "max-stale=$MAX_STALE_SECONDS")
                }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                connection.disconnect()
                return null
            }
            val headers = connection.headerFields
                .filterKeys { it != null }
                .mapValues { (_, values) -> values.joinToString(", ") }
            WebResourceResponse(
                connection.contentType?.substringBefore(';') ?: "image/jpeg",
                null,
                status,
                connection.responseMessage?.takeIf(String::isNotBlank) ?: "OK",
                headers,
                connection.inputStream,
            )
        } catch (e: Exception) {
            Timber.w(e, "Resized image request failed, loading the original")
            null
        }
    }
}
