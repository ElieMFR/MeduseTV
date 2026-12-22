package org.jellyfin.mobile.player.queue

import androidx.media3.common.MimeTypes
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// Un film ou une série XFusion est une adresse web vers un fichier : annoncé comme du HLS, il échouait deux fois
class HttpStreamTypeTest {
    @Test
    fun `un fichier donné par une adresse web n'est pas annoncé comme du HLS`() {
        httpStreamMimeType("mp4", "http://serveur/movie/1.mp4") shouldBe null
        httpStreamMimeType("mkv", "http://serveur/series/2.mkv") shouldBe null
        httpStreamMimeType("avi", "http://serveur/relais/3") shouldBe null
        httpStreamMimeType("mov,mp4,m4a,3gp,3g2,mj2", "http://serveur/film") shouldBe null
        httpStreamMimeType(null, "http://serveur/movie/4.MP4?jeton=a.m3u8") shouldBe null
    }

    @Test
    fun `une playlist, une chaîne ou une adresse inconnue restent annoncées comme du HLS`() {
        httpStreamMimeType("hls", "http://serveur/live/1") shouldBe MimeTypes.APPLICATION_M3U8
        httpStreamMimeType("mp4", "http://serveur/film/index.m3u8?jeton=1") shouldBe MimeTypes.APPLICATION_M3U8
        httpStreamMimeType("ts", "http://serveur/live/2") shouldBe MimeTypes.APPLICATION_M3U8
        httpStreamMimeType(null, "http://serveur/live/3") shouldBe MimeTypes.APPLICATION_M3U8
    }
}
