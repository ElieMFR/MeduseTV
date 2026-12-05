package org.jellyfin.mobile.update

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException

class ApkCopyTest {
    private val data = ByteArray(100_000) { it.toByte() }

    @Test
    fun `le pourcentage reste entre 0 et 100 et manque sans taille connue`() {
        downloadPercent(0, 200) shouldBe 0
        downloadPercent(50, 200) shouldBe 25
        downloadPercent(300, 200) shouldBe 100
        downloadPercent(50, -1) shouldBe null
    }

    @Test
    fun `la copie est complete et l'avancement monte jusqu'a 100 sans doublon`() {
        val output = ByteArrayOutputStream()
        val seen = mutableListOf<Int>()

        copyWithProgress(ByteArrayInputStream(data), output, data.size.toLong(), {}, seen::add)

        output.toByteArray().contentEquals(data) shouldBe true
        seen.last() shouldBe 100
        seen shouldBe seen.distinct().sorted()
    }

    @Test
    fun `une annulation arrete la copie`() {
        val output = ByteArrayOutputStream()
        var blocks = 0

        shouldThrow<CancellationException> {
            copyWithProgress(
                input = ByteArrayInputStream(data),
                output = output,
                total = data.size.toLong(),
                checkActive = { if (++blocks > 2) throw CancellationException() },
                onPercent = {},
            )
        }

        (output.size() < data.size) shouldBe true
    }
}
