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

/** Les appuis de suite dans le même sens s'additionnent, un changement de sens repart de zéro. */
fun accumulatedSeek(shownMs: Long, stepMs: Long): Long =
    if (shownMs.sign == stepMs.sign) shownMs + stepMs else stepMs

/** Petite pastille « + 30 s » affichée quand on avance ou recule sans les commandes. */
class SeekPill(private val view: TextView) {
    private var totalMs = 0L
    private val hideLater = Runnable { hide() }

    fun show(stepMs: Long) {
        totalMs = accumulatedSeek(totalMs, stepMs)
        val forward = totalMs >= 0
        val text = if (forward) R.string.player_seek_pill_forward else R.string.player_seek_pill_back
        view.text = view.context.getString(text, (abs(totalMs) / MS_PER_SECOND).toInt())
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
