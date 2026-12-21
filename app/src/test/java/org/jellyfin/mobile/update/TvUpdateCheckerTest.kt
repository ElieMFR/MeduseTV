package org.jellyfin.mobile.update

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/**
 * Le code de version calculé par l'appli doit rester identique à celui de `tvVersionCode()` dans
 * `app/build.gradle.kts` : sinon l'APK publié n'est pas reconnu comme plus récent.
 */
class TvUpdateCheckerTest {
    @Test
    fun `trois chiffres`() {
        TvUpdateChecker.versionCodeOf("1.0.10") shouldBe 1_001_000
        TvUpdateChecker.versionCodeOf("2.7.4") shouldBe 2_070_400
    }

    @Test
    fun `quatrieme chiffre`() {
        TvUpdateChecker.versionCodeOf("2.7.4.3") shouldBe 2_070_403
    }

    @Test
    fun `quatrieme chiffre borne a 99`() {
        TvUpdateChecker.versionCodeOf("2.7.4.250") shouldBe 2_070_499
    }

    @Test
    fun `valeurs non numeriques comptees pour zero`() {
        TvUpdateChecker.versionCodeOf("1.x.3") shouldBe 1_000_300
        TvUpdateChecker.versionCodeOf("") shouldBe 0
    }

    @Test
    fun `une version plus recente donne un code plus grand`() {
        (TvUpdateChecker.versionCodeOf("1.0.11") > TvUpdateChecker.versionCodeOf("1.0.10")) shouldBe true
        (TvUpdateChecker.versionCodeOf("1.0.10.1") > TvUpdateChecker.versionCodeOf("1.0.10")) shouldBe true
    }

    @Test
    fun `jamais verifie, a faire`() {
        TvUpdateChecker.isDue(nowMs = 1_000L, lastSuccessMs = 0L) shouldBe true
    }

    @Test
    fun `verifie depuis moins de 4 h, rien a faire`() {
        TvUpdateChecker.isDue(nowMs = 3 * 3_600_000L, lastSuccessMs = 1_000L) shouldBe false
    }

    @Test
    fun `verifie depuis plus de 4 h, a refaire`() {
        TvUpdateChecker.isDue(nowMs = 5 * 3_600_000L, lastSuccessMs = 1_000L) shouldBe true
    }
}
