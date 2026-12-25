package org.jellyfin.mobile.webapp

import android.net.Uri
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

    // Un logo n'occupe qu'une partie de l'écran (300 px sur la bannière d'accueil)
    private const val MAX_LOGO_WIDTH = "800"
    private const val QUALITY = "85"
    private const val TIMEOUT_MS = 30_000
    private const val MAX_STALE_SECONDS = 30 * 24 * 3600

    // ex. /Items/<id>/Images/Backdrop/0 (en minuscules)
    private val ITEM_IMAGE_PATH = Regex(""".*/items/[^/]+/images/[^/]+(/\d+)?/?""")
    private val SIZE_PARAMETERS = setOf("maxwidth", "maxheight", "fillwidth", "fillheight", "width", "height")

    /**
     * Seules les images du serveur Jellyfin sont redemandées : la requête reprend les en-têtes de la page
     * (dont l'autorisation), elle ne doit jamais partir vers un autre hôte (affiche d'un service tiers).
     */
    internal fun isServerRequest(scheme: String?, host: String?, port: Int, serverScheme: String?, serverHost: String?, serverPort: Int): Boolean {
        if (scheme == null || host == null || serverHost == null) return false
        if (scheme.lowercase(Locale.ROOT) !in setOf("http", "https")) return false
        return scheme.equals(serverScheme, ignoreCase = true) &&
            host.equals(serverHost, ignoreCase = true) &&
            effectivePort(scheme, port) == effectivePort(serverScheme, serverPort)
    }

    private fun effectivePort(scheme: String?, port: Int): Int = when {
        port != -1 -> port
        scheme.equals("https", ignoreCase = true) -> 443
        else -> 80
    }

    // Taille demandée par jellyfin-web : la WebView annonce un devicePixelRatio de 2 alors qu'un pixel de la page
    // est un pixel de l'écran (viewport 1920 sur 1920 px, voir nativeshell.js). Il demande donc des images à
    // environ 2,3 fois la largeur affichée : 5 fois trop de pixels à télécharger et à décoder.
    // On divise toutes les tailles par 2 (le rapport largeur/hauteur est gardé) ; jusqu'à ce que la plus grande
    // atteigne MIN_SCALED (vignettes : elles sont déjà petites et se flouteraient) ; en dessous, rien n'est touché.
    private const val SIZE_DIVISOR = 2
    private const val MIN_SCALED = 240
    private val SIZE_QUERY = Regex("""([?&](?:maxWidth|maxHeight|fillWidth|fillHeight|width|height)=)(\d+)""", RegexOption.IGNORE_CASE)

    /**
     * @return l'adresse avec toutes les tailles réduites du même facteur (le rapport largeur/hauteur est gardé),
     * ou null si la plus grande est déjà au plancher ou en dessous
     */
    internal fun scaleSizeParameters(url: String): String? {
        val largest = SIZE_QUERY.findAll(url).mapNotNull { it.groupValues[2].toIntOrNull() }.maxOrNull() ?: return null
        if (largest <= MIN_SCALED) return null
        val factor = maxOf(1.0 / SIZE_DIVISOR, MIN_SCALED.toDouble() / largest)
        return SIZE_QUERY.replace(url) { match ->
            val value = match.groupValues[2].toIntOrNull()
            if (value == null) match.value else match.groupValues[1] + (value * factor).toInt()
        }
    }

    fun shouldResize(request: WebResourceRequest, serverUri: Uri): Boolean {
        if (request.method != "GET") return false
        val url = request.url
        if (!isServerRequest(url.scheme, url.host, url.port, serverUri.scheme, serverUri.host, serverUri.port)) return false
        val path = url.path?.lowercase(Locale.ROOT) ?: return false
        if (!path.matches(ITEM_IMAGE_PATH)) return false
        val hasSize = url.queryParameterNames.any { it.lowercase(Locale.ROOT) in SIZE_PARAMETERS }
        // Sans taille : version 1920 px. Avec taille : la même, divisée par 2 (rien à faire si déjà petite).
        return !hasSize || scaleSizeParameters(url.toString()) != null
    }

    /** @return la largeur demandée pour une image réclamée sans taille */
    internal fun defaultWidth(path: String): String =
        if (path.lowercase(Locale.ROOT).contains("/images/logo")) MAX_LOGO_WIDTH else MAX_WIDTH

    /** @return l'image redimensionnée, ou null pour laisser le WebView charger l'originale */
    fun fetchResized(request: WebResourceRequest): WebResourceResponse? {
        val hasSize = request.url.queryParameterNames.any { it.lowercase(Locale.ROOT) in SIZE_PARAMETERS }
        val url = if (hasSize) {
            scaleSizeParameters(request.url.toString()) ?: return null
        } else {
            val width = defaultWidth(request.url.path.orEmpty())
            val builder = request.url.buildUpon().appendQueryParameter("maxWidth", width)
            if (request.url.getQueryParameter("quality") == null) builder.appendQueryParameter("quality", QUALITY)
            builder.build().toString()
        }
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
