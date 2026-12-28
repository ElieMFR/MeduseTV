package org.jellyfin.mobile.webapp

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.webkit.WebResourceResponse
import org.jellyfin.mobile.R
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * Version TV : les plugins du serveur ajoutent leurs scripts au client web (JellyfinEnhanced/script,
 * MediaCarousel/media-carousel.js...). On retient ceux que ce serveur utilise et chaque TV peut
 * les désactiver : un plugin désactivé reçoit une réponse vide pour tout ce qui est sous son chemin,
 * donc son script n'est ni téléchargé ni exécuté.
 */
object TvPlugins {
    private const val PREF_SEEN = "tv_plugins_seen"
    private const val PREF_SEEN_BEFORE = "tv_plugins_seen_before"
    private const val PREF_ENABLED_PREFIX = "tv_plugin_"

    // Scripts servis par un CDN mais appartenant à un plugin
    private val CDN_PLUGINS = mapOf("cdn.jsdelivr.net/gh/intro-skipper/" to "IntroSkipper")
    // « videos » : le lecteur web demande les sous-titres sous la forme /Videos/.../Stream.js
    private val NOT_PLUGINS = setOf("web", "native", "videos")
    // Plugins du lecteur web, que l'appli remplace par le sien : les couper ne changerait rien à l'écran
    private val WEB_PLAYER_ONLY = setOf("InPlayerPreview")
    private val SCRIPT_NAMES = setOf("script", "clientscript")

    // Noms propres, ceux des projets : rien à traduire
    private val NAMES = mapOf(
        "JellyfinEnhanced" to "Jellyfin Enhanced",
        "EditorsChoice" to "Editor's Choice",
        "MediaCarousel" to "Media Carousel",
        "JavaScriptInjector" to "JavaScript Injector",
        "IntroSkipper" to "Intro Skipper",
    )

    // Quelques mots sous le nom, d'après la présentation de chaque projet
    private val DESCRIPTIONS = mapOf(
        "JellyfinEnhanced" to R.string.tv_plugin_desc_jellyfin_enhanced,
        "EditorsChoice" to R.string.tv_plugin_desc_editors_choice,
        "MediaCarousel" to R.string.tv_plugin_desc_media_carousel,
        "NotifySync" to R.string.tv_plugin_desc_notifysync,
        "XFusion" to R.string.tv_plugin_desc_xfusion,
        "JavaScriptInjector" to R.string.tv_plugin_desc_javascript_injector,
        "IntroSkipper" to R.string.tv_plugin_desc_intro_skipper,
    )

    fun enabledKey(plugin: String) = PREF_ENABLED_PREFIX + plugin

    /** Pour ce que l'appli affiche elle-même d'un plugin (la cloche du lecteur), qu'aucun script bloqué ne couvre. */
    fun isEnabled(context: Context, plugin: String) = prefs(context).getBoolean(enabledKey(plugin), true)

    fun label(plugin: String) = NAMES[plugin] ?: plugin

    /** Null pour un plugin inconnu : son nom reste seul. */
    fun description(context: Context, plugin: String) = DESCRIPTIONS[plugin]?.let(context::getString)

    /** Les plugins vus au dernier chargement du client web ou au précédent : un plugin retiré du serveur disparaît. */
    fun seen(context: Context): List<String> =
        stored(prefs(context))
            // Une version précédente a pu retenir un nom qui n'est pas un plugin
            .filterNot { it.lowercase(Locale.ROOT) in NOT_PLUGINS || it in WEB_PLAYER_ONLY }
            .sortedBy { label(it).lowercase(Locale.ROOT) }

    /** @return une réponse vide si [url] appartient à un plugin désactivé sur cette TV, null sinon */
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
        // Les autres hôtes (bibliothèques sur CDN, Google cast) ne sont pas des plugins
        // Hôte comparé sans la casse : l'adresse saisie peut avoir des majuscules, Chromium les retire
        if (!url.host.equals(server.host, ignoreCase = true) || url.portOrDefault() != server.portOrDefault()) return null
        // Chemin relatif au serveur, qui peut se trouver sous un chemin de base (ex. /jellyfin)
        val segments = url.pathSegments.drop(server.pathSegments.size)
        val first = segments.firstOrNull() ?: return null
        if (segments.size < 2 || first.lowercase(Locale.ROOT) in NOT_PLUGINS) return null
        // Seulement les chemins d'où un plugin a été vu charger un script :
        // évite de prendre des appels d'API pour des plugins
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
    private var newLoad = false

    @Volatile
    private var knownPlugins: Set<String> = emptySet()

    /** Le client web se recharge : ce qu'il demande désormais remplace l'ancienne liste. */
    fun onWebAppLoad() {
        newLoad = true
    }

    // Deux listes : un script qui manque à un seul chargement (réseau) ne retire pas son plugin. La liste ne
    // tourne qu'au premier script reçu, un chargement raté n'efface donc rien
    @Synchronized
    private fun remember(prefs: SharedPreferences, plugin: String) {
        val current = prefs.getStringSet(PREF_SEEN, emptySet()).orEmpty()
        if (newLoad) {
            newLoad = false
            prefs.edit().putStringSet(PREF_SEEN_BEFORE, current).putStringSet(PREF_SEEN, setOf(plugin)).apply()
        } else if (plugin !in current) {
            prefs.edit().putStringSet(PREF_SEEN, current + plugin).apply()
        }
        knownPlugins = stored(prefs)
    }

    private fun stored(prefs: SharedPreferences): Set<String> =
        prefs.getStringSet(PREF_SEEN, emptySet()).orEmpty() +
            prefs.getStringSet(PREF_SEEN_BEFORE, emptySet()).orEmpty()

    private fun prefs(context: Context): SharedPreferences {
        val prefs = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
        if (knownPlugins.isEmpty()) knownPlugins = stored(prefs)
        return prefs
    }
}
