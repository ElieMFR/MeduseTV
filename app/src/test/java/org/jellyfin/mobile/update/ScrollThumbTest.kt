package org.jellyfin.mobile.update

import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Barre de défilement des notes de version : elle dit s'il reste du texte et où l'on en est. */
class ScrollThumbTest {
    @Test
    fun `pas de barre quand tout tient a l'ecran ou avant la mesure`() {
        scrollThumb(value = 0, max = 0, viewport = 800f).shouldBeNull()
        scrollThumb(value = 0, max = Int.MAX_VALUE, viewport = 800f).shouldBeNull()
    }

    @Test
    fun `le curseur part du haut, couvre la part visible et finit en bas`() {
        scrollThumb(value = 0, max = 200, viewport = 800f) shouldBe ScrollThumb(start = 0f, size = 0.8f)

        val end = scrollThumb(value = 200, max = 200, viewport = 800f)!!
        end.start + end.size shouldBe (1f plusOrMinus 0.001f)
    }

    @Test
    fun `des notes tres longues gardent un curseur visible qui ne deborde pas`() {
        val end = scrollThumb(value = 100_000, max = 100_000, viewport = 800f)!!

        end.size shouldBe 0.1f
        end.start shouldBe (0.9f plusOrMinus 0.001f)
    }
}
