package org.jellyfin.mobile.player.deviceprofile

import java.util.UUID

/**
 * TV build: niveaux vidéo que le décodeur de CET appareil a refusés à la lecture (ex. H.264 niveau 5.1 sur la Philips).
 * Chaque refus est noté « h264=51 » ; un niveau n'est écarté qu'au deuxième refus, une panne passagère ne fait pas
 * convertir pour toujours. Le serveur ne recopie alors plus ces vidéos : il les ré-encode dès la première lecture.
 */
object RefusedVideoLevels {
    private const val CONFIRMED = 2

    private fun refusals(raw: String?): List<Pair<String, Int>> = raw.orEmpty().split(';').mapNotNull { entry ->
        val (codec, level) = entry.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        val name = codec.trim().lowercase().ifEmpty { return@mapNotNull null }
        level.trim().toIntOrNull()?.let { name to it }
    }

    /** Le plus bas niveau écarté de chaque codec. */
    fun parse(raw: String?): Map<String, Int> = refusals(raw)
        .groupingBy { it }.eachCount()
        .filterValues { it >= CONFIRMED }
        .keys.groupBy({ it.first }, { it.second })
        .mapValues { it.value.min() }

    fun withRefusal(raw: String?, codec: String, level: Int): String =
        (refusals(raw) + (codec.lowercase() to level))
            .groupBy { it }
            .values.flatMap { it.take(CONFIRMED) }
            .joinToString(";") { "${it.first}=${it.second}" }

    /** Plus haut niveau encore accepté pour [codec], null si rien n'a été écarté. */
    fun maxAllowedLevel(raw: String?, codec: String): Int? = parse(raw)[codec.lowercase()]?.minus(1)
}

/** Une vidéo ne compte qu'une fois par lecteur : sa relance qui échoue à son tour ne confirme rien. */
class VideoRefusals {
    private val counted = mutableSetOf<UUID>()

    fun record(raw: String, itemId: UUID, codec: String, level: Int): String =
        if (counted.add(itemId)) RefusedVideoLevels.withRefusal(raw, codec, level) else raw
}
