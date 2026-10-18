package org.jellyfin.mobile.webapp

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import timber.log.Timber
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * TV build: item images requested without any size limit (e.g. the home banner backdrops and
 * logos) come at full resolution, several MB each, which slow TVs take seconds to download and
 * decode. Ask the server for a 1920px wide version instead, which is all a 1080p UI can show.
 */
object TvImageResizer {
    private const val MAX_WIDTH = "1920"
    private const val QUALITY = "85"
    private const val TIMEOUT_MS = 30_000
    private const val MAX_STALE_SECONDS = 30 * 24 * 3600

    // e.g. /Items/<id>/Images/Backdrop/0 (lowercased)
    private val ITEM_IMAGE_PATH = Regex(""".*/items/[^/]+/images/[^/]+(/\d+)?/?""")
    private val SIZE_PARAMETERS = setOf("maxwidth", "maxheight", "fillwidth", "fillheight", "width", "height")

    fun shouldResize(request: WebResourceRequest): Boolean {
        if (request.method != "GET") return false
        val url = request.url
        val path = url.path?.lowercase(Locale.ROOT) ?: return false
        if (!path.matches(ITEM_IMAGE_PATH)) return false
        return url.queryParameterNames.none { it.lowercase(Locale.ROOT) in SIZE_PARAMETERS }
    }

    /** @return the resized image, or null to let the WebView load the original one */
    fun fetchResized(request: WebResourceRequest): WebResourceResponse? {
        val builder = request.url.buildUpon().appendQueryParameter("maxWidth", MAX_WIDTH)
        if (request.url.getQueryParameter("quality") == null) builder.appendQueryParameter("quality", QUALITY)
        val url = builder.build().toString()
        return try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                request.requestHeaders.forEach { (name, value) -> setRequestProperty(name, value) }
                // The "tag" parameter changes with the image, so a cached copy (HttpResponseCache,
                // see JellyfinApplication) stays valid: use it without asking the server again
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
