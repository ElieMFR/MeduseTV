package org.jellyfin.mobile.utils

import android.util.Log
import io.kotest.matchers.shouldBe
import org.jellyfin.mobile.webapp.TvImageResizer
import org.junit.jupiter.api.Test

/** Durcissements D10 : liens, hôte des images redimensionnées, journaux de l'appli publiée. */
class DurcissementsTest {
    @Test
    fun `seules les adresses web sont ouvertes`() {
        isWebUrl("https://exemple.org/") shouldBe true
        isWebUrl("HTTP://exemple.org/") shouldBe true
        isWebUrl("intent:#Intent;package=x;end") shouldBe false
        isWebUrl("file:///sdcard/a.txt") shouldBe false
        isWebUrl("content://x/y") shouldBe false
        isWebUrl("javascript:alert(1)") shouldBe false
    }

    @Test
    fun `une image du serveur est redimensionnee, pas celle d'un autre hote`() {
        TvImageResizer.isServerRequest("https", "jf.exemple.org", -1, "https", "jf.exemple.org", 443) shouldBe true
        TvImageResizer.isServerRequest("http", "192.168.1.5", 8096, "http", "192.168.1.5", 8096) shouldBe true
        TvImageResizer.isServerRequest("https", "image.tmdb.org", -1, "https", "jf.exemple.org", 443) shouldBe false
        TvImageResizer.isServerRequest("https", "jf.exemple.org", 8443, "https", "jf.exemple.org", 443) shouldBe false
        TvImageResizer.isServerRequest("http", "jf.exemple.org", -1, "https", "jf.exemple.org", 443) shouldBe false
        TvImageResizer.isServerRequest("file", "jf.exemple.org", -1, "file", "jf.exemple.org", -1) shouldBe false
        TvImageResizer.isServerRequest("https", null, -1, "https", "jf.exemple.org", 443) shouldBe false
    }

    @Test
    fun `appli publiee, ni infos ni console de la page dans les journaux`() {
        JellyTree.shouldLog(false, Log.INFO, "Autre") shouldBe false
        JellyTree.shouldLog(false, Log.ERROR, JellyTree.WEBVIEW_TAG) shouldBe false
        JellyTree.shouldLog(false, Log.ERROR, "Autre") shouldBe true
        JellyTree.shouldLog(true, Log.DEBUG, JellyTree.WEBVIEW_TAG) shouldBe true
    }
}
