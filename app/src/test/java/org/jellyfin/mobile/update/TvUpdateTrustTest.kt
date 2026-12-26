package org.jellyfin.mobile.update

import io.kotest.matchers.shouldBe
import org.jellyfin.mobile.BuildConfig
import org.junit.jupiter.api.Test

class TvUpdateTrustTest {
    private val api = "https://git.exemple.fr/api/v1/repos/moi/appli"

    private fun trusted(url: String) = TvUpdateChecker.isTrustedApkUrl(url, api)

    @Test
    fun `l'APK du dépôt est accepté`() {
        trusted("https://git.exemple.fr/moi/appli/releases/download/v1.0.0/appli.apk") shouldBe true
        trusted("https://GIT.Exemple.fr/attachments/1234") shouldBe true
    }

    @Test
    fun `un APK en clair, d'un autre hôte ou à l'adresse illisible est refusé`() {
        trusted("http://git.exemple.fr/appli.apk") shouldBe false
        trusted("https://ailleurs.fr/appli.apk") shouldBe false
        trusted("https://git.exemple.fr.ailleurs.fr/appli.apk") shouldBe false
        trusted("https://git.exemple.fr@ailleurs.fr/appli.apk") shouldBe false
        trusted("appli.apk") shouldBe false
    }

    @Test
    fun `le dépôt configuré est en https`() {
        BuildConfig.UPDATE_REPO_API.startsWith("https://") shouldBe true
    }

    @Test
    fun `seul un APK de la même appli est accepté`() {
        TvUpdateChecker.isExpectedPackage("org.exemple.tv", "org.exemple.tv", false) shouldBe true
        TvUpdateChecker.isExpectedPackage("org.autre", "org.exemple.tv", false) shouldBe false
        TvUpdateChecker.isExpectedPackage(null, "org.exemple.tv", false) shouldBe false
    }

    @Test
    fun `la version de débogage accepte l'APK publié, pas l'inverse`() {
        TvUpdateChecker.isExpectedPackage("org.exemple.tv", "org.exemple.tv.debug", true) shouldBe true
        TvUpdateChecker.isExpectedPackage("org.autre", "org.exemple.tv.debug", true) shouldBe false
        TvUpdateChecker.isExpectedPackage(null, "org.exemple.tv.debug", true) shouldBe false
        TvUpdateChecker.isExpectedPackage("org.exemple.tv.debug", "org.exemple.tv", false) shouldBe false
    }

    // GitHub donne les releases sur api.github.com et les APK sur github.com : seulement ceux de notre dépôt
    @Test
    fun `avec GitHub, seul un APK de notre dépôt est accepté`() {
        val github = "https://api.github.com/repos/Moi/Appli"
        fun trusted(url: String) = TvUpdateChecker.isTrustedApkUrl(url, github)
        trusted("https://github.com/Moi/Appli/releases/download/1.0.0/appli.apk") shouldBe true
        trusted("https://github.com/Autre/Appli/releases/download/1.0.0/appli.apk") shouldBe false
        trusted("https://github.com/Moi/Appli/releases/download/../../../Autre/x/appli.apk") shouldBe false
        trusted("http://github.com/Moi/Appli/releases/download/1.0.0/appli.apk") shouldBe false
        trusted("https://github.com.ailleurs.fr/Moi/Appli/releases/download/1.0.0/appli.apk") shouldBe false
    }
}
