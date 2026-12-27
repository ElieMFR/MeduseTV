package org.jellyfin.mobile.player.ui

import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.isVisible
import org.jellyfin.mobile.R
import kotlin.math.abs
import kotlin.math.sign

private const val PILL_DURATION_MS = 1200L
private const val MS_PER_SECOND = 1000
private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3600

/** Les appuis de suite dans le même sens s'additionnent, un changement de sens repart de zéro. */
fun accumulatedSeek(shownMs: Long, stepMs: Long): Long =
    if (shownMs.sign == stepMs.sign) shownMs + stepMs else stepMs

/** Position dans la vidéo : « 4:05 », « 1:02:03 » */
fun formatPosition(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0) / MS_PER_SECOND
    val hours = seconds / SECONDS_PER_HOUR
    val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val rest = (seconds % SECONDS_PER_MINUTE).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$rest" else "$minutes:$rest"
}

/** Petite pastille « + 30 s » affichée quand on avance ou recule sans les commandes. */
class SeekPill(private val view: TextView) {
    private var totalMs = 0L
    private val hideLater = Runnable { hide() }

    /** @param targetMs position atteinte, null en direct où elle ne dit rien */
    fun show(stepMs: Long, targetMs: Long?) {
        totalMs = accumulatedSeek(totalMs, stepMs)
        val forward = totalMs >= 0
        val seconds = (abs(totalMs) / MS_PER_SECOND).toInt()
        view.text = if (targetMs == null) {
            val text = if (forward) R.string.player_seek_pill_forward_live else R.string.player_seek_pill_back_live
            view.context.getString(text, seconds)
        } else {
            val text = if (forward) R.string.player_seek_pill_forward else R.string.player_seek_pill_back
            view.context.getString(text, seconds, formatPosition(targetMs))
        }
        view.layoutParams = (view.layoutParams as FrameLayout.LayoutParams).also { params ->
            params.gravity = Gravity.CENTER_VERTICAL or if (forward) Gravity.END else Gravity.START
        }
        view.isVisible = true
        view.removeCallbacks(hideLater)
        view.postDelayed(hideLater, PILL_DURATION_MS)
    }

    fun hide() {
        view.removeCallbacks(hideLater)
        view.isVisible = false
        totalMs = 0
    }
}
