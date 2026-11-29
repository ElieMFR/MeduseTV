package org.jellyfin.mobile.player.ui

import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.media3.ui.SubtitleView
import org.jellyfin.mobile.R
import org.jellyfin.mobile.databinding.FragmentPlayerBinding
import kotlin.math.max

/** Share of the screen height left under the subtitles while the controls are shown. */
private const val SUBTITLE_PADDING_WITH_CONTROLS = 0.31f

/** Same, while only the next episode card is shown, tall enough for a title on two lines. */
private const val SUBTITLE_PADDING_WITH_NEXT_UP = 0.44f

/** Same, while the controls and the reduced next episode card above them are shown. */
private const val SUBTITLE_PADDING_WITH_CONTROLS_AND_NEXT_UP = 0.46f

/**
 * Share of the screen height to leave under the subtitles.
 *
 * @param skipButtonTop share of the screen height taken up to the top of the skip button, 0 while it is hidden.
 * Subtitles left at their usual place stay under that button.
 */
internal fun subtitleBottomPadding(controlsShown: Boolean, nextUpShown: Boolean, skipButtonTop: Float): Float {
    val raised = when {
        controlsShown && nextUpShown -> SUBTITLE_PADDING_WITH_CONTROLS_AND_NEXT_UP
        controlsShown -> SUBTITLE_PADDING_WITH_CONTROLS
        nextUpShown -> SUBTITLE_PADDING_WITH_NEXT_UP
        else -> return SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION
    }
    return max(raised, skipButtonTop)
}

/**
 * Moves the next episode card above the controls while they are shown. It then keeps only the countdown and the
 * buttons, so that the subtitles above it stay low.
 */
internal fun FragmentPlayerBinding.placeNextUpCard(controlsShown: Boolean) {
    val resources = nextUpCard.resources
    nextUpTitle.isVisible = !controlsShown
    nextUpDetails.isVisible = !controlsShown
    val padding = resources.getDimensionPixelSize(
        if (controlsShown) R.dimen.player_next_up_compact_padding else R.dimen.player_next_up_padding,
    )
    nextUpCard.updatePadding(top = padding, bottom = padding)
    nextUpButtons.updateLayoutParams<ViewGroup.MarginLayoutParams> {
        topMargin = resources.getDimensionPixelSize(
            if (controlsShown) {
                R.dimen.player_next_up_compact_buttons_margin
            } else {
                R.dimen.player_next_up_buttons_margin
            },
        )
    }
    nextUpCard.translationY = if (controlsShown) -resources.getDimension(R.dimen.player_next_up_lift) else 0f
}

/** Button reached with down from the back arrow: the one the selection came from, Pause if unknown. */
internal fun focusBelowBackArrow(originId: Int?): Int =
    originId?.takeIf { it != View.NO_ID } ?: R.id.exo_play_pause
