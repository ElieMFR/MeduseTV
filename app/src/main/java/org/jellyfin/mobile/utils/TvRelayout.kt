package org.jellyfin.mobile.utils

import android.view.View

/**
 * TV build: after a video in the web player, a native screen added over the WebView (settings) could
 * stay 0x0, so invisible: a layout request left pending higher up stops the requests of the new views
 * from reaching the window. Mark the whole chain and ask again from its top.
 */
fun View.relayoutFromRoot() {
    var top = this
    while (true) {
        top.forceLayout()
        top = top.parent as? View ?: break
    }
    top.requestLayout()
}
