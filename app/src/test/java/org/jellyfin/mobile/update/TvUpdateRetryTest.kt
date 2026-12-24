package org.jellyfin.mobile.update

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.io.IOException

class TvUpdateRetryTest {
    private val waited = mutableListOf<Long>()
    private var attempts = 0

    private fun check(failures: Int, delays: List<Long> = listOf(30L, 120L)): String = runBlocking {
        TvUpdateChecker.retrying(delays, { waited += it }) {
            if (++attempts <= failures) throw IOException("réseau")
            "release"
        }
    }

    @Test
    fun `un échec passager est rattrapé après la première attente`() {
        check(failures = 1) shouldBe "release"
        waited shouldBe listOf(30L)
    }

    @Test
    fun `trois échecs, il abandonne et rend le dernier`() {
        shouldThrow<IOException> { check(failures = 3) }
        attempts shouldBe 3
        waited shouldBe listOf(30L, 120L)
    }

    @Test
    fun `sans attente prévue, un seul essai`() {
        shouldThrow<IOException> { check(failures = 1, delays = emptyList()) }
        attempts shouldBe 1
    }
}
