package org.jellyfin.mobile.player.ui

import androidx.media3.ui.TimeBar
import org.jellyfin.sdk.model.DateTime
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import java.time.Duration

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

    /** Temps écoulé et durée de l'émission en millisecondes, null sans guide ou émission finie. */
    fun progress(now: DateTime): Pair<Long, Long>? {
        val current = program?.takeUnless { isOver(now) }
        val start = current?.startDate ?: return null
        val length = current.endDate?.let { Duration.between(start, it).toMillis() } ?: return null
        if (length <= 0) return null
        return Duration.between(start, now).toMillis().coerceIn(0, length) to length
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

/** TV build: en direct, la barre suit l'émission et non le tampon du lecteur. Vide sans guide. */
fun TimeBar.showProgram(progress: Pair<Long, Long>?) {
    setDuration(progress?.second ?: 0)
    setPosition(progress?.first ?: 0)
    setBufferedPosition(0)
}
