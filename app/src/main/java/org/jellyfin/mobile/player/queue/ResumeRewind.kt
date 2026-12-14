package org.jellyfin.mobile.player.queue

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** TV build: on repart un peu avant l'endroit où on s'était arrêté, pour retrouver le fil. */
internal val RESUME_REWIND = 5.seconds

/** Position de départ d'une lecture : reculée pour une reprise, inchangée (aucune) pour un début. */
internal fun resumePosition(start: Duration?): Duration? =
    start?.let { (it - RESUME_REWIND).coerceAtLeast(Duration.ZERO) }
