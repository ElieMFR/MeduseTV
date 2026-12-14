package org.jellyfin.mobile.player

/** TV build: après trois épisodes d'affilée sans toucher à la télécommande, on demande avant de continuer. */
internal const val EPISODES_BEFORE_ASKING = 3

internal class StillWatching {
    private var untouched = 0

    fun onRemoteKey() {
        untouched = 0
    }

    /** @return true s'il faut demander avant de lancer l'épisode suivant */
    fun onEpisodeEnded(): Boolean {
        untouched++
        return untouched >= EPISODES_BEFORE_ASKING
    }
}
