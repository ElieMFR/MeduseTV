package org.jellyfin.mobile.player.source

private const val HEADING_SEPARATOR = "  ·  "

/** Noms donnés par défaut par le serveur à un épisode sans titre. */
private val GENERIC_EPISODE_NAME = Regex("""(?iu)^\s*(épisode|episode)\s*\d+\s*$""")

/**
 * Titre d'un épisode sur une ligne : « 1923 · Saison 1, épisode 1 », suivi du titre de l'épisode
 * quand il en a un à lui.
 */
fun episodeHeading(seriesName: String, numbering: String?, episodeName: String?): String {
    val ownName = episodeName?.takeUnless { name ->
        name.isBlank() || name.equals(seriesName, ignoreCase = true) || GENERIC_EPISODE_NAME.matches(name)
    }
    return listOfNotNull(seriesName, numbering, ownName).joinToString(HEADING_SEPARATOR)
}
