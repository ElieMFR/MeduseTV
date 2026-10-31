package org.jellyfin.mobile.webapp

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * TV build: server plugins add their scripts to the web client (JellyfinEnhanced/script,
 * MediaCarousel/media-carousel.js...). Remember which ones this server uses, and let each TV
 * turn them off: a turned off plugin gets an empty answer for everything under its path, so its
 * script is neither downloaded nor run.
 */
object TvPlugins {
    private const val PREF_SEEN = "tv_plugins_seen"
    private const val PREF_ENABLED_PREFIX = "tv_plugin_"

    // Scripts served from a CDN but belonging to a plugin
    private val CDN_PLUGINS = mapOf("cdn.jsdelivr.net/gh/intro-skipper/" to "IntroSkipper")
    private val NOT_PLUGINS = setOf("web", "native")
    private val SCRIPT_NAMES = setOf("script", "clientscript")

    private val LABELS = mapOf(
        "JellyfinEnhanced" to "Jellyfin Enhanced (Seerr, écran de pause, raccourcis…)",
        "MediaCarousel" to "Media Carousel",
        "EditorsChoice" to "Editor's Choice (bannière d'accueil)",
        "NotifySync" to "NotifySync (cloche de notifications)",
        "InPlayerPreview" to "Aperçu des épisodes dans le lecteur",
        "XFusion" to "XFusion (TV en direct, replay)",
        "JellyTweaks" to "JellyTweaks",
        "JavaScriptInjector" to "JavaScript Injector (scripts personnalisés)",
        "IntroSkipper" to "Intro Skipper (bouton Passer)",
    )

    fun enabledKey(plugin: String) = PREF_ENABLED_PREFIX + plugin

    fun label(plugin: String) = LABELS[plugin] ?: plugin

    fun seen(context: Context): List<String> =
        prefs(context).getStringSet(PREF_SEEN, emptySet()).orEmpty().sortedBy { label(it).lowercase(Locale.ROOT) }

    /** @return an empty answer when [url] belongs to a plugin turned off on this TV, null otherwise */
    fun intercept(context: Context, server: Uri, url: Uri): WebResourceResponse? {
        val plugin = pluginOf(server, url) ?: return null
        val prefs = prefs(context)
        if (isScript(url)) remember(prefs, plugin)
        if (prefs.getBoolean(enabledKey(plugin), true)) return null
        return WebResourceResponse("text/javascript", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    private fun pluginOf(server: Uri, url: Uri): String? {
        val hostAndPath = "${url.host}${url.path}"
        CDN_PLUGINS.entries.firstOrNull { hostAndPath.startsWith(it.key) }?.let { return it.value }
        // Other hosts (CDN libraries, Google cast) are not plugins
        // Hôte comparé sans la casse : l'adresse saisie peut avoir des majuscules, Chromium les retire
        if (!url.host.equals(server.host, ignoreCase = true) || url.portOrDefault() != server.portOrDefault()) return null
        // Path relative to the server, which may live under a base path (e.g. /jellyfin)
        val segments = url.pathSegments.drop(server.pathSegments.size)
        val first = segments.firstOrNull() ?: return null
        if (segments.size < 2 || first.lowercase(Locale.ROOT) in NOT_PLUGINS) return null
        // Only paths a plugin was seen loading a script from: avoids taking API calls for plugins
        return first.takeIf { isScript(url) || it in knownPlugins }
    }

    /** Port explicite ou celui du schéma, pour que http://serveur et http://serveur:80 se valent */
    private fun Uri.portOrDefault(): Int = when {
        port != -1 -> port
        scheme.equals("https", ignoreCase = true) -> 443
        else -> 80
    }

    private fun isScript(url: Uri): Boolean {
        val last = url.lastPathSegment?.lowercase(Locale.ROOT) ?: return false
        return last.endsWith(".js") || last in SCRIPT_NAMES
    }

    @Volatile
    private var knownPlugins: Set<String> = emptySet()

    private fun remember(prefs: SharedPreferences, plugin: String) {
        if (plugin in knownPlugins) return
        val seen = prefs.getStringSet(PREF_SEEN, emptySet()).orEmpty()
        knownPlugins = seen + plugin
        if (plugin !in seen) prefs.edit().putStringSet(PREF_SEEN, seen + plugin).apply()
    }

    private fun prefs(context: Context): SharedPreferences {
        val prefs = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
        if (knownPlugins.isEmpty()) knownPlugins = prefs.getStringSet(PREF_SEEN, emptySet()).orEmpty()
        return prefs
    }
}
