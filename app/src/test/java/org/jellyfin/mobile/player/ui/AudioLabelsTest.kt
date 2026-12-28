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
    fun `langue et canaux en clair, sans le format`() {
        labels(stream(1, "fre", "dts", "stereo", default = true), stream(2, "eng", "eac3", "5.1")) shouldBe
            listOf("Français · stéréo (par défaut)", "Anglais · 5.1")
    }

    @Test
    fun `le format départage deux pistes, et reste dans les informations de lecture`() {
        val twins = arrayOf(stream(1, "fre", "dts", "5.1"), stream(2, "fre", "ac3", "5.1"))
        labels(*twins) shouldBe listOf("Français · DTS · 5.1", "Français · Dolby Digital · 5.1")
        audioLabels(listOf(stream(1, "fre", "aac", "stereo")), words, Locale.FRANCE, withCodec = true)
            .getValue(1) shouldBe "Français · AAC · stéréo"
    }

    @Test
    fun `deux pistes identiques restent distinctes`() {
        labels(
            stream(1, "fre", "ac3", "5.1", title = "VFF"),
            stream(2, "fre", "ac3", "5.1", title = "VFQ"),
        ) shouldBe listOf("Français · Dolby Digital · 5.1 · VFF", "Français · Dolby Digital · 5.1 · VFQ")
        labels(stream(1, null, null, null), stream(2, null, null, null)) shouldBe
            listOf("Langue inconnue", "Langue inconnue 2")
    }

    @Test
    fun `toutes les langues de la liste ont un nom, avec une majuscule`() {
        val codes = Locale.getISOLanguages().flatMap { listOf(it, Locale.forLanguageTag(it).isO3Language) } +
            listOf("alb", "arm", "baq", "bur", "chi", "cze", "dut", "fre", "geo", "ger", "gre", "ice") +
            listOf("mac", "mao", "may", "per", "rum", "slo", "tib", "wel", "fil", "yue", "cmn")
        val sansNom = codes.filter { code ->
            val name = audioLabels(listOf(stream(1, code, null, null)), words, Locale.FRANCE).getValue(1)
            // Ido, lao et twi s’appellent comme leur code
            name.equals(code, ignoreCase = true) && code !in setOf("ido", "lao", "twi") || !name.first().isUpperCase()
        }
        sansNom shouldBe emptyList<String>()
    }
}
