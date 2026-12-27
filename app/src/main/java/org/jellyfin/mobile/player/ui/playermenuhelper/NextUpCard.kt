package org.jellyfin.mobile.player.ui.playermenuhelper

import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.media3.ui.PlayerView
import org.jellyfin.mobile.R
import org.jellyfin.mobile.databinding.FragmentPlayerBinding
import org.jellyfin.mobile.player.ui.mediaInfoLine
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.extensions.ticks
import java.util.UUID
import kotlin.math.ceil
import kotlin.time.Duration

private val VERTICAL_KEYS = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)

class NextUpViews(
    val card: View,
    val countdown: TextView,
    val title: TextView,
    val details: TextView,
    val playButton: Button,
    val hideButton: Button,
) {
    constructor(binding: FragmentPlayerBinding) : this(
        binding.nextUpCard,
        binding.nextUpCountdown,
        binding.nextUpTitle,
        binding.nextUpDetails,
        binding.nextUpPlayButton,
        binding.nextUpHideButton,
    )
}

/** TV build: the card announcing the next episode shortly before the end, as in the web player. */
class NextUpCard(
    private val views: NextUpViews,
    private val playerView: PlayerView,
    onPlay: () -> Unit,
    private val onShownChanged: () -> Unit,
) {
    private val timing = NextUpTiming()

    val isShown: Boolean get() = views.card.isVisible

    init {
        views.playButton.setOnClickListener {
            dismiss()
            onPlay()
        }
        views.hideButton.setOnClickListener { dismiss() }
        // While the controls are hidden, up and down bring them back, left and right stay on the card
        listOf(views.playButton, views.hideButton).forEach { button ->
            button.setOnKeyListener { _, keyCode, event ->
                val pressed = event.action == KeyEvent.ACTION_DOWN && keyCode in VERTICAL_KEYS
                val showControls = pressed && !playerView.isControllerFullyVisible
                if (showControls) {
                    playerView.requestFocus()
                    playerView.dispatchKeyEvent(event)
                }
                showControls
            }
        }
    }

    /** A new element starts: the card closed on the previous one may show again. */
    fun onItemChanged(itemId: UUID) {
        if (timing.onItemChanged(itemId)) hide()
    }

    fun update(nextItem: BaseItemDto?, position: Long, duration: Long, speed: Float) {
        if (nextItem == null || !timing.shouldShow(position, duration)) {
            hide()
            return
        }
        val seconds = ceil((duration - position).coerceAtLeast(0) / (speed * MILLIS_PER_SECOND)).toInt()
        views.countdown.text = views.card.resources.getQuantityString(R.plurals.next_up_countdown, seconds, seconds)
        if (isShown) return

        views.title.text = nextItem.episodeTitleLine()
        val runTime = nextItem.runTimeTicks?.ticks ?: Duration.ZERO
        views.details.text = mediaInfoLine(nextItem.productionYear, runTime, nextItem.officialRating)
        setShown(true)
        // Pendant qu'on avance sur la barre, la sélection y reste : Droite doit continuer d'avancer
        if (playerView.findViewById<View>(R.id.exo_progress)?.isFocused != true) {
            views.playButton.requestFocus()
        }
    }

    /** @return true if the card was shown and is now closed for this element */
    fun dismiss(): Boolean {
        if (!isShown) return false
        timing.dismiss()
        hide()
        return true
    }

    private fun hide() {
        if (!isShown) return
        val hadFocus = views.playButton.isFocused || views.hideButton.isFocused
        setShown(false)
        if (!hadFocus) return
        val onPause = playerView.isControllerFullyVisible &&
            playerView.findViewById<View>(R.id.exo_play_pause)?.requestFocus() == true
        if (!onPause) playerView.requestFocus()
    }

    // The buttons follow the card, so that the remote focus never goes to a hidden button
    private fun setShown(shown: Boolean) {
        views.card.isVisible = shown
        views.playButton.isVisible = shown
        views.hideButton.isVisible = shown
        onShownChanged()
    }

    private fun BaseItemDto.episodeTitleLine(): String {
        val number = if (parentIndexNumber != null && indexNumber != null) "S$parentIndexNumber:E$indexNumber" else null
        return listOfNotNull(seriesName, number, name).joinToString(" - ")
    }

    private companion object {
        private const val MILLIS_PER_SECOND = 1000f
    }
}
