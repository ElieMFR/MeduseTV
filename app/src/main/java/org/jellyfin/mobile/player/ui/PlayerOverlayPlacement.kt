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

/** Buttons of the row that are left of the subtitles button, under the place of the skip button. */
private val LEFT_ROW_BUTTONS = intArrayOf(
    R.id.previous_button,
    R.id.previous_chapter_button,
    R.id.exo_play_pause,
    R.id.next_chapter_button,
    R.id.next_button,
)

/**
 * Where up leads from the left buttons: to the next episode card when it is shown without the skip button.
 * Otherwise to the skip button which, while hidden, hands the selection over to what follows it in the layout.
 */
internal fun focusAboveLeftButtons(skipShown: Boolean, nextUpShown: Boolean): Int =
    if (nextUpShown && !skipShown) R.id.next_up_play_button else R.id.skip_segment_button

/**
 * Where up leads from the next episode card. Without the skip button, to the back arrow: the default search ignores
 * that the card is lifted and would go down to the buttons under it.
 */
internal fun focusAboveNextUp(skipShown: Boolean, nextUpShown: Boolean): Int =
    if (nextUpShown && !skipShown) R.id.player_back_button else R.id.skip_segment_button

/** TV build: makes the up key follow what is shown above the buttons. */
internal fun FragmentPlayerBinding.placeRemoteFocus() {
    val skipShown = skipSegmentButton.isVisible
    val nextUpShown = nextUpCard.isVisible
    LEFT_ROW_BUTTONS.forEach { id ->
        root.findViewById<View>(id)?.nextFocusUpId = focusAboveLeftButtons(skipShown, nextUpShown)
    }
    listOf(nextUpPlayButton, nextUpHideButton).forEach { button ->
        button.nextFocusUpId = focusAboveNextUp(skipShown, nextUpShown)
    }
}

/**
 * A greyed skip button must not take the selection either: Android only moves on to the next button of the row when
 * the targeted one cannot be focused, otherwise right stays stuck before it.
 */
internal fun View.showSkipAvailability(available: Boolean) {
    isEnabled = available
    isFocusable = available
}

/** TV build: what back closes in the player before leaving it. False when there is nothing left to close. */
internal fun closePlayerOverlay(
    dismissNextUp: () -> Boolean,
    dismissPlaybackInfo: () -> Boolean,
    hideControls: () -> Boolean,
): Boolean = dismissNextUp() || dismissPlaybackInfo() || hideControls()

/** Button reached with down from the back arrow: the one the selection came from, Pause if unknown. */
internal fun focusBelowBackArrow(originId: Int?): Int =
    originId?.takeIf { it != View.NO_ID } ?: R.id.exo_play_pause
