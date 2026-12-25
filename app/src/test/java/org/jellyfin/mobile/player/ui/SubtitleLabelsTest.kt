package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.sdk.model.api.MediaStream
import org.junit.jupiter.api.Test
import java.util.Locale

/** D25 : les sous-titres se lisent en clair, et deux pistes restent distinctes. */
class SubtitleLabelsTest {
    private val words = SubtitleWords("forcés", "malentendants", "Langue inconnue")

    private fun stream(
        index: Int,
        language: String?,
        title: String? = null,
        forced: Boolean = false,
        hearingImpaired: Boolean = false,
    ) = mockk<MediaStream> {
        every { this@mockk.index } returns index
        every { this@mockk.language } returns language
        every { this@mockk.title } returns title
        every { isForced } returns forced
        every { isHearingImpaired } returns hearingImpaired
    }

    private fun labels(vararg streams: MediaStream) =
        subtitleLabels(streams.toList(), words, Locale.FRANCE).values.toList()

    @Test
    fun `langue en clair, sans le format`() {
        labels(stream(2, "fre", "French Forced", forced = true)) shouldBe listOf("Français (forcés)")
        labels(stream(2, "eng"), stream(3, "ger")) shouldBe listOf("Anglais", "Allemand")
        labels(stream(2, "fra", hearingImpaired = true)) shouldBe listOf("Français (malentendants)")
    }

    @Test
    fun `forces et malentendants lus aussi dans le titre`() {
        labels(stream(2, "fre", "Forcés")) shouldBe listOf("Français (forcés)")
        labels(stream(2, "eng", "SDH")) shouldBe listOf("Anglais (malentendants)")
    }

    @Test
    fun `deux pistes de meme langue restent distinctes`() {
        labels(stream(2, "fre", "VFF"), stream(3, "fre", "VFQ")) shouldBe listOf("Français · VFF", "Français · VFQ")
        labels(stream(2, "fre"), stream(3, "fre")) shouldBe listOf("Français", "Français 2")
    }

    @Test
    fun `langue inconnue`() {
        labels(stream(2, null, "Commentaires")) shouldBe listOf("Commentaires")
        labels(stream(2, "und")) shouldBe listOf("Langue inconnue")
    }
}
