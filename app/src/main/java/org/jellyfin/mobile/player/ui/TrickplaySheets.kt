package org.jellyfin.mobile.player.ui

/**
 * Garde en mémoire la planche d'aperçus affichée. Un chargement commencé n'est jamais interrompu par un nouveau pas :
 * sinon, tant qu'on avance dans la vidéo, aucune planche n'a le temps d'arriver.
 *
 * @param load charge une planche, puis répond avec elle, ou `null` en cas d'échec
 * @param show affiche l'aperçu voulu à partir de la planche qui le contient
 */
class TrickplaySheets<T : Any>(
    private val load: (index: Int, done: (T?) -> Unit) -> Unit,
    private val show: (T) -> Unit,
) {
    private var loaded: Pair<Int, T>? = null
    private var loading: Int? = null
    private var wanted: Int? = null
    private var generation = 0

    fun request(index: Int) {
        wanted = index
        val current = loaded
        when {
            current != null && current.first == index -> show(current.second)
            loading == null -> start(index)
        }
    }

    /** Plus rien à afficher, le chargement en cours se termine quand même et servira au prochain pas. */
    fun release() {
        wanted = null
    }

    /** Autre vidéo, les planches gardées ne valent plus rien. */
    fun reset() {
        generation++
        loaded = null
        loading = null
        wanted = null
    }

    private fun start(index: Int) {
        loading = index
        val startedFor = generation
        load(index) { sheet ->
            if (startedFor != generation) return@load
            loading = null
            if (sheet != null) loaded = index to sheet
            val next = wanted ?: return@load
            when {
                next != index -> start(next)
                sheet != null -> show(sheet)
            }
        }
    }
}
