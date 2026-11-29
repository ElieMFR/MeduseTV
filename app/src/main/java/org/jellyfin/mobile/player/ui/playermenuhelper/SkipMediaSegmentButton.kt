package org.jellyfin.mobile.player.ui.playermenuhelper

import android.view.KeyEvent
import android.view.View
import android.widget.Button
import androidx.core.view.isVisible
import androidx.media3.ui.PlayerView
import org.jellyfin.mobile.R
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaSegmentType

private val ARROW_KEYS = setOf(
    KeyEvent.KEYCODE_DPAD_UP,
    KeyEvent.KEYCODE_DPAD_DOWN,
    KeyEvent.KEYCODE_DPAD_LEFT,
    KeyEvent.KEYCODE_DPAD_RIGHT,
)

/** TV build: the button says what it skips. */
private fun skipSegmentLabel(type: MediaSegmentType): Int = when (type) {
    MediaSegmentType.INTRO -> R.string.skip_media_segment_intro
    MediaSegmentType.OUTRO -> R.string.skip_media_segment_outro
    MediaSegmentType.RECAP -> R.string.skip_media_segment_recap
    else -> R.string.skip_media_segment
}

class SkipMediaSegmentButton(
    private val skipMediaSegmentButton: Button,
    private val playerView: PlayerView,
    private val onShownChanged: () -> Unit = {},
    callback: (mediaSegment: MediaSegmentDto?) -> Unit,
) {
    private var mediaSegment: MediaSegmentDto? = null

    init {
        skipMediaSegmentButton.setOnClickListener {
            callback(mediaSegment)
        }
        // TV build: while the controls are hidden, an arrow pressed on the button brings them back
        skipMediaSegmentButton.setOnKeyListener { _, keyCode, event ->
            val arrowPressed = event.action == KeyEvent.ACTION_DOWN && keyCode in ARROW_KEYS
            val showControls = arrowPressed && !playerView.isControllerFullyVisible
            if (showControls) {
                playerView.requestFocus()
                playerView.dispatchKeyEvent(event)
            }
            showControls
        }
    }

    fun showSkipSegmentButton(mediaSegmentDto: MediaSegmentDto) {
        mediaSegment = mediaSegmentDto
        skipMediaSegmentButton.setText(skipSegmentLabel(mediaSegmentDto.type))
        // TV build: the button takes the focus when it appears (one OK to skip), not on every position update
        if (!skipMediaSegmentButton.isVisible) {
            skipMediaSegmentButton.isVisible = true
            skipMediaSegmentButton.requestFocus()
            onShownChanged()
        }
    }

    // TV build: Media3 gives the selection to Pause when hidden controls appear, take it back for the button
    fun showControls() {
        val wereHidden = !playerView.isControllerFullyVisible
        playerView.showController()
        if (wereHidden && skipMediaSegmentButton.isVisible) skipMediaSegmentButton.requestFocus()
    }

    fun hideSkipSegmentButton() {
        mediaSegment = null
        val wasShown = skipMediaSegmentButton.isVisible
        val hadFocus = skipMediaSegmentButton.isFocused
        skipMediaSegmentButton.isVisible = false
        if (hadFocus) giveFocusBack()
        if (wasShown) onShownChanged()
    }

    // TV build: with the controls shown, Android would leave the selection on the back arrow, where OK closes the player
    private fun giveFocusBack() {
        val onPause = playerView.isControllerFullyVisible &&
            playerView.findViewById<View>(R.id.exo_play_pause)?.requestFocus() == true
        if (!onPause) playerView.requestFocus()
    }
}
