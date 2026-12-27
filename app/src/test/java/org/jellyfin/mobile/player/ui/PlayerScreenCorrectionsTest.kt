package org.jellyfin.mobile.player.ui

import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.jellyfin.mobile.player.qualityoptions.QualityOptionsProvider
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.pow

/** Menu Qualité, contraste du bouton « Passer » et marges du lecteur. */
class PlayerScreenCorrectionsTest {
    private fun res(path: String) = File("src/main/res/$path").readText()

    @Test
    fun `sans la taille de l'image, le menu Qualité a Automatique et des débits`() {
        val bitrates = QualityOptionsProvider().getApplicableQualityOptions(null, null).map { it.bitrate }

        bitrates.last() shouldBe 0
        bitrates.count { it > 0 } shouldBe 14
    }

    /** « #AARRGGBB » posé sur un fond, en composantes de 0 à 255. */
    private fun blend(color: String, under: List<Double>): List<Double> {
        val argb = color.removePrefix("#").padStart(8, 'F').chunked(2).map { it.toInt(16).toDouble() }
        val alpha = argb[0] / 255
        return argb.drop(1).mapIndexed { index, value -> value * alpha + under[index] * (1 - alpha) }
    }

    private fun luminance(rgb: List<Double>): Double = rgb.map { value ->
        val channel = value / 255
        if (channel <= 0.04045) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
    }.let { (red, green, blue) -> 0.2126 * red + 0.7152 * green + 0.0722 * blue }

    private fun color(name: String) =
        res("values/colors.xml").substringAfter("name=\"$name\">").substringBefore('<')

    @Test
    fun `le texte du bouton sélectionné se lit sur la jauge`() {
        val gauge = res("drawable/skip_media_segment_countdown.xml")
            .substringAfter("skip_countdown_fill")
            .substringAfter("state_focused=\"true\"")
            .substringAfter("<solid android:color=\"")
            .substringBefore('"')
        val white = blend(color("skip_button_focused_background"), listOf(0.0, 0.0, 0.0))
        val text = luminance(blend(color("skip_button_focused_content"), white))
        val background = luminance(blend(gauge, white))

        (background + 0.05) / (text + 0.05) shouldBeGreaterThan 4.5
    }

    @Test
    fun `le panneau d'informations et la carte ont la marge de la télé`() {
        val layout = res("layout/fragment_player.xml")

        fun view(id: String) = layout.split('<').single { "android:id=\"@+id/$id\"" in it }.substringBefore('>')

        view("playback_info") shouldContain "android:layout_marginStart=\"@dimen/player_safe_margin\""
        view("next_up_card") shouldContain "android:layout_marginEnd=\"@dimen/player_safe_margin\""
    }
}
