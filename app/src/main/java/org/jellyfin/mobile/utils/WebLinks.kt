package org.jellyfin.mobile.utils

/**
 * Seuls les liens web sont confiés à une autre appli : un lien « intent: », « file: » ou « content: »
 * venu d'une page ou d'un plugin ne doit pas pouvoir lancer autre chose.
 */
fun isWebUrl(url: String): Boolean {
    val start = url.trimStart().lowercase()
    return start.startsWith("http://") || start.startsWith("https://")
}
