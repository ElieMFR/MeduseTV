package org.jellyfin.mobile.player.ui

import android.graphics.Color
import androidx.media3.ui.CaptionStyleCompat
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// Demandé le 2026-12-14 : des sous-titres sans bande noire, comme sur le web
class SubtitleStyleTest {
    @Test
    fun `aucun fond derrière les lettres, un contour noir pour rester lisible`() {
        val style = tvCaptionStyle()

        style.backgroundColor shouldBe Color.TRANSPARENT
        style.windowColor shouldBe Color.TRANSPARENT
        style.edgeType shouldBe CaptionStyleCompat.EDGE_TYPE_OUTLINE
        style.edgeColor shouldBe Color.BLACK
    }
}
