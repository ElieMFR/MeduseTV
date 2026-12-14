package org.jellyfin.mobile.player.ui

import org.jellyfin.sdk.model.DateTime
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

private const val REFRESH_INTERVAL_MS = 30_000L
private const val PROGRAM_SEPARATOR = "  ·  "

/** Une chaîne en direct. Un replay est une vidéo ordinaire, il n'est pas concerné. */
fun isLiveChannel(item: BaseItemDto?): Boolean = item?.type == BaseItemKind.TV_CHANNEL

/**
 * Émission en cours d'une chaîne en direct : son texte sous la forme « Nom · 13:45 – 14:40 »,
 * et le moment de la redemander au serveur quand elle est finie.
 */
class LiveProgram {
    private var program: BaseItemDto? = null
    private var lastRequestMs: Long? = null

    fun reset(current: BaseItemDto?) {
        program = current
        lastRequestMs = null
    }

    fun update(current: BaseItemDto?) {
        program = current ?: program
    }

    /** Vide quand la chaîne n'a pas de guide ou que l'émission connue est finie. */
    fun line(now: DateTime, formatTime: (DateTime) -> String): String {
        val current = program?.takeUnless { isOver(now) } ?: return ""
        val start = current.startDate
        val end = current.endDate
        val times = if (start != null && end != null) "${formatTime(start)} – ${formatTime(end)}" else null
        return listOfNotNull(current.name?.takeUnless(String::isBlank), times).joinToString(PROGRAM_SEPARATOR)
    }

    /** @return true quand l'émission est finie, au plus une fois toutes les 30 secondes. */
    fun shouldRefresh(now: DateTime, elapsedMs: Long): Boolean {
        val tooSoon = lastRequestMs?.let { elapsedMs - it < REFRESH_INTERVAL_MS } == true
        if (!isOver(now) || tooSoon) return false
        lastRequestMs = elapsedMs
        return true
    }

    private fun isOver(now: DateTime): Boolean = program?.endDate?.let { !now.isBefore(it) } == true
}
