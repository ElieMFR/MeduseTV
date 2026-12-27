package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** La cloche du lecteur affiche le même nombre que celle du client web de NotifySync. */
class PlayerBellTest {
    private fun episode(id: String, time: String, extra: String = "") =
        """{"Id":"$id","Category":"Séries","Type":"Episode","SeriesId":"s1",""" +
            """"DateCreated":"2026-12-01T$time:00.1234567Z"$extra}"""

    private fun movie(id: String, extra: String = "") =
        """{"Id":"$id","Category":"Films","Type":"Movie","DateCreated":"2026-12-01T10:00:00Z"$extra}"""

    private fun count(vararg items: String) = unseenCount(items.joinToString(",", "[", "]"))

    @Test
    fun `les titres deja vus ne comptent pas`() {
        count() shouldBe 0
        count(movie("a"), movie("b", ""","IsRead":true""")) shouldBe 1
    }

    @Test
    fun `les episodes arrives ensemble font une seule carte`() {
        count(episode("e1", "10:00"), episode("e2", "10:50"), episode("e3", "11:40")) shouldBe 1
        count(episode("e1", "10:00"), episode("e2", "11:01")) shouldBe 2
        count(episode("e1", "10:00"), episode("e2", "10:05", ""","IsUpgrade":true""")) shouldBe 2
    }

    @Test
    fun `chaque categorie s'arrete a son quota`() {
        val quota = ""","CardQuota":2"""
        count(movie("a", quota), movie("b", quota), movie("c", quota)) shouldBe 2
    }

    @Test
    fun `le doublon d'une collection ne compte pas`() {
        val twin = """{"Id":"col:x:aaaa","Category":"Marvel","Type":"Movie",""" +
            """"DateCreated":"2026-12-01T10:00:00Z","RealItemId":"AA-AA"}"""
        count(movie("aaaa"), twin) shouldBe 1
        count(twin) shouldBe 1
    }

    @Test
    fun `au-dela de neuf, la cloche affiche 9+`() {
        bellText(9) shouldBe "9"
        bellText(10) shouldBe "9+"
    }

    @Test
    fun `la cloche reste affichée sans chiffre à zéro, et disparaît sans le plugin`() {
        bellText(0) shouldBe ""
        bellText(null) shouldBe null
    }
}
