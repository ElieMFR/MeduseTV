package org.jellyfin.mobile.player.deviceprofile

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.UUID

/** Un appareil qui a refusé un niveau vidéo ne se le voit plus proposer en recopie. */
class RefusedVideoLevelsTest {
    @Test
    fun `rien de refusé, aucune limite`() {
        RefusedVideoLevels.maxAllowedLevel("", "h264").shouldBeNull()
        RefusedVideoLevels.maxAllowedLevel(null, "h264").shouldBeNull()
    }

    private fun refusedTwice(raw: String, codec: String, level: Int) =
        RefusedVideoLevels.withRefusal(RefusedVideoLevels.withRefusal(raw, codec, level), codec, level)

    @Test
    fun `un seul refus ne fait pas convertir pour toujours`() {
        val raw = RefusedVideoLevels.withRefusal("", "h264", 51)

        RefusedVideoLevels.maxAllowedLevel(raw, "h264").shouldBeNull()
    }

    @Test
    fun `un niveau refusé deux fois limite ce codec au niveau d'en dessous`() {
        val raw = refusedTwice("", "h264", 51)
        RefusedVideoLevels.maxAllowedLevel(raw, "h264") shouldBe 50
        RefusedVideoLevels.maxAllowedLevel(raw, "hevc").shouldBeNull()
    }

    @Test
    fun `le plus bas niveau confirmé est gardé, les autres codecs aussi`() {
        var raw = refusedTwice("", "h264", 51)
        raw = refusedTwice(raw, "H264", 50)
        raw = refusedTwice(raw, "h264", 52)
        raw = refusedTwice(raw, "hevc", 153)
        RefusedVideoLevels.maxAllowedLevel(raw, "h264") shouldBe 49
        RefusedVideoLevels.maxAllowedLevel(raw, "hevc") shouldBe 152
    }

    @Test
    fun `la relance de la même vidéo qui échoue ne confirme pas son niveau`() {
        val refusals = VideoRefusals()
        val video = UUID.randomUUID()

        var raw = refusals.record("", video, "h264", 51)
        raw = refusals.record(raw, video, "h264", 51)
        RefusedVideoLevels.maxAllowedLevel(raw, "h264").shouldBeNull()

        raw = refusals.record(raw, UUID.randomUUID(), "h264", 51)
        RefusedVideoLevels.maxAllowedLevel(raw, "h264") shouldBe 50
    }

    @Test
    fun `une valeur abîmée est ignorée`() {
        RefusedVideoLevels.parse("h264=abc;;=3;hevc=153;hevc=153") shouldBe mapOf("hevc" to 153)
    }
}
