package org.jellyfin.mobile.player.ui

import kotlin.math.roundToLong
import kotlin.time.Duration

private const val INFO_SEPARATOR = "     "

/**
 * Heure (en millisecondes) à laquelle la vidéo se termine à la vitesse de lecture actuelle,
 * ou null quand la durée est inconnue (direct).
 */
fun playbackEndTime(now: Long, position: Long, duration: Long, speed: Float): Long? {
    if (duration <= 0 || speed <= 0f) return null
    return now + ((duration - position).coerceAtLeast(0) / speed.toDouble()).roundToLong()
}

/**
 * Année, durée et classification. Sous la barre de temps, la durée est omise car déjà écrite au bout
 * de la barre. La carte « Épisode suivant » la garde.
 */
fun mediaInfoLine(year: Int?, runTime: Duration = Duration.ZERO, rating: String?): String = listOfNotNull(
    year?.toString(),
    runTime.inWholeMinutes.takeIf { it > 0 }?.let { "$it min" },
    rating?.takeUnless { it.isBlank() },
).joinToString(INFO_SEPARATOR)
