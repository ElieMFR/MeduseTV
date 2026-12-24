package org.jellyfin.mobile.player.ui.playermenuhelper

import android.animation.ObjectAnimator
import android.graphics.drawable.LayerDrawable
import android.view.KeyEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.Button
import androidx.core.animation.doOnEnd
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

/** TV build: comme le lecteur web, le bouton reste 8 secondes puis s'efface. */
internal const val SKIP_BUTTON_SHOWN_MS = 8000L

// Valeur d'un ClipDrawable entièrement rempli
private const val FULL_LEVEL = 10_000

/** La barre qui remplit le bouton pendant le temps où il reste affiché. */
private fun countdownFill(button: Button): () -> Unit {
    var animator: ObjectAnimator? = null
    return {
        animator?.cancel()
        val fill = (button.background as? LayerDrawable)?.findDrawableByLayerId(R.id.skip_countdown_fill)
        animator = fill?.let {
            ObjectAnimator.ofInt(it, "level", 0, FULL_LEVEL).apply {
                duration = SKIP_BUTTON_SHOWN_MS
                interpolator = LinearInterpolator()
                // Pleine, la jauge couvrait le fond du bouton sélectionné : on ne voyait plus qu'il l'était
                doOnEnd { _ -> it.level = 0 }
                start()
            }
        }
    }
}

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
    private val startFill: () -> Unit = countdownFill(skipMediaSegmentButton),
    callback: (mediaSegment: MediaSegmentDto?) -> Unit,
) {
    private var mediaSegment: MediaSegmentDto? = null

    /** Les 8 secondes sont passées : le bouton ne revient qu'avec les commandes. */
    private var timedOut = false
    private val timeOut = Runnable {
        timedOut = true
        if (!playerView.isControllerFullyVisible) hide()
    }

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
        val isNewSegment = mediaSegment != mediaSegmentDto
        mediaSegment = mediaSegmentDto
        skipMediaSegmentButton.setText(skipSegmentLabel(mediaSegmentDto.type))
        if (isNewSegment) {
            timedOut = false
            skipMediaSegmentButton.removeCallbacks(timeOut)
            skipMediaSegmentButton.postDelayed(timeOut, SKIP_BUTTON_SHOWN_MS)
            startFill()
        }
        // TV build: the button takes the focus when it appears (one OK to skip), not on every position update
        if (!timedOut && !skipMediaSegmentButton.isVisible) {
            show()
            // Pendant qu'on avance sur la barre, la sélection y reste : Droite doit continuer d'avancer
            if (playerView.findViewById<View>(R.id.exo_progress)?.isFocused != true) {
                skipMediaSegmentButton.requestFocus()
            }
        }
    }

    /** Passées les 8 secondes, le bouton suit les commandes, sans leur prendre la sélection. */
    fun onControlsVisibilityChanged(shown: Boolean) {
        if (mediaSegment == null || !timedOut) return
        if (shown) show() else hide()
    }

    // TV build: Media3 gives the selection to Pause when hidden controls appear, take it back for the button
    fun showControls() {
        val wereHidden = !playerView.isControllerFullyVisible
        playerView.showController()
        if (wereHidden && skipMediaSegmentButton.isVisible) skipMediaSegmentButton.requestFocus()
    }

    fun hideSkipSegmentButton() {
        mediaSegment = null
        skipMediaSegmentButton.removeCallbacks(timeOut)
        hide()
    }

    private fun show() {
        if (skipMediaSegmentButton.isVisible) return
        skipMediaSegmentButton.isVisible = true
        onShownChanged()
    }

    private fun hide() {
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
