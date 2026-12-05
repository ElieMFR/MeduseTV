package org.jellyfin.mobile.player.queue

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

/** « 3. Titre », avec une coche quand l'épisode est déjà vu */
fun episodeLabel(number: Int?, name: String?, played: Boolean): String {
    val title = listOfNotNull(number?.let { "$it." }, name).joinToString(" ")
    return if (played) "$title  ✓" else title
}
