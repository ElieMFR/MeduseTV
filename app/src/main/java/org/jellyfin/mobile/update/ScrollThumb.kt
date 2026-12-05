package org.jellyfin.mobile.update

/** Curseur de la barre de défilement des notes : début et longueur, en parts de la hauteur visible */
data class ScrollThumb(val start: Float, val size: Float)

private const val MIN_THUMB_SIZE = 0.1f

/**
 * Position du curseur pour un défilement de [value] pixels sur [max] possibles, dans une zone haute de [viewport].
 * Rien quand tout tient à l'écran, ni avant la première mesure ([max] vaut alors `Int.MAX_VALUE`).
 */
fun scrollThumb(value: Int, max: Int, viewport: Float): ScrollThumb? {
    if (max <= 0 || max == Int.MAX_VALUE || viewport <= 0f) return null
    val size = (viewport / (viewport + max)).coerceAtLeast(MIN_THUMB_SIZE)
    return ScrollThumb(start = (1f - size) * value.coerceIn(0, max) / max, size = size)
}
