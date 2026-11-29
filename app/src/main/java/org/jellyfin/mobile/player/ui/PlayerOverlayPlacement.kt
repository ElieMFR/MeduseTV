package org.jellyfin.mobile.player.ui

import android.view.View
import androidx.media3.ui.SubtitleView
import org.jellyfin.mobile.R
import kotlin.math.max

/** Share of the screen height left under the subtitles while the controls are shown. */
private const val SUBTITLE_PADDING_WITH_CONTROLS = 0.31f

/** Same, while only the next episode card is shown. */
private const val SUBTITLE_PADDING_WITH_NEXT_UP = 0.40f

/**
 * Share of the screen height to leave under the subtitles.
 *
 * @param skipButtonTop share of the screen height taken up to the top of the skip button, 0 while it is hidden.
 * Subtitles left at their usual place stay under that button.
 */
internal fun subtitleBottomPadding(controlsShown: Boolean, nextUpShown: Boolean, skipButtonTop: Float): Float {
    val raised = when {
        controlsShown -> SUBTITLE_PADDING_WITH_CONTROLS
        nextUpShown -> SUBTITLE_PADDING_WITH_NEXT_UP
        else -> return SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION
    }
    return max(raised, skipButtonTop)
}

/** Button reached with down from the back arrow: the one the selection came from, Pause if unknown. */
internal fun focusBelowBackArrow(originId: Int?): Int =
    originId?.takeIf { it != View.NO_ID } ?: R.id.exo_play_pause
