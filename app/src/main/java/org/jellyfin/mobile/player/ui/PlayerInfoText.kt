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

/** Ligne sous la barre de temps, comme sur le lecteur web : année, durée, classification. */
fun mediaInfoLine(year: Int?, runTime: Duration, rating: String?): String = listOfNotNull(
    year?.toString(),
    runTime.inWholeMinutes.takeIf { it > 0 }?.let { "$it min" },
    rating?.takeUnless { it.isBlank() },
).joinToString(INFO_SEPARATOR)
