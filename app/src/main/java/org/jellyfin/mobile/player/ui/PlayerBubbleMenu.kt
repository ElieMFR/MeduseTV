package org.jellyfin.mobile.player.ui

import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.view.get
import androidx.core.view.isVisible
import androidx.core.view.size
import org.jellyfin.mobile.R

/** A line of a player menu: its label, what is shown on the right and whether it is the current choice. */
internal data class BubbleRow(
    val id: Int,
    val title: CharSequence,
    val value: CharSequence = "",
    val checked: Boolean = false,
)

/** The lines of an Android menu, which stays the model of each player menu. */
internal fun Menu.bubbleRows(value: (MenuItem) -> CharSequence = { "" }): List<BubbleRow> =
    (0 until size).map { index ->
        val item = get(index)
        BubbleRow(item.itemId, item.title ?: "", value(item), item.isChecked)
    }

/** The label of the current choice of a menu, empty when nothing is chosen. */
internal fun Menu.checkedTitle(): CharSequence =
    (0 until size).map { get(it) }.firstOrNull { it.isChecked }?.title ?: ""

/** The line that takes the remote when the menu opens. */
internal fun focusedRow(rows: List<BubbleRow>): Int = rows.indexOfFirst { it.checked }.coerceAtLeast(0)

/** TV build: the menus of the integrated player, a rounded bubble above the button that opened it. */
class PlayerBubbleMenu {
    private var window: PopupWindow? = null

    val isShowing: Boolean get() = window?.isShowing == true

    internal fun show(
        anchor: View,
        title: CharSequence,
        rows: List<BubbleRow>,
        wide: Boolean = false,
        onDismiss: () -> Unit,
        onSide: ((Int) -> Unit)? = null,
        onPick: (Int) -> Unit,
    ) {
        // Liste remplacée par une autre saison : le menu reste ouvert, rien n'est à remettre en place
        if (onSide != null) keepOpen()
        dismiss()
        val context = anchor.context
        val resources = context.resources
        val inflater = LayoutInflater.from(context)
        val content = inflater.inflate(R.layout.player_bubble_menu, null) as ViewGroup
        content.findViewById<TextView>(R.id.bubble_title).text = title
        val list = content.findViewById<LinearLayout>(R.id.bubble_rows)
        val popup = PopupWindow(context)

        rows.forEach { row ->
            val view = inflater.inflate(R.layout.player_bubble_row, list, false)
            view.findViewById<TextView>(R.id.row_title).text = row.title
            view.findViewById<TextView>(R.id.row_value).text = row.value
            view.findViewById<View>(R.id.row_check).isVisible = row.checked && row.value.isEmpty()
            view.isSelected = row.checked
            view.setOnClickListener {
                popup.dismiss()
                onPick(row.id)
            }
            if (onSide != null) {
                view.setOnKeyListener { _, keyCode, event ->
                    val step = when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> -1
                        KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                        else -> return@setOnKeyListener false
                    }
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) onSide(step)
                    true
                }
            }
            list.addView(view)
        }

        val width = resources.getDimensionPixelSize(
            if (wide) R.dimen.player_bubble_width_wide else R.dimen.player_bubble_width,
        )
        content.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )

        // Just above the button, and never higher than the top of the screen: long lists scroll
        val screen = anchor.rootView
        val location = IntArray(2).also(anchor::getLocationInWindow)
        val gap = resources.getDimensionPixelSize(R.dimen.player_bubble_gap)
        val topMargin = resources.getDimensionPixelSize(R.dimen.player_bubble_top_margin)
        val room = location[1] - gap - topMargin

        popup.contentView = content
        popup.width = width
        popup.height = content.measuredHeight.coerceAtMost(room)
        popup.isFocusable = true
        popup.setBackgroundDrawable(ColorDrawable(0))
        popup.setOnDismissListener(onDismiss)
        popup.showAtLocation(
            screen,
            Gravity.END or Gravity.BOTTOM,
            resources.getDimensionPixelSize(R.dimen.player_safe_margin),
            screen.height - location[1] + gap,
        )
        window = popup

        list.getChildAt(focusedRow(rows))?.run { post { requestFocus() } }
    }

    /** Le menu va être redessiné, pas fermé : sa fermeture ne remet rien en place. */
    fun keepOpen() {
        window?.setOnDismissListener(null)
    }

    fun dismiss() {
        window?.dismiss()
        window = null
    }
}
