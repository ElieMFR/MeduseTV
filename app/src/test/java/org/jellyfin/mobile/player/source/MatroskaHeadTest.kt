package org.jellyfin.mobile.player.source

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// Relevé sur la Freebox le 2026-12-14 : « Inazuma Eleven » S2 E37 chargeait sans fin, ses pistes à la fin du fichier
class MatroskaHeadTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    /** Un élément EBML : son identifiant, sa taille sur 8 octets, son contenu. */
    private fun element(id: Long, vararg content: ByteArray, size: Long? = null): ByteArray {
        val idBytes = (3 downTo 0).map { (id shr (it * 8)).toInt() and 0xFF }.dropWhile { it == 0 }
        val body = content.fold(ByteArray(0), ByteArray::plus)
        val length = size ?: body.size.toLong()
        val sizeBytes = listOf(0x01) + (6 downTo 0).map { (length shr (it * 8)).toInt() and 0xFF }
        return bytes(*(idBytes + sizeBytes).toIntArray()) + body
    }

    private fun seek(target: Long, position: Long) = element(
        0x4DBB,
        element(0x53AB, bytes(*(3 downTo 0).map { (target shr (it * 8)).toInt() and 0xFF }.toIntArray())),
        element(0x53AC, bytes(*(3 downTo 0).map { (position shr (it * 8)).toInt() and 0xFF }.toIntArray())),
    )

    private val ebml = element(0x1A45DFA3, bytes(1, 2, 3))
    private val info = element(0x1549A966, bytes(0, 0, 0))
    private val tracks = element(0x1654AE6B, bytes(0))
    private val cluster = element(0x1F43B675, size = 2_400_000)

    private fun file(vararg children: ByteArray) = ebml + element(0x18538067, *children, size = 1_000_000_000)

    @Test
    fun `des pistes annoncées à la fin du fichier sont repérées`() {
        val index = element(0x114D9B74, seek(0x1549A966, 161), seek(0x1654AE6B, 999_000_000))

        hasTracksAfterMedia(file(index, info, cluster), fileSize = 1_000_000_000) shouldBe true
    }

    @Test
    fun `des pistes annoncées au début passent`() {
        val index = element(0x114D9B74, seek(0x1654AE6B, 4_236), seek(0x1C53BB6B, 999_000_000))

        hasTracksAfterMedia(file(index, info, tracks, cluster), fileSize = 1_000_000_000) shouldBe false
    }

    @Test
    fun `sans index, l'ordre du fichier décide`() {
        hasTracksAfterMedia(file(info, cluster), fileSize = 1_000_000_000) shouldBe true
        hasTracksAfterMedia(file(info, tracks, cluster), fileSize = 1_000_000_000) shouldBe false
    }

    @Test
    fun `un début illisible ou coupé ne change rien à la lecture`() {
        val whole = file(element(0x114D9B74, seek(0x1654AE6B, 999_000_000)), cluster)

        hasTracksAfterMedia(ByteArray(0), fileSize = 1_000) shouldBe false
        hasTracksAfterMedia(bytes(0, 0, 0, 0), fileSize = 1_000) shouldBe false
        hasTracksAfterMedia("<html>".toByteArray(), fileSize = 1_000) shouldBe false
        (0 until ebml.size + 20).forEach { length ->
            hasTracksAfterMedia(whole.copyOf(length), fileSize = 1_000_000_000) shouldBe false
        }
    }
}
