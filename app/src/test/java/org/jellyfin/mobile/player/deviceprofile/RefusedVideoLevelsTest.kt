package org.jellyfin.mobile.player.deviceprofile

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Un appareil qui a refusé un niveau vidéo ne se le voit plus proposer en recopie. */
class RefusedVideoLevelsTest {
    @Test
    fun `rien de refusé, aucune limite`() {
        RefusedVideoLevels.maxAllowedLevel("", "h264").shouldBeNull()
        RefusedVideoLevels.maxAllowedLevel(null, "h264").shouldBeNull()
    }

    @Test
    fun `un niveau refusé limite ce codec au niveau d'en dessous`() {
        val raw = RefusedVideoLevels.withRefusal("", "h264", 51)
        RefusedVideoLevels.maxAllowedLevel(raw, "h264") shouldBe 50
        RefusedVideoLevels.maxAllowedLevel(raw, "hevc").shouldBeNull()
    }

    @Test
    fun `le plus bas niveau refusé est gardé, les autres codecs aussi`() {
        var raw = RefusedVideoLevels.withRefusal("", "h264", 51)
        raw = RefusedVideoLevels.withRefusal(raw, "H264", 50)
        raw = RefusedVideoLevels.withRefusal(raw, "h264", 52)
        raw = RefusedVideoLevels.withRefusal(raw, "hevc", 153)
        RefusedVideoLevels.maxAllowedLevel(raw, "h264") shouldBe 49
        RefusedVideoLevels.maxAllowedLevel(raw, "hevc") shouldBe 152
    }

    @Test
    fun `une valeur abîmée est ignorée`() {
        RefusedVideoLevels.parse("h264=abc;;=3;hevc=153") shouldBe mapOf("hevc" to 153)
    }
}
