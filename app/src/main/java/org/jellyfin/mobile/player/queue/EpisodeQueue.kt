package org.jellyfin.mobile.player.queue

import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import java.util.UUID

/** Liste des épisodes du lecteur intégré : file de lecture et libellés */

data class EpisodeQueue(val ids: List<UUID>, val index: Int)

/**
 * File de lecture après le choix de l'épisode [chosen]. Déjà dans la file : elle ne change pas.
 * Sinon (épisode antérieur) : la saison entière, suivie de ce que la file avait en plus.
 */
fun queueForEpisode(queue: List<UUID>, season: List<UUID>, chosen: UUID): EpisodeQueue {
    val known = queue.indexOf(chosen)
    if (known >= 0) return EpisodeQueue(queue, known)
    val ids = season + (queue - season.toSet())
    return EpisodeQueue(ids, ids.indexOf(chosen))
}

/** Épisode d'une chaîne (XFusion) : sans série ni saison */
fun BaseItemDto.isChannelEpisode(): Boolean = type == BaseItemKind.EPISODE && channelId != null && seriesId == null

/** Vrai quand le lecteur peut proposer la liste des épisodes */
fun BaseItemDto.hasEpisodeList(): Boolean = isChannelEpisode() || (seriesId != null && seasonId != null)

/** « ‹  Saison 2  › » : les flèches disent qu'on peut passer à la saison d'avant ou d'après */
fun seasonTitle(name: String, index: Int, count: Int): String {
    if (index < 0 || count < 2) return name
    val before = if (index > 0) "‹  " else ""
    val after = if (index < count - 1) "  ›" else ""
    return "$before$name$after"
}

/** « 6. M6 · Le journal » : numéro, chaîne et programme en cours */
fun channelLabel(number: String?, name: String?, program: String?): String {
    val channel = listOfNotNull(number, name).joinToString(". ")
    return listOfNotNull(channel, program).joinToString(" · ")
}

/** « 3. Titre », avec une coche quand l'épisode est déjà vu */
fun episodeLabel(number: Int?, name: String?, played: Boolean): String {
    val title = listOfNotNull(number?.let { "$it." }, name).joinToString(" ")
    return if (played) "$title  ✓" else title
}
