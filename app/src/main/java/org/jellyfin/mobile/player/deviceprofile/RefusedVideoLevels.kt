package org.jellyfin.mobile.player.deviceprofile

/**
 * TV build: niveaux vidéo que le décodeur de CET appareil a refusés à la lecture (ex. H.264 niveau 5.1 sur la Philips).
 * Mémorisés par codec sous la forme « h264=51;hevc=153 » (le plus bas niveau refusé), pour que le serveur ne
 * recopie plus ces vidéos : il les ré-encode dès la première lecture, sans la perte d'une lecture qui échoue.
 */
object RefusedVideoLevels {
    fun parse(raw: String?): Map<String, Int> = raw.orEmpty().split(';').mapNotNull { entry ->
        val (codec, level) = entry.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        val name = codec.trim().lowercase().ifEmpty { return@mapNotNull null }
        level.trim().toIntOrNull()?.let { name to it }
    }.toMap()

    fun withRefusal(raw: String?, codec: String, level: Int): String {
        val levels = parse(raw).toMutableMap()
        val key = codec.lowercase()
        levels[key] = minOf(level, levels[key] ?: level)
        return levels.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    /** Plus haut niveau encore accepté pour [codec], null si rien n'a été refusé. */
    fun maxAllowedLevel(raw: String?, codec: String): Int? = parse(raw)[codec.lowercase()]?.minus(1)
}
