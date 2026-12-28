package org.jellyfin.mobile.player.queue

import org.jellyfin.mobile.player.interaction.PlayOptions
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** TV build: on repart un peu avant l'endroit où on s'était arrêté, pour retrouver le fil. */
internal val RESUME_REWIND = 5.seconds

/** Position de départ d'une lecture : reculée pour une reprise, inchangée (aucune) pour un début. */
internal fun resumePosition(start: Duration?): Duration? =
    start?.let { (it - RESUME_REWIND).coerceAtLeast(Duration.ZERO) }

/**
 * Position de départ demandée par la page : sans recul en groupe (la position est celle du groupe),
 * ni pour un endroit précis choisi (chapitre).
 */
internal fun initialPosition(options: PlayOptions): Duration? =
    if (options.syncPlayId == null && !options.exactStart) resumePosition(options.startPosition) else options.startPosition
