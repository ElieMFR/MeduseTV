package org.jellyfin.mobile.update

import java.io.InputStream
import java.io.OutputStream

/** Avancement d'un téléchargement, de 0 à 100, ou null tant que la taille totale est inconnue */
fun downloadPercent(received: Long, total: Long): Int? =
    if (total <= 0) null else (received * PERCENT / total).coerceIn(0, PERCENT).toInt()

/**
 * Copie [input] vers [output] en signalant chaque nouveau pourcentage.
 * [checkActive] est appelée entre deux blocs et lève une exception si le téléchargement est annulé.
 */
fun copyWithProgress(
    input: InputStream,
    output: OutputStream,
    total: Long,
    checkActive: () -> Unit,
    onPercent: (Int) -> Unit,
) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var received = 0L
    var shown: Int? = null
    while (true) {
        checkActive()
        val count = input.read(buffer)
        if (count < 0) break
        output.write(buffer, 0, count)
        received += count
        val percent = downloadPercent(received, total)
        if (percent != null && percent != shown) {
            shown = percent
            onPercent(percent)
        }
    }
}

private const val PERCENT = 100L
