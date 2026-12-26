package org.jellyfin.mobile.webapp

import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import androidx.coordinatorlayout.widget.CoordinatorLayout

/** Le clavier d'Android consomme Retour : on ne le voit qu'ici, avant lui. */
class KeyboardBackLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    CoordinatorLayout(context, attrs) {
    var onBackBeforeKeyboard: (() -> Unit)? = null

    override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            onBackBeforeKeyboard?.invoke()
        }
        return super.dispatchKeyEventPreIme(event)
    }
}
