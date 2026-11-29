package org.jellyfin.mobile.player.ui.playermenuhelper

import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val MIN_RUN_TIME = 10.minutes.inWholeMilliseconds
private val MIN_TIME_LEFT_TO_APPEAR = 20.seconds.inWholeMilliseconds

/** Temps restant auquel la carte apparaît, mêmes seuils que le lecteur web. */
private fun leadTime(duration: Long): Long = when {
    duration >= 50.minutes.inWholeMilliseconds -> 40.seconds
    duration >= 40.minutes.inWholeMilliseconds -> 35.seconds
    else -> 30.seconds
}.inWholeMilliseconds

/** Moment d'affichage de la carte « épisode suivant », et son abandon quand elle a été fermée. */
class NextUpTiming {
    private var itemId: UUID? = null
    private var shown = false
    private var dismissed = false

    /** @return true si c'est un autre élément (et non le même relancé : qualité, décodeur, reprise) */
    fun onItemChanged(newItemId: UUID): Boolean {
        if (newItemId == itemId) return false
        itemId = newItemId
        shown = false
        dismissed = false
        return true
    }

    fun shouldShow(position: Long, duration: Long): Boolean {
        val timeLeft = duration - position
        val inWindow = duration >= MIN_RUN_TIME && timeLeft <= leadTime(duration)
        // Comme sur le web, la carte n'apparaît plus dans les 20 dernières secondes
        shown = inWindow && !dismissed && (shown || timeLeft >= MIN_TIME_LEFT_TO_APPEAR)
        return shown
    }

    fun dismiss() {
        dismissed = true
        shown = false
    }
}
