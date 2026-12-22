package org.jellyfin.mobile.player.ui

/**
 * TV build: ce que l'écran d'attente montre selon le temps passé à charger la vidéo.
 * Rien pendant la première seconde (un démarrage rapide ne clignote pas), le rond ensuite,
 * puis, au lancement seulement, une phrase qui dit qu'il peut être long.
 */
enum class LoadingStage { NOTHING, SPINNER, SPINNER_AND_HINT }

object LoadingStages {
    const val SPINNER_DELAY_MS = 1_000L
    const val HINT_DELAY_MS = 5_000L

    /**
     * Vrai tant que la vidéo [itemId] n'a pas commencé à jouer ([startedItemId] est la dernière qui l'a fait). Comparé
     * par identifiant : un changement de piste ou de qualité recharge la même vidéo avec une nouvelle source
     */
    fun isLaunching(itemId: Any?, startedItemId: Any?): Boolean = itemId == null || itemId != startedItemId

    fun at(bufferingMs: Long): LoadingStage = when {
        bufferingMs >= HINT_DELAY_MS -> LoadingStage.SPINNER_AND_HINT
        bufferingMs >= SPINNER_DELAY_MS -> LoadingStage.SPINNER
        else -> LoadingStage.NOTHING
    }
}
