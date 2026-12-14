package org.jellyfin.mobile.player.ui

import android.graphics.Color
import android.view.accessibility.CaptioningManager
import androidx.core.content.getSystemService
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView

/** TV build: comme le lecteur web, des lettres blanches détourées de noir, sans bande derrière. */
internal fun tvCaptionStyle() = CaptionStyleCompat(
    Color.WHITE,
    Color.TRANSPARENT,
    Color.TRANSPARENT,
    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
    Color.BLACK,
    null,
)

/** Une apparence choisie dans les réglages de sous-titres de la box passe avant la nôtre. */
internal fun SubtitleView.applyTvStyle() {
    if (context.getSystemService<CaptioningManager>()?.isEnabled == true) {
        setUserDefaultStyle()
    } else {
        setStyle(tvCaptionStyle())
    }
}
