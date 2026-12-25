package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.sdk.model.api.MediaStream
import org.junit.jupiter.api.Test
import java.util.Locale

/** Le menu Son parle la langue de la TV, comme le menu des sous-titres. */
class AudioLabelsTest {
    private val words = AudioWords("par défaut", "stéréo", "Langue inconnue")

    private fun stream(
        index: Int,
        language: String?,
        codec: String?,
        layout: String?,
        default: Boolean = false,
        title: String? = null,
    ) = mockk<MediaStream> {
        every { this@mockk.index } returns index
        every { this@mockk.language } returns language
        every { this@mockk.codec } returns codec
        every { channelLayout } returns layout
        every { isDefault } returns default
        every { this@mockk.title } returns title
    }

    private fun labels(vararg streams: MediaStream) =
        audioLabels(streams.toList(), words, Locale.FRANCE).values.toList()

    @Test
    fun `langue, format et canaux en clair`() {
        labels(stream(1, "fre", "dts", "stereo", default = true), stream(2, "eng", "eac3", "5.1")) shouldBe
            listOf("français · DTS · stéréo (par défaut)", "anglais · Dolby Digital+ · 5.1")
    }

    @Test
    fun `deux pistes identiques restent distinctes`() {
        labels(
            stream(1, "fre", "ac3", "5.1", title = "VFF"),
            stream(2, "fre", "ac3", "5.1", title = "VFQ"),
        ) shouldBe listOf("français · Dolby Digital · 5.1 · VFF", "français · Dolby Digital · 5.1 · VFQ")
        labels(stream(1, null, null, null), stream(2, null, null, null)) shouldBe
            listOf("Langue inconnue", "Langue inconnue 2")
    }
}
